const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { defineSecret } = require("firebase-functions/params");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { AccessToken } = require("livekit-server-sdk");
const crypto = require("crypto");

initializeApp();
const db = getFirestore();
const livekitApiKey = defineSecret("LIVEKIT_API_KEY");
const livekitApiSecret = defineSecret("LIVEKIT_API_SECRET");
const LIVEKIT_URL = "wss://twirlly-l8hctj42.livekit.cloud";

function requireVerifiedUser(request) {
  const auth = request.auth;
  if (!auth) throw new HttpsError("unauthenticated", "Sign in to use LIVE.");
  if (auth.token.email_verified !== true) {
    throw new HttpsError("permission-denied", "Verify your account before using LIVE.");
  }
  return auth.uid;
}

function validateRoomName(value) {
  const roomName = String(value || "").trim();
  if (!/^[a-z0-9][a-z0-9_-]{2,63}$/.test(roomName)) {
    throw new HttpsError("invalid-argument", "Room name must be 3–64 lowercase letters, numbers, dashes, or underscores.");
  }
  return roomName;
}

async function issueRoomToken(uid, roomName, displayName, canPublish) {
  const identity = `${uid}_${crypto.randomBytes(6).toString("hex")}`;
  const name = String(displayName || "Twirlly creator").trim().slice(0, 80) || "Twirlly creator";
  const accessToken = new AccessToken(livekitApiKey.value(), livekitApiSecret.value(), {
    identity,
    name,
    ttl: "15m",
  });
  accessToken.addGrant({
    roomJoin: true,
    room: roomName,
    canPublish,
    canPublishData: true,
    canSubscribe: true,
  });
  return { token: await accessToken.toJwt(), url: LIVEKIT_URL, roomName };
}

exports.startLiveKitRoom = onCall(
  { secrets: [livekitApiKey, livekitApiSecret], enforceAppCheck: false },
  async (request) => {
    const uid = requireVerifiedUser(request);
    const roomName = validateRoomName(request.data.roomName);
    const title = String(request.data.title || "").trim().slice(0, 120);
    const ref = db.collection("liveRooms").doc(roomName);

    await db.runTransaction(async (transaction) => {
      const existing = await transaction.get(ref);
      if (existing.exists && existing.get("active") === true && existing.get("hostUid") !== uid) {
        throw new HttpsError("already-exists", "That LIVE room is already in use.");
      }
      transaction.set(ref, {
        hostUid: uid,
        title,
        active: true,
        startedAt: FieldValue.serverTimestamp(),
      }, { merge: true });
    });

    return issueRoomToken(uid, roomName, request.data.displayName, true);
  },
);

exports.joinLiveKitRoom = onCall(
  { secrets: [livekitApiKey, livekitApiSecret], enforceAppCheck: false },
  async (request) => {
    const uid = requireVerifiedUser(request);
    const roomName = validateRoomName(request.data.roomName);
    const room = await db.collection("liveRooms").doc(roomName).get();
    if (!room.exists || room.get("active") !== true) {
      throw new HttpsError("not-found", "This LIVE is no longer available.");
    }
    if (room.get("hostUid") === uid) {
      throw new HttpsError("failed-precondition", "The host should reconnect as the host.");
    }
    return issueRoomToken(uid, roomName, request.data.displayName, false);
  },
);

exports.endLiveKitRoom = onCall(async (request) => {
  const uid = requireVerifiedUser(request);
  const roomName = validateRoomName(request.data.roomName);
  const ref = db.collection("liveRooms").doc(roomName);
  await db.runTransaction(async (transaction) => {
    const room = await transaction.get(ref);
    if (!room.exists || room.get("hostUid") !== uid) {
      throw new HttpsError("permission-denied", "Only the LIVE host can end this room.");
    }
    transaction.set(ref, { active: false, endedAt: FieldValue.serverTimestamp() }, { merge: true });
  });
  return { ok: true };
});
