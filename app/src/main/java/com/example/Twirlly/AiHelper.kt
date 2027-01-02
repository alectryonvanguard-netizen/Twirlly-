package com.cipher.twirlly

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** Twirlly AI. The keys, the models, the prices and the daily limits all stay on the server. */
object Ai {
    class Model(val id: String, val label: String, val provider: String, val kind: String, val coins: Int)

    private fun fns() = FirebaseFunctions.getInstance("us-central1")
    private fun msg(e: Exception, fallback: String): String {
        val fe = e as? FirebaseFunctionsException
        return (if (fe != null && fe.code != FirebaseFunctionsException.Code.INTERNAL) fe.message else null) ?: fallback
    }

    private var cache: List<Model>? = null
    /** The models the team connected, for example Gemini, GPT, Claude, NVIDIA. */
    suspend fun models(force: Boolean = false): List<Model> {
        cache?.let { if (!force) return it }
        return try {
            val d = FirebaseFirestore.getInstance().collection("config").document("ai").get().await()
            if (!d.exists() || d.getBoolean("enabled") == false) return emptyList()
            val list = (d.get("models") as? List<*>)?.mapNotNull { m ->
                val x = m as? Map<*, *> ?: return@mapNotNull null
                val id = x["id"] as? String ?: return@mapNotNull null
                Model(id, (x["label"] as? String) ?: id, (x["provider"] as? String) ?: "", (x["kind"] as? String) ?: "chat", (x["coins"] as? Number)?.toInt() ?: 0)
            } ?: emptyList()
            val res = if (list.isNotEmpty()) list else buildList {
                add(Model("default", "Twirlly AI", "", "vision", 0))
                if (d.getBoolean("videoOn") == true) add(Model("default-video", "Video", "", "video", (d.getLong("videoCoins") ?: 250L).toInt()))
            }
            cache = res
            res
        } catch (e: Exception) { emptyList() }
    }

    /** Returns the answer and no error, or no answer and a message to show. */
    suspend fun ask(mode: String, prompt: String, modelId: String? = null, images: List<String> = emptyList()): Pair<String?, String?> = try {
        val args = hashMapOf<String, Any>("mode" to mode, "prompt" to prompt, "images" to images)
        if (modelId != null) args["modelId"] = modelId
        val r = fns().getHttpsCallable("aiAssist").call(args).await()
        Pair((r.data as? Map<*, *>)?.get("text") as? String, null)
    } catch (e: Exception) { Pair(null, msg(e, "Twirlly AI is not available right now.")) }

    fun lines(text: String): List<String> = text.lines().map { it.trim().trimStart('-', '*', '•', ' ').replace(Regex("^\\d+[.)]\\s*"), "").trim() }.map { it.trim('"') }.filter { it.length > 3 }.take(6)

    /** A picture from words, or a changed photo. Returns the picture address, or a message. */
    suspend fun makeImage(prompt: String, modelId: String?, photo: String?): Pair<String?, String?> = try {
        val args = hashMapOf<String, Any>("prompt" to prompt)
        if (modelId != null) args["modelId"] = modelId
        if (photo != null) args["image"] = photo
        val r = fns().getHttpsCallable("aiImage").call(args).await()
        Pair((r.data as? Map<*, *>)?.get("url") as? String, null)
    } catch (e: Exception) { Pair(null, msg(e, "Picture making is not available right now.")) }

    /** Starts a video job (from words, or from a photo). Returns the job id, or a message. */
    suspend fun startVideo(prompt: String, aspect: String, modelId: String?, photo: String?): Pair<String?, String?> = try {
        val args = hashMapOf<String, Any>("prompt" to prompt, "aspect" to aspect)
        if (modelId != null) args["modelId"] = modelId
        if (photo != null) args["image"] = photo
        val r = fns().getHttpsCallable("aiVideoStart").call(args).await()
        Pair((r.data as? Map<*, *>)?.get("jobId") as? String, null)
    } catch (e: Exception) { Pair(null, msg(e, "Video creation is not available right now.")) }

