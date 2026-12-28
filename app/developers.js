// Developer program checks that cannot be skipped by changing the app.
// Add ONE line to functions/index.js:   Object.assign(exports, require("./developers"));
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { initializeApp, getApps } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const crypto = require("crypto");

if (!getApps().length) initializeApp();
const db = getFirestore();
const OPTS = { region: "us-central1" };

function me(req) {
  const t = req.auth && req.auth.token;
  if (!t) throw new HttpsError("unauthenticated", "Sign in first.");
  if (!(t.email_verified === true || (t.firebase && t.firebase.sign_in_provider === "google.com"))) throw new HttpsError("permission-denied", "Confirm your email first.");
  return req.auth.uid;
}
async function needDeveloper(uid) {
  const d = await db.doc(`developers/${uid}`).get();
  if (!d.exists || d.data().status !== "approved") throw new HttpsError("permission-denied", "You are not in the developer program.");
}
// only normal public website names (no addresses, no local names)
function cleanHost(h) {
  h = String(h || "").toLowerCase().trim();
  if (!/^[a-z0-9]([a-z0-9.-]{0,60})[a-z0-9]$/.test(h) || !h.includes(".")) throw new HttpsError("invalid-argument", "Wrong website name.");
  if (/^\d+\.\d+\.\d+\.\d+$/.test(h) || /(^|\.)(localhost|local|internal|lan|home)$/.test(h)) throw new HttpsError("invalid-argument", "Use a public website name.");
  return h;
}

exports.startDomainCheck = onCall(OPTS, async (req) => {
  const uid = me(req);
  await needDeveloper(uid);
  const host = cleanHost(req.data.host);
  const token = "twirlly-" + crypto.randomBytes(16).toString("hex");
  await db.doc(`domainChallenges/${uid}_${host}`).set({ uid, host, token, at: new Date() });
  return { token };
});

exports.checkDomain = onCall(OPTS, async (req) => {
  const uid = me(req);
  await needDeveloper(uid);
  const host = cleanHost(req.data.host);
  const ch = await db.doc(`domainChallenges/${uid}_${host}`).get();
  if (!ch.exists) throw new HttpsError("failed-precondition", "Get your code first.");
  let text = "";
  try {
    const ctl = new AbortController();
    const timer = setTimeout(() => ctl.abort(), 6000);
    const r = await fetch(`https://${host}/.well-known/twirlly-verify.txt`, { signal: ctl.signal, redirect: "error" });
    clearTimeout(timer);
    text = (await r.text()).slice(0, 200).trim();
  } catch (e) { return { ok: false }; }
  if (text !== ch.data().token) return { ok: false };
  await db.doc(`verifiedDomains/${uid}_${host}`).set({ uid, host, at: new Date() });
  return { ok: true };
});
