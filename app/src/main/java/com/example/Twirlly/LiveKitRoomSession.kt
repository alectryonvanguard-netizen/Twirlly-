package com.example.twirlly

import android.content.Context
import io.livekit.android.ConnectOptions
import io.livekit.android.LiveKit
import io.livekit.android.RoomOptions
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

/**
 * Owns one LiveKit connection for a Twirlly LIVE session.
 *
 * The client receives short-lived tokens from authenticated Firebase callable functions;
 * LiveKit API credentials must never be embedded in the Android application.
 */
class LiveKitRoomSession(context: Context) {
    private val appContext = context.applicationContext
    private val functions = FirebaseFunctions.getInstance("us-central1")

    @Volatile
    var room: Room? = null
        private set

    @Volatile
    var videoTrack: VideoTrack? = null
        private set

    /** Start a room and publish this creator's camera and microphone. */
    suspend fun startAsHost(roomName: String, title: String, displayName: String) {
        connect("startLiveKitRoom", roomName, title, displayName, publishMedia = true)
    }

    /** Join an existing LIVE as a viewer. The token can subscribe and send data, but cannot publish A/V. */
    suspend fun joinAsViewer(roomName: String, displayName: String) {
        connect("joinLiveKitRoom", roomName, "", displayName, publishMedia = false)
    }

    private suspend fun connect(
        functionName: String,
        roomName: String,
        title: String,
        displayName: String,
        publishMedia: Boolean,
    ) {
        check(room == null) { "This LiveKit session is already connected." }
        require(roomName.matches(Regex("^[a-z0-9][a-z0-9_-]{2,63}$"))) { "Invalid LIVE room name." }

        val result = functions.getHttpsCallable(functionName)
            .call(hashMapOf("roomName" to roomName, "title" to title, "displayName" to displayName))
            .await()
        val data = result.data as? Map<*, *> ?: error("The LIVE token service returned an invalid response.")
        val token = data["token"] as? String ?: error("The LIVE token service did not return a token.")
        val serverUrl = data["url"] as? String ?: LIVEKIT_URL

        val createdRoom = LiveKit.create(
            appContext,
            RoomOptions(adaptiveStream = true, dynacast = true),
        )
        try {
            // Start with no automatic media so viewer credentials never enable local capture.
            createdRoom.connect(
                url = serverUrl,
                token = token,
                options = ConnectOptions(autoSubscribe = true, audio = false, video = false),
            )
            if (publishMedia) {
                check(createdRoom.localParticipant.setCameraEnabled(true)) { "Could not publish the camera." }
                check(createdRoom.localParticipant.setMicrophoneEnabled(true)) { "Could not publish the microphone." }
                videoTrack = createdRoom.localParticipant
                    .getTrackPublication(Track.Source.CAMERA)
                    ?.track as? VideoTrack
            }
            room = createdRoom
        } catch (e: Exception) {
            createdRoom.disconnect()
            createdRoom.release()
            throw e
        }
    }

    /** End a host session on the server and release camera/network resources. */
    suspend fun endHost(roomName: String) {
        try {
            functions.getHttpsCallable("endLiveKitRoom")
                .call(hashMapOf("roomName" to roomName))
                .await()
        } finally {
            disconnect()
        }
    }

    fun disconnect() {
        videoTrack = null
        room?.let {
            it.disconnect()
            it.release()
        }
        room = null
    }

    companion object {
        const val LIVEKIT_URL = "wss://twirlly-l8hctj42.livekit.cloud"
    }
}

/** Attach a LiveKit video track to the SDK's WebRTC renderer inside Compose. */
@androidx.compose.runtime.Composable
fun LiveKitVideoView(
    session: LiveKitRoomSession,
    mirror: Boolean = false,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
) {
    val track = session.videoTrack
    val room = session.room
    if (track == null || room == null) return

    androidx.compose.runtime.key(track) {
        androidx.compose.runtime.DisposableEffect(room, track) {
            var renderer: TextureViewRenderer? = null
            onDispose {
                renderer?.let {
                    track.removeRenderer(it)
                    it.release()
                }
            }
        }
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { viewContext ->
                TextureViewRenderer(viewContext).also { view ->
                    room.initVideoRenderer(view)
                    view.setMirror(mirror)
                    track.addRenderer(view)
                }
            },
            update = { it.setMirror(mirror) },
            modifier = modifier,
        )
    }
}
