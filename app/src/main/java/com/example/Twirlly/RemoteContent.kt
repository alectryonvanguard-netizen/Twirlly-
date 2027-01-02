package com.cipher.twirlly

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

/** A photo or a video (up to 1 minute) that you publish from the Twali admin page. */
class RemoteMedia(val id: String, val type: String, val url: String, val title: String, val text: String, val link: String) {
    val isVideo get() = type == "video"
    val hasMedia get() = url.isNotEmpty()
}

/**
 * Content you can change without a new app version: the picture or video behind the "Time to sleep" and
 * "Time for a break" screens, and a notice shown inside the app. It is read from Firestore (config/notices).
 */
object RemoteContent {
    private val _sleep = MutableStateFlow<RemoteMedia?>(null)
    private val _brk = MutableStateFlow<RemoteMedia?>(null)
    private val _notice = MutableStateFlow<RemoteMedia?>(null)
    val sleep: StateFlow<RemoteMedia?> = _sleep.asStateFlow()
    val brk: StateFlow<RemoteMedia?> = _brk.asStateFlow()
    val notice: StateFlow<RemoteMedia?> = _notice.asStateFlow()
    private var last = 0L
    private var loaded = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("twirlly_remote", Context.MODE_PRIVATE)

    private fun toMap(o: JSONObject): Map<String, Any?> = o.keys().asSequence().associateWith { k ->
        when (val v = o.get(k)) { is JSONObject -> toMap(v); is JSONArray -> null; JSONObject.NULL -> null; else -> v }
    }

    private fun parse(o: Map<*, *>?, needMedia: Boolean = true): RemoteMedia? {
        if (o == null || o["active"] == false) return null
        val url = (o["url"] as? String) ?: ""
        if (url.isNotEmpty() && !url.startsWith("https://")) return null
        // a notice can be only words; the sleep and break screens need a picture or video
        if (url.isEmpty() && (needMedia || (((o["title"] as? String) ?: "").isBlank() && ((o["text"] as? String) ?: "").isBlank()))) return null
        val until = (o["until"] as? Number)?.toLong() ?: 0L
        if (until > 0L && until < System.currentTimeMillis()) return null
        return RemoteMedia(
            (o["id"] as? String) ?: url.hashCode().toString(), (o["type"] as? String) ?: "image", url,
            (o["title"] as? String) ?: "", (o["text"] as? String) ?: "", (o["link"] as? String) ?: ""
        )
    }

    private fun apply(m: Map<*, *>?) {
        _sleep.value = parse(m?.get("sleep") as? Map<*, *>)
        _brk.value = parse(m?.get("break") as? Map<*, *>)
        _notice.value = parse(m?.get("notice") as? Map<*, *>, needMedia = false)
    }

    /** Shows what was saved last time right away, so the screens do not wait for the internet. */
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        try { prefs(ctx).getString("doc", null)?.let { apply(toMap(JSONObject(it))) } } catch (_: Exception) {}
    }

    /** Asks the server for new content (at most every 10 minutes). */
    fun refresh(ctx: Context) {
        val now = System.currentTimeMillis()
        if (now - last < 600_000L) return
        last = now
        val app = ctx.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val d = FirebaseFirestore.getInstance().collection("config").document("notices").get().await()
                val data = d.data ?: emptyMap<String, Any>()
                prefs(app).edit().putString("doc", JSONObject(data).toString()).apply()
                apply(data)
            } catch (_: Exception) {}
        }
    }

    fun seen(ctx: Context, id: String): Boolean = prefs(ctx).getStringSet("seen", emptySet())?.contains(id) == true
    fun markSeen(ctx: Context, id: String) {
        val cur = HashSet(prefs(ctx).getStringSet("seen", emptySet()) ?: emptySet()); cur.add(id)
        prefs(ctx).edit().putStringSet("seen", cur).apply()
    }
}

/** Photo or silent looping video, with a dark layer so the text on top stays readable. */
@Composable
fun RemoteBackground(m: RemoteMedia, modifier: Modifier = Modifier, scrim: Float = 0.45f) {
    val ctx = LocalContext.current
    Box(modifier) {
        if (m.isVideo) {
            val player = remember(m.url) {
                ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(m.url)); repeatMode = Player.REPEAT_MODE_ONE; volume = 0f; prepare(); playWhenReady = true }
            }
            DisposableEffect(player) { onDispose { player.release() } }
            AndroidView(
                factory = { c -> PlayerView(c).apply { this.player = player; useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM } },
                modifier = Modifier.fillMaxSize()
            )
        } else AsyncImage(model = m.url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (scrim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrim)))
    }
}

/** A notice from Twirlly (shown in Inbox > System). */
@Composable
fun NoticeCard(m: RemoteMedia, unread: Boolean, onOpened: () -> Unit) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(20.dp))
            .background(if (unread) Color(0x1FFF2D87) else Color(0x14888888))
    ) {
        if (m.hasMedia) RemoteBackground(m, Modifier.fillMaxWidth().height(190.dp), scrim = 0f)
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (m.title.isNotBlank()) m.title else "From Twirlly", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                if (unread) Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(Color(0xFFFF2D87))) else Text("✓", color = Color.Gray)
            }
            if (m.text.isNotBlank()) Text(m.text, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            if (m.link.startsWith("https://")) Button(
                onClick = { onOpened(); try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(m.link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} },
                modifier = Modifier.padding(top = 8.dp)
            ) { Text("Open") }
        }
    }
}

/** Optional: add NoticeHost() once inside your main screen to show a new notice as a pop-up the first time. */
@Composable
fun NoticeHost() {
    val ctx = LocalContext.current
    val n by RemoteContent.notice.collectAsState()
    var hidden by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { RemoteContent.load(ctx); RemoteContent.refresh(ctx) }
    val m = n
    if (m != null && !hidden && !RemoteContent.seen(ctx, m.id)) {
        Dialog(onDismissRequest = { RemoteContent.markSeen(ctx, m.id); hidden = true }) {
            Column(Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFF14141C))) {
                if (m.hasMedia) RemoteBackground(m, Modifier.fillMaxWidth().height(220.dp), scrim = 0f)
                else Box(Modifier.fillMaxWidth().height(96.dp).background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF7B2FF7), Color(0xFFFF2D87)))), contentAlignment = Alignment.CenterStart) {
                    Text("What's new", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, modifier = Modifier.padding(start = 18.dp))
                }
                Column(Modifier.padding(18.dp)) {
                    Text(if (m.title.isNotBlank()) m.title else "From Twirlly", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    if (m.text.isNotBlank()) Text(m.text, color = Color(0xFFD0D0DC), modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                        if (m.link.startsWith("https://")) TextButton(onClick = {
                            RemoteContent.markSeen(ctx, m.id); hidden = true
                            try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(m.link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                        }) { Text("Open") }
                        Button(onClick = { RemoteContent.markSeen(ctx, m.id); hidden = true }) { Text("Got it") }
                    }
                }
            }
        }
    }
}
