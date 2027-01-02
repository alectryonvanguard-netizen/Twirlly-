// Text to video, and photo to video, with Google Veo through the Gemini API.
// The price in coins is charged first and given back if the video fails. Keys stay private in secrets/ai.
// Add ONE line to functions/index.js:   Object.assign(exports, require("./aivideo"));
// Needs Firebase Storage to be turned on.
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { getStorage } = require("firebase-admin/storage");
const crypto = require("crypto");
const core = require("./aicore");

const db = core.db;
const OPTS = { region: "us-central1", timeoutSeconds: 300, memory: "1GiB" };

async function refund(jobRef) {
  await db.runTransaction(async (t) => {
    const s = await t.get(jobRef);
    if (!s.exists || s.data().refunded === true) return;
    const j = s.data();
    t.set(db.doc(`users/${j.uid}/wallet/main`), { coins: core.FieldValue.increment(j.cost || 0) }, { merge: true });
    t.update(jobRef, { refunded: true });
  });
}

exports.aiVideoStart = onCall(OPTS, async (req) => {
  const uid = core.needUser(req);
  const prompt = core.clean(req.data.prompt, 600);
  const aspect = req.data.aspect === "16:9" ? "16:9" : "9:16";
  if (prompt.length < 8) throw new HttpsError("invalid-argument", "Describe the video a little more.");
  const image = core.cleanImages(req.data.image ? [req.data.image] : [], 1)[0] || null;
  const { pub, sec } = await core.load();
  const { m, prov } = core.pick(pub, sec, req.data.modelId, ["video"]);
  if (prov.type !== "gemini") throw new HttpsError("unavailable", "This video model is not supported yet. Choose a Google Veo model.");
  const cost = Number(m.coins) > 0 ? Math.floor(Number(m.coins)) : (Number(pub.videoCoins) > 0 ? Math.floor(Number(pub.videoCoins)) : 250);
  const premium = await core.isPremium(uid);
  const cap = premium ? 15 : 6;
  const uref = db.doc(`aiUsage/${uid}_v_${new Date().toISOString().slice(0, 10)}`);
  const wallet = db.doc(`users/${uid}/wallet/main`);
  const jobRef = db.collection("aiJobs").doc();
  await db.runTransaction(async (t) => {
    const [u, w] = await Promise.all([t.get(uref), t.get(wallet)]);
    const n = u.exists ? (u.data().n || 0) : 0;
    if (n >= cap) throw new HttpsError("resource-exhausted", "You made the most videos allowed for today. Come back tomorrow.");
    const have = w.exists ? (w.data().coins || 0) : 0;
    if (have < cost) throw new HttpsError("failed-precondition", "You need " + cost + " coins to create a video. You have " + have + ".");
    t.set(wallet, { coins: have - cost }, { merge: true });
    t.set(uref, { n: n + 1, uid });
    t.set(jobRef, { uid, prompt, aspect, cost, provider: m.provider, model: m.model, status: "starting", at: core.FieldValue.serverTimestamp() });
  });
  try {
    const inst = { prompt };
    if (image) inst.image = { bytesBase64Encoded: image, mimeType: "image/jpeg" };
    const j = await core.post(`${core.GBASE}/models/${encodeURIComponent(m.model)}:predictLongRunning`, { "x-goog-api-key": prov.key }, { instances: [inst], parameters: { aspectRatio: aspect } });
    if (!j.name) throw new Error(JSON.stringify(j).slice(0, 300));
    await jobRef.update({ op: j.name, status: "running" });
  } catch (e) {
    console.error("veo start error", e && e.message);
    await jobRef.update({ status: "failed", error: "Could not start the video." });
    await refund(jobRef);
    throw new HttpsError("unavailable", "Could not start the video. Your coins were returned.");
  }
  return { jobId: jobRef.id, cost };
});

exports.aiVideoStatus = onCall(OPTS, async (req) => {
  const uid = core.needUser(req);
  const jobRef = db.doc(`aiJobs/${core.clean(req.data.jobId, 40)}`);
  const snap = await jobRef.get();
  if (!snap.exists || snap.data().uid !== uid) throw new HttpsError("not-found", "Video not found.");
  const job = snap.data();
  if (job.status === "done") return { status: "done", url: job.url };
  if (job.status === "failed") return { status: "failed", error: job.error || "The video could not be made." };
  if (job.status !== "running") return { status: "running" };
  const sec = (await db.doc("secrets/ai").get()).data() || {};
  const prov = core.providersOf(sec)[job.provider] || {};
  const r = await fetch(`${core.GBASE}/${job.op}`, { headers: { "x-goog-api-key": prov.key || "" } });
  const op = await r.json();
  if (!r.ok) { console.error("veo poll error", JSON.stringify(op).slice(0, 300)); return { status: "running" }; }
  if (!op.done) return { status: "running" };
  const fail = async (msg) => { await jobRef.update({ status: "failed", error: msg }); await refund(jobRef); return { status: "failed", error: msg + " Your coins were returned." }; };
  if (op.error) { console.error("veo op error", JSON.stringify(op.error).slice(0, 300)); return fail("The video could not be made."); }
  const resp = (op.response && op.response.generateVideoResponse) || {};
  const sample = resp.generatedSamples && resp.generatedSamples[0];
  if (!sample || !sample.video || !sample.video.uri) return fail("This idea was blocked by the safety filters. Try a different one.");
  const claimed = await db.runTransaction(async (t) => {
    const s = await t.get(jobRef);
    if (s.data().status !== "running") return false;
    t.update(jobRef, { status: "finishing" });
    return true;
  });
  if (!claimed) return { status: "running" };
  try {
    const v = await fetch(sample.video.uri, { headers: { "x-goog-api-key": prov.key }, redirect: "follow" });
    if (!v.ok) throw new Error("download " + v.status);
    const buf = Buffer.from(await v.arrayBuffer());
    const token = crypto.randomUUID();
    const bucket = getStorage().bucket();
    const path = `users/${uid}/media/ai_${jobRef.id}.mp4`;
    await bucket.file(path).save(buf, { contentType: "video/mp4", metadata: { metadata: { firebaseStorageDownloadTokens: token } } });
    const url = `https://firebasestorage.googleapis.com/v0/b/${bucket.name}/o/${encodeURIComponent(path)}?alt=media&token=${token}`;
    await jobRef.update({ status: "done", url });
    return { status: "done", url };
  } catch (e) {
    console.error("veo save error", e && e.message);
    await jobRef.update({ status: "failed", error: "The video was made but could not be saved." });
    await refund(jobRef);
    return { status: "failed", error: "The video could not be saved. Your coins were returned." };
  }
});
