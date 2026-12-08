// Push notifications and safety checks for Twirlly.
// Add ONE line to functions/index.js (near the top, after the other requires):
//     Object.assign(exports, require("./notifications"));
// Needs firebase-functions 5 or newer and firebase-admin 12 or newer (your package.json already has them).
const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { initializeApp, getApps } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");

if (!getApps().length) initializeApp();
const db = getFirestore();

// Use the same region as your Firestore database if it is not in the US (for example "europe-west1").
const OPTS = { region: "us-central1" };

const DEFAULTS = { messages: true, requests: true, follows: true, comments: true, likes: true, preview: true, quietOn: false, quietStart: 23, quietEnd: 7 };

async function prefsOf(uid) {
  const s = await db.doc(`users/${uid}/notify/main`).get();
  return { ...DEFAULTS, ...(s.exists ? s.data() : {}) };
}

// Quiet hours use the hour on the person's phone (their time zone offset is saved with the device).
function inQuiet(p, tzMin) {
  if (!p.quietOn) return false;
  const h = Math.floor((((Date.now() / 60000 + (tzMin || 0)) % 1440) + 1440) % 1440 / 60);
  const a = Number(p.quietStart), b = Number(p.quietEnd);
  return a > b ? h >= a || h < b : h >= a && h < b;
}

async function isBlocked(by, other) {
  return (await db.doc(`users/${by}/blocked/${other}`).get()).exists;
}
async function follows(a, b) {
  return (await db.doc(`follows/${a}_${b}`).get()).exists;
}

// Counts messages per minute. More than 30 in a minute is treated as spam.
async function tooFast(uid) {
  const ref = db.doc(`rates/${uid}`);
  const now = Date.now();
  return db.runTransaction(async (t) => {
    const s = await t.get(ref);
    let d = s.exists ? s.data() : { n: 0, at: now };
    if (now - d.at > 60000) d = { n: 0, at: now };
    d.n += 1;
    t.set(ref, d);
    return d.n > 30;
  });
}

async function activity(uid, data) {
  await db.collection(`users/${uid}/activity`).add({ ...data, at: new Date(), read: false });
}

// Sends a data message to every phone of this person. The app builds the notification itself.
async function push(uid, pref, title, body, data) {
  const p = await prefsOf(uid);
  if (p[pref] === false) return;
  const toks = await db.collection("pushTokens").where("uid", "==", uid).get();
  if (toks.empty) return;
  const quiet = toks.docs.every((d) => inQuiet(p, d.data().tz));
  if (quiet) return;
  const tokens = toks.docs.map((d) => d.id);
  const payload = { title, body, ...Object.fromEntries(Object.entries(data || {}).map(([k, v]) => [k, String(v)])) };
  const res = await getMessaging().sendEachForMulticast({ tokens, data: payload, android: { priority: "high" } });
  const dead = [];
  res.responses.forEach((r, i) => {
    const c = r.error && r.error.code;
    if (c === "messaging/registration-token-not-registered" || c === "messaging/invalid-registration-token") dead.push(tokens[i]);
  });
  await Promise.all(dead.map((t) => db.doc(`pushTokens/${t}`).delete()));
}

function preview(m, name, p) {
  if (p.preview === false) return "New message";
  if (m.postId) return "🎬 sent you a video";
  const k = m.kind || "text";
  if (k === "photo") return "📷 Photo";
  if (k === "video") return "🎥 Video";
  if (k === "voice") return "🎤 Voice message";
  if (k === "file") return "📎 " + (m.fileName || "File");
  if (k === "sticker") return "✨ Sticker";
  if (k === "gif") return "GIF";
  return String(m.text || "").slice(0, 120) || "New message";
}

