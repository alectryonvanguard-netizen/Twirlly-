// AI pictures: make a picture from words, or change a photo with an instruction.
// Add ONE line to functions/index.js:   Object.assign(exports, require("./aiimage"));
// Needs Firebase Storage to be turned on.
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { getStorage } = require("firebase-admin/storage");
const crypto = require("crypto");
const core = require("./aicore");

const OPTS = { region: "us-central1", timeoutSeconds: 120, memory: "1GiB" };

async function gemImage(prov, model, prompt, image) {
  const parts = [{ text: prompt }].concat(image ? [{ inlineData: { mimeType: "image/jpeg", data: image } }] : []);
  const j = await core.post(`${core.GBASE}/models/${encodeURIComponent(model)}:generateContent`, { "x-goog-api-key": prov.key },
    { contents: [{ role: "user", parts }], generationConfig: { responseModalities: ["TEXT", "IMAGE"] } }, 100000);
  const ps = (j.candidates && j.candidates[0] && j.candidates[0].content && j.candidates[0].content.parts) || [];
  const img = ps.find((p) => p.inlineData && p.inlineData.data);
  if (!img) return null;
  return { data: img.inlineData.data, type: img.inlineData.mimeType || "image/png" };
}
async function openaiImage(prov, model, prompt) {
  const j = await core.post(String(prov.baseUrl || "https://api.openai.com/v1").replace(/\/$/, "") + "/images/generations", { Authorization: "Bearer " + prov.key },
    { model, prompt, n: 1, size: "1024x1024", response_format: "b64_json" }, 100000);
  const d = j.data && j.data[0];
  if (d && d.b64_json) return { data: d.b64_json, type: "image/png" };
  if (d && d.url) { const r = await fetch(d.url); return { data: Buffer.from(await r.arrayBuffer()).toString("base64"), type: "image/png" }; }
  return null;
}

exports.aiImage = onCall(OPTS, async (req) => {
  const uid = core.needUser(req);
  const prompt = core.clean(req.data.prompt, 600);
  if (prompt.length < 3) throw new HttpsError("invalid-argument", "Describe the picture a little more.");
  const image = core.cleanImages(req.data.image ? [req.data.image] : [], 1)[0] || null;
  const { pub, sec } = await core.load();
  const { m, prov } = core.pick(pub, sec, req.data.modelId, ["image"]);
  if (image && prov.type !== "gemini") throw new HttpsError("failed-precondition", "This model cannot change photos. Choose a Gemini image model.");
  const premium = await core.isPremium(uid);
  await core.daily(uid, "i", premium ? 40 : 10, "You made the most pictures allowed for today. Come back tomorrow.");
  const cost = Number(m.coins) > 0 ? Math.floor(Number(m.coins)) : 0;
  await core.charge(uid, cost);
  let out = null;
  try { out = prov.type === "gemini" ? await gemImage(prov, m.model, prompt, image) : await openaiImage(prov, m.model, prompt); }
  catch (e) { console.error("image error", m.id, e && e.message); await core.giveBack(uid, cost); throw new HttpsError("unavailable", "Could not make the picture. Your coins were returned."); }
  if (!out) { await core.giveBack(uid, cost); throw new HttpsError("failed-precondition", "This idea was blocked by the safety filters. Try a different one."); }
  const token = crypto.randomUUID();
  const bucket = getStorage().bucket();
  const ext = /jpe?g/.test(out.type) ? "jpg" : "png";
  const path = `users/${uid}/media/ai_img_${Date.now()}.${ext}`;
  try {
    await bucket.file(path).save(Buffer.from(out.data, "base64"), { contentType: out.type, metadata: { metadata: { firebaseStorageDownloadTokens: token } } });
  } catch (e) { console.error("image save", e && e.message); await core.giveBack(uid, cost); throw new HttpsError("unavailable", "The picture could not be saved. Your coins were returned."); }
  return { url: `https://firebasestorage.googleapis.com/v0/b/${bucket.name}/o/${encodeURIComponent(path)}?alt=media&token=${token}`, model: m.label || m.id };
});
