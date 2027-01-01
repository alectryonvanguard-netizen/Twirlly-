// Gifts, creator earnings and payouts. Only this code can change coins and diamonds.
// Add ONE line to functions/index.js:   Object.assign(exports, require("./money"));
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { initializeApp, getApps } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");

if (!getApps().length) initializeApp();
const db = getFirestore();
const OPTS = { region: "us-central1" };
const ADMINS = ["alectryonvanguard@gmail.com"];

// The price of each gift is decided here, never by the app.
const GIFTS = {
  rose: { name: "Rose", coins: 1 }, heart: { name: "Heart", coins: 5 }, fire: { name: "Fire", coins: 10 }, cake: { name: "Cake", coins: 30 },
  crown: { name: "Crown", coins: 99 }, rocket: { name: "Rocket", coins: 299 }, diamond: { name: "Diamond", coins: 500 }, universe: { name: "Universe", coins: 1000 }
};
const DEFAULT_MONEY = { share: 0.5, diamondUsd: 0.01, minPayoutDiamonds: 1000 };

function needUser(req) {
  const t = req.auth && req.auth.token;
  if (!t) throw new HttpsError("unauthenticated", "Sign in first.");
  if (!(t.email_verified === true || (t.firebase && t.firebase.sign_in_provider === "google.com"))) throw new HttpsError("permission-denied", "Confirm your email first.");
  return req.auth.uid;
}
function isAdmin(req) {
  const t = req.auth && req.auth.token;
  return !!t && t.email_verified === true && ADMINS.includes(String(t.email || "").toLowerCase());
}
async function moneyConfig() {
  try { const d = await db.doc("config/money").get(); return { ...DEFAULT_MONEY, ...(d.exists ? d.data() : {}) }; } catch (e) { return DEFAULT_MONEY; }
}
const round2 = (n) => Math.round(n * 100) / 100;

exports.sendGift = onCall(OPTS, async (req) => {
  const uid = needUser(req);
  const gift = GIFTS[String(req.data.giftId || "")];
  if (!gift) throw new HttpsError("invalid-argument", "Unknown gift.");
  const postId = String(req.data.postId || "");
  const post = await db.doc(`posts/${postId}`).get();
  if (!post.exists) throw new HttpsError("not-found", "This video is not available.");
  const creator = post.data().uid;
  if (!creator || creator === uid) throw new HttpsError("failed-precondition", "You cannot send a gift to yourself.");
  if ((await db.doc(`users/${creator}/blocked/${uid}`).get()).exists) throw new HttpsError("permission-denied", "You cannot send a gift to this person.");
  const cfg = await moneyConfig();
  const diamonds = round2(gift.coins * cfg.share);
  const me = (await db.doc(`users/${uid}`).get()).data() || {};
  const mine = db.doc(`users/${uid}/wallet/main`);
  const theirs = db.doc(`users/${creator}/wallet/earnings`);
  let left = 0;
  await db.runTransaction(async (t) => {
    const w = await t.get(mine);
    const have = w.exists ? (w.data().coins || 0) : 0;
    if (have < gift.coins) throw new HttpsError("failed-precondition", "Not enough coins.");
    left = have - gift.coins;
    t.set(mine, { coins: left }, { merge: true });
    t.set(theirs, { diamonds: FieldValue.increment(diamonds), lifetime: FieldValue.increment(diamonds) }, { merge: true });
    t.set(db.collection("gifts").doc(), { from: uid, fromName: me.username || "someone", to: creator, postId, giftId: req.data.giftId, giftName: gift.name, coins: gift.coins, diamonds, at: FieldValue.serverTimestamp() });
    t.set(db.collection(`users/${creator}/activity`).doc(), { type: "gift", text: "@" + (me.username || "someone") + " sent you a " + gift.name + " 🎁", at: Date.now(), postId });
  });
  return { ok: true, coins: left };
});

const METHODS = ["mpesa", "mobile_money", "paypal", "wise", "bank"];
const clean = (v, n) => String(v == null ? "" : v).replace(/[\u0000-\u001f<>]/g, "").trim().slice(0, n);
const COUNTRY = /^[A-Za-z]{2}$/;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