    class VideoState(val status: String, val url: String?, val error: String?)
    suspend fun videoStatus(jobId: String): VideoState = try {
        val d = fns().getHttpsCallable("aiVideoStatus").call(mapOf("jobId" to jobId)).await().data as? Map<*, *>
        VideoState(d?.get("status") as? String ?: "running", d?.get("url") as? String, d?.get("error") as? String)
    } catch (e: Exception) { VideoState("running", null, null) }

    class Job(val id: String, val prompt: String, val status: String, val url: String?, val aspect: String)
    suspend fun recent(): List<Job> {
        val me = Cloud.uid() ?: return emptyList()
        return try {
            FirebaseFirestore.getInstance().collection("aiJobs").whereEqualTo("uid", me).limit(12).get().await().documents
                .sortedByDescending { it.getTimestamp("at")?.seconds ?: 0L }
                .map { Job(it.id, it.getString("prompt") ?: "", it.getString("status") ?: "", it.getString("url"), it.getString("aspect") ?: "9:16") }
        } catch (e: Exception) { emptyList() }
    }
}

/** Remembers which videos and pictures were made by AI, so the post gets the "AI-generated" label by itself, and the model you chose. */
object AiIntent {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("twirlly_ai", Context.MODE_PRIVATE)
    private fun list(ctx: Context, key: String): List<String> = try { prefs(ctx).getString(key, null)?.let { s -> JSONArray(s).let { a -> (0 until a.length()).map { a.getString(it) } } } ?: emptyList() } catch (_: Exception) { emptyList() }
    fun urls(ctx: Context) = list(ctx, "urls")
    fun labeled(ctx: Context) = list(ctx, "done").toSet()
    fun add(ctx: Context, url: String) { prefs(ctx).edit().putString("urls", JSONArray((listOf(url) + urls(ctx)).distinct().take(60)).toString()).apply() }
    fun markLabeled(ctx: Context, cid: String) { prefs(ctx).edit().putString("done", JSONArray((listOf(cid) + list(ctx, "done")).distinct().take(200)).toString()).apply() }
    fun model(ctx: Context, group: String): String? = prefs(ctx).getString("model_$group", null)
    fun setModel(ctx: Context, group: String, id: String) { prefs(ctx).edit().putString("model_$group", id).apply() }
}

/** Labels posts that contain an AI video or picture as AI-generated. Put AiVideoHost(vm) once on the home screen. */
@Composable
fun AiVideoHost(vm: AppViewModel) {
    val ctx = LocalContext.current
    val videos by vm.videos.collectAsState()
    LaunchedEffect(videos) {
        val urls = AiIntent.urls(ctx)
        if (urls.isEmpty()) return@LaunchedEffect
        val done = AiIntent.labeled(ctx)
        videos.filter { it.local && it.cloudId != null && it.cloudId !in done && it.project != null && urls.any { u -> it.project.contains(u) } }.forEach {
            AiLabel.set(it.cloudId!!, true)
            AiIntent.markLabeled(ctx, it.cloudId!!)
        }
    }
}

// ---------- photos and videos you attach ----------
private class Attach(val isVideo: Boolean, val frames: List<String>, val thumb: Bitmap?)

private fun decodeScaled(ctx: Context, uri: Uri, maxSide: Int): Bitmap? {
    val o1 = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o1) }
    var s = 1
    while (max(o1.outWidth, o1.outHeight) / s > maxSide * 2) s *= 2
    val o2 = BitmapFactory.Options().apply { inSampleSize = s }
    val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) } ?: return null
    val sc = maxSide.toFloat() / max(bmp.width, bmp.height)
    return if (sc < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * sc).toInt().coerceAtLeast(1), (bmp.height * sc).toInt().coerceAtLeast(1), true) else bmp
}
private fun b64(b: Bitmap): String { val o = ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 80, o); return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP) }

