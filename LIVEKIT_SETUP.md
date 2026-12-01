# LiveKit setup for Twirlly

The Android app uses LiveKit Android SDK 2.31.0. The LIVE host publishes camera and microphone tracks, while viewer tokens are subscribe-only for audio/video. Both roles can publish LiveKit data for future chat integration.

## Configure server credentials

Keep these values in Firebase Secret Manager. Do not put either value in Android resources, Gradle properties committed to Git, or source code.

```bash
firebase functions:secrets:set LIVEKIT_API_KEY
firebase functions:secrets:set LIVEKIT_API_SECRET
```

Enter the corresponding values from the LiveKit project when prompted. The WebSocket endpoint is configured as `wss://twirlly-l8hctj42.livekit.cloud` in the token service and Android client.

## Deploy the callable functions

The repository's `firebase.json` already points to the root `functions/` directory. From a configured Firebase CLI environment:

```bash
cd functions
npm install
cd ..
firebase deploy --only functions --project twirlly-75313
```

The authenticated Firebase user must have a verified email. `startLiveKitRoom` creates/claims a room for the host, `joinLiveKitRoom` returns a viewer token without A/V publishing rights, and `endLiveKitRoom` closes the room record. The API secret remains server-side.

## Room names

Use a unique, lowercase room name of 3–64 letters, numbers, dashes, or underscores, such as `twirlly-creatorname-20261201`. The app's `LiveKitRoomSession` provides `startAsHost`, `joinAsViewer`, and `endHost`; `LiveKitVideoView` renders the host's local LiveKit video track.

The existing practice-mode `LiveScreen` is not replaced by this SDK layer. Wire `LiveKitRoomSession` into its Go LIVE / End LIVE actions and replace its CameraX preview with `LiveKitVideoView` to activate streaming in that UI. Avoid running its old CameraX preview while LiveKit owns the camera.
