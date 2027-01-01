// Shared helpers for the AI functions (ai.js, aiimage.js, aivideo.js). Do NOT add this file to functions/index.js.
const { HttpsError } = require("firebase-functions/v2/https");
const { initializeApp, getApps } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");

if (!getApps().length) initializeApp();
const db = getFirestore();
const GBASE = "https://generativelanguage.googleapis.com/v1beta";

function needUser(req) {
  const t = req.auth && req.auth.token;
  if (!t) throw new HttpsError("unauthenticated", "Sign in first.");
  if (!(t.email_verified === true || (t.firebase && t.firebase.sign_in_provider === "google.com"))) throw new HttpsError("permission-denied", "Confirm your email first.");
  return req.auth.uid;
}
const clean = (v, n) => String(v == null ? "" : v).replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/g, "").trim().slice(0, n);
function cleanImages(list, max) {
  return (Array.isArray(list) ? list : []).slice(0, max).map((x) => String(x || "")).filter((x) => x.length > 100 && x.length < 2500000 && /^[A-Za-z0-9+/=]+$/.test(x));
}

async function load() {
  const pub = (await db.doc("config/ai").get()).data() || {};
  const sec = (await db.doc("secrets/ai").get()).data() || {};
  if (pub.enabled === false) throw new HttpsError("unavailable", "Twirlly AI is switched off right now.");
  return { pub, sec };
}

// The services (Gemini, OpenAI, NVIDIA, Claude...) and their keys. The old single-key setup still works.
function providersOf(sec) {
  if (sec.providers && Object.keys(sec.providers).length) return sec.providers;
  const out = {};
  if (sec.key) out.default = { type: sec.provider === "openai" ? "openai" : "gemini", key: sec.key, baseUrl: sec.baseUrl };
  return out;
}
// The models people can choose. kind: chat, vision (chat that can also look at photos), image, video.
function catalogOf(pub, sec) {
  if (Array.isArray(pub.models) && pub.models.length) return pub.models.filter((m) => m && m.id && m.provider && m.model && m.kind);
  const out = [];
  if (sec.key) {
    out.push({ id: "default", label: sec.model || "Default model", provider: "default", model: sec.model || "gemini-2.0-flash", kind: "vision", coins: 0 });
    if (pub.videoOn) out.push({ id: "default-video", label: "Video", provider: "default", model: sec.videoModel || "veo-3.1-generate-preview", kind: "video", coins: pub.videoCoins || 250 });
  }
  return out;
}
function pick(pub, sec, id, kinds, why) {
  const all = catalogOf(pub, sec);
  let m = all.find((x) => x.id === id);
  if (m && !kinds.includes(m.kind)) throw new HttpsError("failed-precondition", why || "This model cannot do that. Choose another model.");
  if (!m) m = all.find((x) => kinds.includes(x.kind));
  if (!m) throw new HttpsError("unavailable", "This AI tool is not ready yet.");
  const prov = providersOf(sec)[m.provider];
  if (!prov || !prov.key) throw new HttpsError("unavailable", "This AI model is not connected yet.");
  return { m, prov };
}

async function isPremium(uid) { return ((await db.doc(`users/${uid}/wallet/main`).get()).data() || {}).premium === true; }

// counts one use for today; throws when the daily limit is reached
async function daily(uid, kind, limit, message) {
  const ref = db.doc(`aiUsage/${uid}_${kind}_${new Date().toISOString().slice(0, 10)}`);
  await db.runTransaction(async (t) => {
    const s = await t.get(ref);
    const n = s.exists ? (s.data().n || 0) : 0;
    if (n >= limit) throw new HttpsError("resource-exhausted", message);
    t.set(ref, { n: n + 1, uid });
  });
}
async function charge(uid, cost) {
  if (!(cost > 0)) return;
  const w = db.doc(`users/${uid}/wallet/main`);
  await db.runTransaction(async (t) => {
    const s = await t.get(w);
    const have = s.exists ? (s.data().coins || 0) : 0;
    if (have < cost) throw new HttpsError("failed-precondition", "You need " + cost + " coins. You have " + have + ".");
    t.set(w, { coins: have - cost }, { merge: true });
  });
}
async function giveBack(uid, cost) {
  if (cost > 0) await db.doc(`users/${uid}/wallet/main`).set({ coins: FieldValue.increment(cost) }, { merge: true });
}

async function post(url, headers, body, ms) {
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), ms || 45000);
  try {
    const r = await fetch(url, { method: "POST", signal: ctl.signal, headers: { "Content-Type": "application/json", ...headers }, body: JSON.stringify(body) });
    const j = await r.json().catch(() => ({}));
    if (!r.ok) throw new Error("HTTP " + r.status + " " + JSON.stringify(j).slice(0, 300));
    return j;
  } finally { clearTimeout(timer); }
}

// Text answers, with optional photos, from Gemini, any OpenAI compatible service, or Claude.
async function callText(prov, model, system, prompt, images) {
  images = images || [];
  if (prov.type === "gemini") {
    const parts = images.map((b) => ({ inlineData: { mimeType: "image/jpeg", data: b } })).concat([{ text: prompt }]);
    const j = await post(`${GBASE}/models/${encodeURIComponent(model)}:generateContent`, { "x-goog-api-key": prov.key }, {
      systemInstruction: { parts: [{ text: system }] }, contents: [{ role: "user", parts }], generationConfig: { maxOutputTokens: 700, temperature: 0.9 }
    });
    return ((j.candidates && j.candidates[0] && j.candidates[0].content && j.candidates[0].content.parts) || []).map((p) => p.text || "").join("");
  }
  if (prov.type === "anthropic") {
    const content = images.map((b) => ({ type: "image", source: { type: "base64", media_type: "image/jpeg", data: b } })).concat([{ type: "text", text: prompt }]);
    const j = await post(String(prov.baseUrl || "https://api.anthropic.com").replace(/\/$/, "") + "/v1/messages", { "x-api-key": prov.key, "anthropic-version": "2023-06-01" },
      { model, max_tokens: 700, system, messages: [{ role: "user", content }] });
    return (j.content || []).map((p) => p.text || "").join("");
  }
  const content = images.length ? [{ type: "text", text: prompt }].concat(images.map((b) => ({ type: "image_url", image_url: { url: "data:image/jpeg;base64," + b } }))) : prompt;
  const j = await post(String(prov.baseUrl || "https://api.openai.com/v1").replace(/\/$/, "") + "/chat/completions", { Authorization: "Bearer " + prov.key },
    { model, messages: [{ role: "system", content: system }, { role: "user", content }], max_tokens: 700, temperature: 0.9 });
  return (j.choices && j.choices[0] && j.choices[0].message && j.choices[0].message.content) || "";
}

module.exports = { db, FieldValue, GBASE, needUser, clean, cleanImages, load, providersOf, catalogOf, pick, isPremium, daily, charge, giveBack, post, callText };