/** A photo becomes one picture, a video becomes 4 pictures taken along it, so any vision model can "watch" it. */
private suspend fun loadAttachment(ctx: Context, uri: Uri): Attach? = withContext(Dispatchers.IO) {
    try {
        val video = (ctx.contentResolver.getType(uri) ?: "").startsWith("video")
        if (!video) {
            val b = decodeScaled(ctx, uri, 1024) ?: return@withContext null
            Attach(false, listOf(b64(b)), Bitmap.createScaledBitmap(b, 160, (160f * b.height / b.width).toInt().coerceAtLeast(1), true))
        } else {
            val r = MediaMetadataRetriever()
            r.setDataSource(ctx, uri)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val frames = ArrayList<Bitmap>()
            listOf(0.1, 0.35, 0.6, 0.85).forEach { f ->
                r.getFrameAtTime((dur * f * 1000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { raw ->
                    val sc = 768f / max(raw.width, raw.height)
                    frames.add(if (sc < 1f) Bitmap.createScaledBitmap(raw, (raw.width * sc).toInt(), (raw.height * sc).toInt(), true) else raw)
                }
            }
            r.release()
            if (frames.isEmpty()) return@withContext null
            val t = frames[0]
            Attach(true, frames.map { b64(it) }, Bitmap.createScaledBitmap(t, 160, (160f * t.height / t.width).toInt().coerceAtLeast(1), true))
        }
    } catch (e: Exception) { null }
}

private val AI_BRAND = Brush.horizontalGradient(listOf(Color(0xFF00E5FF), Color(0xFF7B2FF7), Color(0xFFFF2D87)))
private val PANEL = Color(0x1AFFFFFF)

@Composable
private fun StudioTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(12.dp)).then(if (selected) Modifier.background(AI_BRAND) else Modifier.background(PANEL)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp)) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
private fun Caption(text: String) = Text(text, color = Color(0xFF8E9BD6), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))

/** The models you can choose from. It shows which one is in use and who runs it. */
@Composable
private fun ModelPicker(models: List<Ai.Model>, kinds: List<String>, group: String, selected: String?, onSelect: (String) -> Unit) {
    val ctx = LocalContext.current
    val list = models.filter { it.kind in kinds }
    Caption("MODEL")
    if (list.isEmpty()) { Text("No model is connected yet. The Twirlly team is setting it up.", color = Color(0xFFFFB74D), fontSize = 12.sp); return }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { m ->
            StudioTab((if (m.kind == "vision") "👁 " else "") + m.label + (if (m.coins > 0) "  🪙" + m.coins else ""), selected == m.id) { AiIntent.setModel(ctx, group, m.id); onSelect(m.id) }
        }
    }
    list.firstOrNull { it.id == selected }?.let { Text("Using: " + it.label + (if (it.provider.isNotBlank()) "  ·  " + it.provider else "") + (if (it.kind == "vision") "  ·  can look at photos and videos" else ""), color = Color(0xFF6F7BB5), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp)) }
}

@Composable
private fun AttachRow(attach: Attach?, label: String, onPick: () -> Unit, onClear: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        if (attach?.thumb != null) {
            Image(attach.thumb.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.size(54.dp).clip(RoundedCornerShape(10.dp)))
            Text(if (attach.isVideo) "Video added (4 moments)" else "Photo added", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp))
            TextButton(onClick = onClear) { Text("Remove", color = Color(0xFFFF6B6B)) }
        } else TextButton(onClick = onPick) { Text(label) }
    }
}