// Checks the payout details for the chosen way of getting paid, and returns only the fields we keep.
function payoutDetails(method, d) {
  d = d || {};
  if (method === "mpesa") {
    const phone = clean(d.phone, 20).replace(/[\s-]/g, "");
    if (!/^(\+?254|0)[17]\d{8}$/.test(phone)) throw new HttpsError("invalid-argument", "Use a Kenyan M-Pesa number, for example 0712345678.");
    return { phone };
  }
  if (method === "mobile_money") {
    const phone = clean(d.phone, 20).replace(/[\s-]/g, "");
    const country = clean(d.country, 2).toUpperCase();
    const provider = clean(d.provider, 30);
    if (!/^\+?[1-9]\d{7,14}$/.test(phone) || !COUNTRY.test(country) || provider.length < 2) throw new HttpsError("invalid-argument", "Write the provider, the country (2 letters) and the phone number with the country code.");
    return { provider, country, phone };
  }
  if (method === "paypal" || method === "wise") {
    const email = clean(d.email, 80).toLowerCase();
    if (!EMAIL.test(email)) throw new HttpsError("invalid-argument", "Write the email address of your " + (method === "paypal" ? "PayPal" : "Wise") + " account.");
    return { email };
  }
  if (method === "bank") {
    const holder = clean(d.holder, 60), bank = clean(d.bank, 60), country = clean(d.country, 2).toUpperCase();
    const account = clean(d.account, 40).replace(/\s/g, "").toUpperCase();
    const swift = clean(d.swift, 11).replace(/\s/g, "").toUpperCase();
    if (holder.length < 2 || bank.length < 2 || !COUNTRY.test(country) || !/^[A-Z0-9]{6,34}$/.test(account) || (swift && !/^[A-Z0-9]{8}([A-Z0-9]{3})?$/.test(swift))) {
      throw new HttpsError("invalid-argument", "Check the account holder, bank, country (2 letters), account number or IBAN, and SWIFT code.");
    }
    return { holder, bank, country, account, swift };
  }
  throw new HttpsError("invalid-argument", "Choose how you want to be paid.");
}

exports.requestPayout = onCall(OPTS, async (req) => {
  const uid = needUser(req);
  const cfg = await moneyConfig();
  const diamonds = round2(Number(req.data.diamonds));
  const method = String(req.data.method || "");
  if (!METHODS.includes(method)) throw new HttpsError("invalid-argument", "Choose how you want to be paid.");
  const details = payoutDetails(method, req.data.details);
  if (!(diamonds >= cfg.minPayoutDiamonds)) throw new HttpsError("failed-precondition", "The smallest payout is " + cfg.minPayoutDiamonds + " diamonds.");
  const pending = await db.collection("payouts").where("uid", "==", uid).where("status", "==", "pending").limit(1).get();
  if (!pending.empty) throw new HttpsError("failed-precondition", "You already have a payout waiting.");
  const wallet = db.doc(`users/${uid}/wallet/earnings`);
  await db.runTransaction(async (t) => {
    const s = await t.get(wallet);
    const have = s.exists ? (s.data().diamonds || 0) : 0;
    if (have < diamonds) throw new HttpsError("failed-precondition", "You do not have that many diamonds.");
    t.set(wallet, { diamonds: round2(have - diamonds) }, { merge: true });
    t.set(db.collection("payouts").doc(), { uid, diamonds, usd: round2(diamonds * cfg.diamondUsd), method, details, status: "pending", at: FieldValue.serverTimestamp() });
  });
  return { ok: true };
});

// The team marks a payout as paid, or rejects it (the diamonds go back to the creator).
exports.adminPayoutDecision = onCall(OPTS, async (req) => {
  if (!isAdmin(req)) throw new HttpsError("permission-denied", "Not allowed.");
  const id = String(req.data.id || "");
  const status = req.data.status === "paid" ? "paid" : "rejected";
  const ref = db.doc(`payouts/${id}`);
  await db.runTransaction(async (t) => {
    const s = await t.get(ref);
    if (!s.exists || s.data().status !== "pending") throw new HttpsError("failed-precondition", "Already decided.");
    const p = s.data();
    if (status === "rejected") t.set(db.doc(`users/${p.uid}/wallet/earnings`), { diamonds: FieldValue.increment(p.diamonds) }, { merge: true });
    t.update(ref, { status, note: String(req.data.note || "").slice(0, 200), decidedAt: FieldValue.serverTimestamp() });
    t.set(db.collection(`users/${p.uid}/activity`).doc(), { type: "payout", text: status === "paid" ? "Your payout of $" + p.usd + " was sent 💸" : "Your payout was not approved. The diamonds are back in your earnings.", at: Date.now() });
  });
  return { ok: true };
});