// A new chat message: safety checks first, then the notification.
exports.onChatMessage = onDocumentCreated({ ...OPTS, document: "chats/{chatId}/messages/{mid}" }, async (event) => {
  const m = event.data.data();
  const chatRef = db.doc(`chats/${event.params.chatId}`);
  const chatSnap = await chatRef.get();
  if (!chatSnap.exists) return;
  const chat = chatSnap.data();
  const members = chat.members || [];
  const sender = m.from;
  const to = members.find((u) => u !== sender);
  if (!to || !members.includes(sender)) return;

  if (await isBlocked(to, sender)) { await event.data.ref.delete(); return; }
  if (await tooFast(sender)) { await event.data.ref.delete(); return; }

  // first message of a chat: the server decides if it is a normal chat or a request
  let status = chat.status || "request";
  let first = false;
  if (!chat.serverChecked) {
    first = true;
    const who = ((await db.doc(`users/${to}/safety/dm`).get()).data() || {}).who || "everyone";
    const toFollowsSender = await follows(to, sender);
    if (who === "nobody" || (who === "following" && !toFollowsSender)) status = "declined";
    else status = toFollowsSender ? "accepted" : "request";
    await chatRef.update({ status, requestedBy: chat.requestedBy || sender, serverChecked: true });
  }
  if (status === "declined") return;
  if ((await db.doc(`users/${to}/muted/${event.params.chatId}`).get()).exists) return;

  const names = chat.names || {};
  const name = names[sender] || "someone";
  const p = await prefsOf(to);
  if (status === "accepted") {
    await push(to, "messages", "@" + name, preview(m, name, p), { type: "message", chatId: event.params.chatId, tag: event.params.chatId });
  } else if (status === "request" && first) {
    await push(to, "requests", "Message request", "@" + name + " wants to send you a message", { type: "request", chatId: event.params.chatId, tag: "req_" + event.params.chatId });
  }
});

exports.onFollow = onDocumentCreated({ ...OPTS, document: "follows/{id}" }, async (event) => {
  const f = event.data.data();
  if (!f.follower || !f.following || f.follower === f.following) return;
  if (await isBlocked(f.following, f.follower)) return;
  const u = (await db.doc(`users/${f.follower}`).get()).data() || {};
  const name = u.username || "someone";
  await activity(f.following, { type: "follow", from: f.follower, text: "@" + name + " started following you" });
  await push(f.following, "follows", "New follower", "@" + name + " started following you", { type: "follow", user: name, tag: "f_" + f.follower });
});

exports.onComment = onDocumentCreated({ ...OPTS, document: "posts/{postId}/comments/{cid}" }, async (event) => {
  const c = event.data.data();
  const post = (await db.doc(`posts/${event.params.postId}`).get()).data();
  if (!post || !post.uid || post.uid === c.uid) return;
  if (await isBlocked(post.uid, c.uid)) return;
  const text = String(c.text || "").slice(0, 100) || (c.media ? "sent a picture" : "commented");
  await activity(post.uid, { type: "comment", from: c.uid, postId: event.params.postId, text: "@" + c.username + " commented: " + text });
  await push(post.uid, "comments", "@" + c.username + " commented", text, { type: "comment", postId: event.params.postId, tag: "c_" + event.params.postId });
});

// Likes are only announced at milestones so nobody gets hundreds of notifications.
const MILESTONES = new Set([1, 5, 10, 25, 50, 100, 250, 500, 1000, 5000, 10000]);
exports.onLike = onDocumentCreated({ ...OPTS, document: "posts/{postId}/likes/{uid}" }, async (event) => {
  const post = (await db.doc(`posts/${event.params.postId}`).get()).data();
  if (!post || !post.uid || post.uid === event.params.uid) return;
  const n = Number(post.likesCount) || 0;
  if (!MILESTONES.has(n)) return;
  const text = n === 1 ? "Your video got its first like" : "Your video reached " + n + " likes";
  await activity(post.uid, { type: "like", postId: event.params.postId, text });
  await push(post.uid, "likes", "Likes", text, { type: "like", postId: event.params.postId, tag: "l_" + event.params.postId });
});