/** Three caption ideas for a post. Pick one and it fills the description. */
@Composable
fun AiCaptionDialog(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var idea by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var options by remember { mutableStateOf<List<String>>(emptyList()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("✨ Write it with AI") },
        text = {
            Column {
                OutlinedTextField(idea, { idea = it.take(200) }, label = { Text("What is your video about?") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                Button(enabled = idea.trim().length >= 3 && !busy, onClick = {
                    busy = true; error = ""
                    scope.launch { val (t, e) = Ai.ask("caption", idea); busy = false; if (t != null) options = Ai.lines(t) else error = e ?: "" }
                }, modifier = Modifier.padding(top = 8.dp)) { Text(if (busy) "Thinking..." else "Write captions") }
                if (error.isNotBlank()) Text(error, color = Color(0xFFFF6B6B), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                options.forEach { o -> Text(o, fontSize = 14.sp, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x22888888)).clickable { onPick(o) }.padding(12.dp)) }
                if (options.isNotEmpty()) Text("Tap one to use it.", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

private class AiMsg(val mine: Boolean, val text: String)

/** Twirlly AI Studio: videos, pictures, chat, captions and ideas. You choose the model. Add photos and videos. */
@Composable
fun AiAssistantDialog(vm: AppViewModel, onClose: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var models by remember { mutableStateOf<List<Ai.Model>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { models = Ai.models(force = true); loaded = true }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF05070F), Color(0xFF120A2A)))).statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(AI_BRAND), contentAlignment = Alignment.Center) { Text("✨", fontSize = 20.sp) }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text("Twirlly AI Studio", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text(if (models.isEmpty()) (if (loaded) "Not connected yet" else "Loading...") else models.size.toString() + " models ready. You choose.", color = Color(0xFF8E9BD6), fontSize = 11.sp)
                }
                TextButton(onClick = onClose) { Text("Close", color = Color.White) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("🎬 Video", "🖼️ Image", "💬 Chat", "✍️ Captions", "💡 Ideas").forEachIndexed { i, n -> StudioTab(n, tab == i) { tab = i } }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> VideoTab(vm, models)
                    1 -> ImageTab(vm, models)
                    2 -> ChatTab(models, "chat", "Hi! I can help you plan videos, write hooks and use the editor. You can add a photo or a video and ask me about it.", "Ask me anything about your videos")
                    3 -> ChatTab(models, "caption", "Tell me what your video is about, or add a photo or video, and I will write 3 captions with hashtags.", "For example: my dog learning to skateboard")
                    else -> ChatTab(models, "ideas", "Tell me a topic, or add a photo or video, and I will give you 5 video ideas with hooks.", "For example: cooking for students")
                }
            }
            Text("AI can make mistakes. Videos and pictures made with AI get an \"AI-generated\" label when you post them.", color = Color(0xFF6F7BB5), fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp))
        }
    }
}

private val STYLES = listOf(
    "Cinematic" to "cinematic, shallow depth of field, film lighting", "Realistic" to "photorealistic, natural light", "Anime" to "anime style, vibrant colours",
    "3D" to "3D animated, soft studio lighting", "Vintage" to "vintage film look, grain", "Neon" to "neon cyberpunk night city"
)

