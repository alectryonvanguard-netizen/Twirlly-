// Text to video with Google Veo, through the Gemini API.
// The price in coins is charged first and given back if the video fails. The key stays private in secrets/ai.
// Add ONE line to functions/index.js:   Object.assign(exports, require("./aivideo"));
// Needs Firebase Storage to be turned on.
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { initializeApp, getApps } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getStorage } = require("firebase-admin/storage");
const crypto = require("crypto");

if (!getApps().length) initializeApp();
const db = getFirestore();
const OPTS = { region: "us-central1", timeoutSeconds: 300, memory: "1GiB" };
const BASE = "https://generativelanguage.googleapis.com/v1beta";

function needUser(req) {
  const t = req.auth && req.auth.token;
  if (!t) throw new HttpsError("unauthenticated", "Sign in first.");
  if (!(t.email_verified === true || (t.firebase && t.firebase.sign_in_provider === "google.com"))) throw new HttpsError("permission-denied", "Confirm your email first.");
  return req.auth.uid;
}
const clean = (v, n) => String(v == null ? "" : v).replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/g, "").trim().slice(0, n);

// gives the coins back once
async function refund(jobRef) {
  await db.runTransaction(async (t) => {
    const s = await t.get(jobRef);
    if (!s.exists || s.data().refunded === true) return;
    const j = s.data();
    t.set(db.doc(`users/${j.uid}/wallet/main`), { coins: FieldValue.increment(j.cost) }, { merge: true });
    t.update(jobRef, { refunded: true });
  });
}

exports.aiVideoStart = onCall(OPTS, async (req) => {
  const uid = needUser(req);
  const prompt = clean(req.data.prompt, 600);
  const aspect = req.data.aspect === "16:9" ? "16:9" : "9:16";
  if (prompt.length < 8) throw new HttpsError("invalid-argument", "Describe the video a little more.");
  const pub = (await db.doc("config/ai").get()).data() || {};
  if (pub.enabled === false || pub.videoOn !== true) throw new HttpsError("unavailable", "Video creation is not switched on yet.");
  const sec = (await db.doc("secrets/ai").get()).data();
  if (!sec || !sec.key || (sec.provider || "gemini") !== "gemini") throw new HttpsError("unavailable", "Video creation is not ready yet.");
  const cost = Number(pub.videoCoins) > 0 ? Math.floor(Number(pub.videoCoins)) : 250;
  const premium = ((await db.doc(`users/${uid}/wallet/main`).get()).data() || {}).premium === true;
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
    t.set(jobRef, { uid, prompt, aspect, cost, status: "starting", at: FieldValue.serverTimestamp() });
  });
  try {
    const model = sec.videoModel || "veo-3.1-generate-preview";
    const r = await fetch(`${BASE}/models/${encodeURIComponent(model)}:predictLongRunning`, {
      method: "POST", headers: { "Content-Type": "application/json", "x-goog-api-key": sec.key },
      body: JSON.stringify({ instances: [{ prompt }], parameters: { aspectRatio: aspect } })
    });
    const j = await r.json();
    if (!r.ok || !j.name) throw new Error(JSON.stringify(j).slice(0, 300));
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
  const uid = needUser(req);
  const jobRef = db.doc(`aiJobs/${clean(req.data.jobId, 40)}`);
  const snap = await jobRef.get();
  if (!snap.exists || snap.data().uid !== uid) throw new HttpsError("not-found", "Video not found.");
  const job = snap.data();
  if (job.status === "done") return { status: "done", url: job.url };
  if (job.status === "failed") return { status: "failed", error: job.error || "The video could not be made." };
  if (job.status !== "running") return { status: "running" };
  const sec = (await db.doc("secrets/ai").get()).data();
  const r = await fetch(`${BASE}/${job.op}`, { headers: { "x-goog-api-key": sec.key } });
  const op = await r.json();
  if (!r.ok) { console.error("veo poll error", JSON.stringify(op).slice(0, 300)); return { status: "running" }; }
  if (!op.done) return { status: "running" };
  const fail = async (msg) => { await jobRef.update({ status: "failed", error: msg }); await refund(jobRef); return { status: "failed", error: msg + " Your coins were returned." }; };
  if (op.error) { console.error("veo op error", JSON.stringify(op.error).slice(0, 300)); return fail("The video could not be made."); }
  const resp = (op.response && op.response.generateVideoResponse) || {};
  const sample = resp.generatedSamples && resp.generatedSamples[0];
  if (!sample || !sample.video || !sample.video.uri) return fail("This idea was blocked by the safety filters. Try a different one.");
  // only one request finishes the job
  const claimed = await db.runTransaction(async (t) => {
    const s = await t.get(jobRef);
    if (s.data().status !== "running") return false;
    t.update(jobRef, { status: "finishing" });
    return true;
  });
  if (!claimed) return { status: "running" };
  try {
    const v = await fetch(sample.video.uri, { headers: { "x-goog-api-key": sec.key }, redirect: "follow" });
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