private fun openInEditor(ctx: Context, vm: AppViewModel, url: String, isVideo: Boolean, aspect: String) {
    val portrait = aspect == "9:16"
    val clip = Clip(id = System.nanoTime(), path = url, isVideo = isVideo, srcMs = if (isVideo) 8000L else 0L, inMs = 0L, outMs = if (isVideo) 8000L else 3000L, w = if (portrait) 720 else 1280, h = if (portrait) 1280 else 720)
    val p = if (isVideo) Project().copy(clips = listOf(clip), aspect = if (portrait) 9f / 16f else 16f / 9f) else Project().copy(clips = listOf(clip))
    val json = p.toJson()
    vm.saveDraft(json, "AI " + (if (isVideo) "video" else "picture"))
    AiIntent.add(ctx, url)
    RemixBridge.draft.value = json
    Toast.makeText(ctx, "Saved in Profile > Drafts. Opening the editor...", Toast.LENGTH_SHORT).show()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoTab(vm: AppViewModel, models: List<Ai.Model>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }
    var aspect by remember { mutableStateOf("9:16") }
    var style by remember { mutableStateOf<String?>(null) }
    var photo by remember { mutableStateOf<Attach?>(null) }
    var modelId by remember { mutableStateOf(AiIntent.model(ctx, "video")) }
    var phase by remember { mutableStateOf("idle") }
    var elapsed by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    var url by remember { mutableStateOf<String?>(null) }
    var busyPrompt by remember { mutableStateOf(false) }
    var coins by remember { mutableLongStateOf(0L) }
    var recent by remember { mutableStateOf<List<Ai.Job>>(emptyList()) }
    val picked = models.firstOrNull { it.id == modelId && it.kind == "video" } ?: models.firstOrNull { it.kind == "video" }
    val cost = picked?.coins?.takeIf { it > 0 } ?: 250
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { photo = loadAttachment(ctx, u)?.takeIf { !it.isVideo } ?: run { Toast.makeText(ctx, "Choose a photo", Toast.LENGTH_SHORT).show(); null } } }
    DisposableEffect(Unit) { val r = Money.listenCoins { coins = it }; onDispose { r?.remove() } }
    LaunchedEffect(Unit) {
        recent = Ai.recent()
        var changed = false
        recent.filter { it.status == "running" }.forEach { if (Ai.videoStatus(it.id).status != "running") changed = true }
        if (changed) recent = Ai.recent()
    }
    fun generate() {
        val full = prompt.trim() + (style?.let { s -> STYLES.firstOrNull { it.first == s }?.second?.let { ", $it" } } ?: "")
        phase = "running"; elapsed = 0; error = ""; url = null
        scope.launch {
            val (jid, err) = Ai.startVideo(full, aspect, picked?.id, photo?.frames?.firstOrNull())
            if (jid == null) { phase = "error"; error = err ?: "Could not start."; return@launch }
            val t0 = System.currentTimeMillis()
            while (true) {
                delay(6000)
                elapsed = ((System.currentTimeMillis() - t0) / 1000).toInt()
                val st = Ai.videoStatus(jid)
                if (st.status == "done" && st.url != null) { url = st.url; phase = "done"; recent = Ai.recent(); break }
                if (st.status == "failed") { phase = "error"; error = st.error ?: "The video could not be made."; break }
                if (elapsed > 600) { phase = "error"; error = "This is taking a long time. Close this screen and check again in a few minutes. Your video will appear in Recent videos."; break }
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Box(Modifier.fillMaxWidth().height(if (aspect == "9:16") 340.dp else 200.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF0B0E1C)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
            val u = url
            when {
                phase == "done" && u != null -> PlayerLayer(Video(id = 99L, url = u, user = "twirlly_ai", caption = prompt, music = "AI sound", likes = 0), true, false) { }
                phase == "running" -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color(0xFF00E5FF))
                    Text("Creating your video...", color = Color.White, modifier = Modifier.padding(top = 12.dp), fontWeight = FontWeight.Bold)
                    Text(when { elapsed < 20 -> "Starting the camera"; elapsed < 70 -> "Rendering the scene"; else -> "Adding sound and polish" } + "  ·  " + elapsed + " s", color = Color(0xFF8E9BD6), fontSize = 12.sp)
                    Text("Usually 1 to 3 minutes", color = Color(0xFF6F7BB5), fontSize = 11.sp)
                }
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("🎬", fontSize = 44.sp); Text("Your video shows here", color = Color(0xFF8E9BD6), fontSize = 13.sp) }
            }
        }
        if (phase == "done" && url != null) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { openInEditor(ctx, vm, url!!, true, aspect) }) { Text("✂️ Edit and post") }
            OutlinedButton(onClick = { phase = "idle" }) { Text("Make another") }
        }
        if (phase == "error") Text(error, color = Color(0xFFFF6B6B), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))

        ModelPicker(models, listOf("video"), "video", picked?.id) { modelId = it }
        Caption("PROMPT")
        OutlinedTextField(
            prompt, { prompt = it.take(500) }, placeholder = { Text("Describe the video: who, what happens, where, the mood, the camera", color = Color(0xFF6F7BB5)) },
            minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Color.White, focusedContainerColor = PANEL, unfocusedContainerColor = PANEL)
        )
        TextButton(enabled = prompt.trim().length >= 4 && !busyPrompt, onClick = {
            busyPrompt = true
            scope.launch { val (t, e) = Ai.ask("vprompt", prompt, null, photo?.frames ?: emptyList()); busyPrompt = false; if (t != null) prompt = t.take(500) else Toast.makeText(ctx, e ?: "Try again", Toast.LENGTH_SHORT).show() }
        }) { Text(if (busyPrompt) "Improving..." else "✨ Make my prompt better") }
        Caption("START FROM A PHOTO (OPTIONAL)")
        AttachRow(photo, "📷 Add a photo to bring to life", { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, { photo = null })
        Caption("STYLE")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { STYLES.forEach { (n, _) -> StudioTab(n, style == n) { style = if (style == n) null else n } } }
        Caption("SHAPE")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { StudioTab("Vertical 9:16", aspect == "9:16") { aspect = "9:16" }; StudioTab("Wide 16:9", aspect == "16:9") { aspect = "16:9" } }
        Button(enabled = picked != null && phase != "running" && prompt.trim().length >= 8, onClick = { generate() }, modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(54.dp), shape = RoundedCornerShape(16.dp)) {
            Text(if (phase == "running") "Creating..." else "🎬  Create video  ·  🪙 $cost", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
        }
        Text("You have 🪙 $coins coins. If a video fails, your coins come back.", color = Color(0xFF8E9BD6), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        if (recent.isNotEmpty()) {
            Caption("RECENT VIDEOS")
            recent.forEach { j ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(14.dp)).background(PANEL).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(j.prompt, color = Color.White, fontSize = 13.sp, maxLines = 2)
                        Text(when (j.status) { "done" -> "Ready"; "failed" -> "Did not work (coins returned)"; else -> "Still being made" }, color = Color(0xFF8E9BD6), fontSize = 11.sp)
                    }
                    if (j.status == "done" && j.url != null) {
                        TextButton(onClick = { url = j.url; aspect = j.aspect; phase = "done"; prompt = j.prompt }) { Text("Watch") }
                        TextButton(onClick = { openInEditor(ctx, vm, j.url, true, j.aspect) }) { Text("Edit") }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun ImageTab(vm: AppViewModel, models: List<Ai.Model>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<Attach?>(null) }
    var modelId by remember { mutableStateOf(AiIntent.model(ctx, "image")) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var url by remember { mutableStateOf<String?>(null) }
    val picked = models.firstOrNull { it.id == modelId && it.kind == "image" } ?: models.firstOrNull { it.kind == "image" }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { photo = loadAttachment(ctx, u)?.takeIf { !it.isVideo } ?: run { Toast.makeText(ctx, "Choose a photo", Toast.LENGTH_SHORT).show(); null } } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Box(Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF0B0E1C)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
            val u = url
            when {
                u != null -> AsyncImage(model = u, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                busy -> Column(horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(color = Color(0xFF00E5FF)); Text("Painting...", color = Color.White, modifier = Modifier.padding(top = 10.dp)) }
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("🖼️", fontSize = 44.sp); Text("Your picture shows here", color = Color(0xFF8E9BD6), fontSize = 13.sp) }
            }
        }
        if (url != null) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { openInEditor(ctx, vm, url!!, false, "9:16") }) { Text("✂️ Use in the editor") }
            OutlinedButton(onClick = { url = null }) { Text("Clear") }
        }
        if (error.isNotBlank()) Text(error, color = Color(0xFFFF6B6B), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        ModelPicker(models, listOf("image"), "image", picked?.id) { modelId = it }
        Caption("PHOTO TO CHANGE (OPTIONAL)")
        AttachRow(photo, "📷 Add a photo to edit", { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, { photo = null })
        Caption(if (photo != null) "WHAT SHOULD CHANGE?" else "DESCRIBE THE PICTURE")
        OutlinedTextField(
            prompt, { prompt = it.take(500) }, placeholder = { Text(if (photo != null) "For example: make it sunset, remove the person on the left" else "For example: a red sports car on a beach at sunrise", color = Color(0xFF6F7BB5)) },
            minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Color.White, focusedContainerColor = PANEL, unfocusedContainerColor = PANEL)
        )
        Button(enabled = picked != null && !busy && prompt.trim().length >= 3, onClick = {
            busy = true; error = ""; url = null
            scope.launch { val (u, e) = Ai.makeImage(prompt, picked?.id, photo?.frames?.firstOrNull()); busy = false; if (u != null) url = u else error = e ?: "Try again" }
        }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(52.dp), shape = RoundedCornerShape(16.dp)) {
            Text(if (busy) "Working..." else (if (photo != null) "🪄  Change my photo" else "🖼️  Make the picture") + (picked?.coins?.takeIf { it > 0 }?.let { "  ·  🪙 $it" } ?: ""), fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun ChatTab(models: List<Ai.Model>, mode: String, hello: String, hint: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val msgs = remember(mode) { mutableStateListOf(AiMsg(false, hello)) }
    var text by remember(mode) { mutableStateOf("") }
    var busy by remember(mode) { mutableStateOf(false) }
    var attach by remember(mode) { mutableStateOf<Attach?>(null) }
    var modelId by remember { mutableStateOf(AiIntent.model(ctx, "chat")) }
    val picked = models.firstOrNull { it.id == modelId && (it.kind == "vision" || it.kind == "chat") } ?: models.firstOrNull { it.kind == "vision" || it.kind == "chat" }
    val state = rememberLazyListState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { attach = loadAttachment(ctx, u) ?: run { Toast.makeText(ctx, "Could not read this file", Toast.LENGTH_SHORT).show(); null } } }
    LaunchedEffect(msgs.size) { state.animateScrollToItem(msgs.size - 1) }
    fun send() {
        val p = text.trim()
        if (busy || p.isEmpty()) return
        val frames = attach?.frames ?: emptyList()
        text = ""; msgs.add(AiMsg(true, (if (attach != null) (if (attach!!.isVideo) "🎞 " else "🖼 ") else "") + p)); busy = true
        scope.launch {
            val (t, e) = Ai.ask(mode, p, picked?.id, frames)
            msgs.add(AiMsg(false, t ?: e ?: "Something went wrong."))
            busy = false
        }
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 12.dp)) { ModelPicker(models, listOf("vision", "chat"), "chat", picked?.id) { modelId = it } }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = state, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
            items(msgs) { m ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start) {
                    Text(m.text, color = Color.White, fontSize = 15.sp, modifier = Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp)).then(if (m.mine) Modifier.background(Color(0xFF7B2FF7)) else Modifier.background(Color(0x26FFFFFF))).padding(horizontal = 14.dp, vertical = 10.dp))
                }
            }
            if (busy) item { Text("Thinking...", color = Color(0xFFB8C4FF), fontSize = 13.sp) }
        }
        if (attach != null && picked?.kind == "chat") Text("This model cannot look at photos. Choose a model marked 👁.", color = Color(0xFFFFB74D), fontSize = 11.sp, modifier = Modifier.padding(horizontal = 14.dp))
        Column(Modifier.padding(horizontal = 12.dp)) { AttachRow(attach, "📎 Add a photo or video", { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }, { attach = null }) }
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                text, { text = it.take(500) }, Modifier.weight(1f), placeholder = { Text(hint, color = Color(0xFF8E9BD6)) }, shape = RoundedCornerShape(24.dp), maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Color.White)
            )
            Button(enabled = text.isNotBlank() && !busy && picked != null, onClick = { send() }, modifier = Modifier.padding(start = 8.dp)) { Text("Send") }
        }
    }
}
