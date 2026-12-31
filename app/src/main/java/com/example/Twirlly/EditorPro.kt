package com.cipher.twirlly

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/*
 * Pro tools for the editor. One sheet with the tools other big editors have:
 * one-tap looks, speed ramps, freeze frame, extract audio, split and repeat, text presets, quick captions from a script,
 * text to speech, title and end cards, and whole-video effects.
 * Opened from the "Pro tools" button of the editor (see StudioScreen.kt).
 */

private class Look(val name: String, val filter: Int?, val b: Float, val c: Float, val s: Float)

private val LOOKS = listOf(
    Look("Auto enhance", null, 0.04f, 1.12f, 1.18f), Look("Cinematic", 13, -0.04f, 1.2f, 0.95f), Look("Vivid pop", 4, 0f, 1.1f, 1.3f),
    Look("Soft peach", 16, 0.05f, 0.95f, 1.05f), Look("Film fade", 5, 0.03f, 0.9f, 0.85f), Look("Golden hour", 11, 0.02f, 1.1f, 1.2f),
    Look("Cold night", 3, -0.08f, 1.2f, 0.9f), Look("Black and white", 1, 0f, 1.15f, 1f), Look("Noir", 7, -0.05f, 1.3f, 1f),
    Look("Vintage", 8, 0f, 1.05f, 0.9f), Look("Neon city", 10, 0f, 1.15f, 1.3f), Look("Mint fresh", 12, 0.04f, 1.05f, 1.1f),
    Look("Reset", 0, 0f, 1f, 1f)
)

private class Ramp(val name: String, val parts: List<Triple<Float, Float, Float>>)

private val RAMPS = listOf(
    Ramp("🐢 Slow-mo moment", listOf(Triple(0f, 0.35f, 1f), Triple(0.35f, 0.65f, 0.35f), Triple(0.65f, 1f, 1f))),
    Ramp("⚡ Speed hit", listOf(Triple(0f, 0.4f, 1f), Triple(0.4f, 0.6f, 3f), Triple(0.6f, 1f, 1f))),
    Ramp("🎯 Bullet time", listOf(Triple(0f, 0.45f, 1f), Triple(0.45f, 0.55f, 0.25f), Triple(0.55f, 1f, 1f))),
    Ramp("🌅 Slow start", listOf(Triple(0f, 0.5f, 0.5f), Triple(0.5f, 1f, 1f))),
    Ramp("🏁 Fast finish", listOf(Triple(0f, 0.6f, 1f), Triple(0.6f, 1f, 2.5f)))
)

private val TTS_LANGS = listOf("en" to "English", "sw" to "Kiswahili", "fr" to "Français", "es" to "Español", "ar" to "العربية", "pt" to "Português", "hi" to "हिन्दी", "de" to "Deutsch")

private fun newId(): Long = System.nanoTime() + (0..9999).random()

private fun mkLayer(
    text: String, start: Long, end: Long, size: Float, y: Float, x: Float = 0.5f, bg: Boolean = false, style: Int = 0,
    color: Int = -1, keys: List<Keyframe> = emptyList()
) = Layer(id = newId(), emoji = false, text = text, color = color, size = size, font = 0, bold = true, bg = bg, startMs = start, endMs = end, tr = Tr(x = x, y = y), keys = keys, style = style)

private fun frameFile(ctx: Context, path: String, atMs: Long): String? = try {
    val r = MediaMetadataRetriever()
    val u = mediaUri(path)
    when (u.scheme) {
        "file" -> r.setDataSource(u.path)
        "http", "https" -> r.setDataSource(path, HashMap<String, String>())
        else -> r.setDataSource(ctx, u)
    }
    val bmp = r.getFrameAtTime(atMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
    r.release()
    bmp?.let {
        val f = File(ctx.filesDir, "freeze_" + System.nanoTime() + ".jpg")
        FileOutputStream(f).use { o -> it.compress(Bitmap.CompressFormat.JPEG, 92, o) }
        f.absolutePath
    }
} catch (e: Exception) { null }

/** A picture with big centered text on a colour gradient, used for title cards and end cards. */
private fun makeCard(ctx: Context, text: String, sub: String, c1: Int, c2: Int, aspect: Float): Pair<String, Pair<Int, Int>>? = try {
    val (w, h) = when { aspect > 1.2f -> 1920 to 1080; aspect in 0.9f..1.2f -> 1080 to 1080; else -> 1080 to 1920 }
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val cv = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), c1, c2, Shader.TileMode.CLAMP)
    cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; typeface = Typeface.DEFAULT_BOLD; textSize = w * 0.1f }
    val big = StaticLayout.Builder.obtain(text, 0, text.length, tp, (w * 0.84f).toInt()).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
    val tp2 = TextPaint(tp).apply { typeface = Typeface.DEFAULT; textSize = w * 0.045f; alpha = 210 }
    val small = if (sub.isNotBlank()) StaticLayout.Builder.obtain(sub, 0, sub.length, tp2, (w * 0.84f).toInt()).setAlignment(Layout.Alignment.ALIGN_CENTER).build() else null
    val totalH = big.height + (small?.let { it.height + 40 } ?: 0)
    var y = (h - totalH) / 2f
    cv.save(); cv.translate(w * 0.08f, y); big.draw(cv); cv.restore()
    y += big.height + 40
    if (small != null) { cv.save(); cv.translate(w * 0.08f, y); small.draw(cv); cv.restore() }
    val f = File(ctx.filesDir, "card_" + System.nanoTime() + ".jpg")
    FileOutputStream(f).use { o -> bmp.compress(Bitmap.CompressFormat.JPEG, 92, o) }
    f.absolutePath to (w to h)
} catch (e: Exception) { null }

@Composable
private fun PChip(text: String, selected: Boolean = false, onClick: () -> Unit) = FilterChip(selected, onClick, label = { Text(text, fontSize = 13.sp) })

@Composable
private fun PBtn(text: String, onClick: () -> Unit) = OutlinedButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) { Text(text, fontSize = 13.sp) }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProToolsSheet(
    project: Project, t: Long, premium: Boolean, selClipId: Long?, username: String,
    change: ((Project) -> Project) -> Unit, toast: (String) -> Unit, needPremium: () -> Unit, onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val main = remember { Handler(Looper.getMainLooper()) }
    var tab by remember { mutableIntStateOf(0) }
    var allClips by remember { mutableStateOf(false) }
    var script by remember { mutableStateOf("") }
    var cardText by remember { mutableStateOf("") }
    var cardSub by remember { mutableStateOf("") }
    var ttsText by remember { mutableStateOf("") }
    var ttsLang by remember { mutableStateOf("en") }
    var ttsReady by remember { mutableStateOf(false) }
    var ttsBusy by remember { mutableStateOf(false) }
    val ttsRef = remember { arrayOfNulls<TextToSpeech>(1) }
    DisposableEffect(Unit) {
        ttsRef[0] = TextToSpeech(ctx) { st -> ttsReady = st == TextToSpeech.SUCCESS }
        onDispose { ttsRef[0]?.shutdown() }
    }
    val total = project.totalMs()
    val starts = project.starts()
    val idx = project.clips.indexOfFirst { it.id == selClipId }
    val sc = project.clips.getOrNull(idx)
    val aspect = if (project.aspect > 0f) project.aspect else project.clips.firstOrNull()?.let { if (it.h > 0) it.w.toFloat() / it.h else 0.5625f } ?: 0.5625f
    val tabs = listOf("Looks", "Speed", "Clip", "Text", "Audio", "Video")

    fun forClips(f: (Clip) -> Clip) {
        if (project.clips.isEmpty()) { toast("Add a photo or video first"); return }
        change { p -> p.copy(clips = p.clips.map { if (allClips || sc == null || it.id == sc.id) f(it) else it }) }
    }
    fun needVideo(): Clip? {
        if (sc == null) { toast("Select a clip in the timeline first"); return null }
        if (!sc.isVideo) { toast("This works on video clips"); return null }
        return sc
    }
    fun addLayers(vararg ls: Layer) { change { p -> p.copy(layers = p.layers + ls) } ; toast("Added") }
    fun layerStart() = t.coerceIn(0L, (total - 300L).coerceAtLeast(0L))
    fun layerEnd(start: Long, len: Long) = (start + len).coerceAtMost(maxOf(total, start + 300L))

    ModalBottomSheet(onDismissRequest = onClose, containerColor = Color(0xFF1B1B1B)) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).navigationBarsPadding().padding(horizontal = 14.dp)) {
            Text("Pro tools", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tabs.forEachIndexed { i, n -> PChip(n, tab == i) { tab = i } }
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                when (tab) {
                    0 -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (sc != null) PChip("This clip", !allClips) { allClips = false }
                            PChip("All clips", allClips || sc == null) { allClips = true }
                        }
                        Text("One tap sets the colour look. You can still fine tune it in Adjust.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            LOOKS.forEach { l -> PChip(l.name) { forClips { c -> c.copy(filter = l.filter ?: c.filter, brightness = l.b, contrast = l.c, saturation = l.s) }; toast(l.name) } }
                        }
                    }
                    1 -> {
                        Text("Speed ramps cut the selected video clip into parts that play at different speeds.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            RAMPS.forEach { r ->
                                PChip(r.name) {
                                    val c = needVideo() ?: return@PChip
                                    val len = (c.outMs - c.inMs).coerceAtLeast(900L)
                                    val parts = r.parts.mapIndexed { i, (a, b, sp) ->
                                        val i0 = c.inMs + (len * a).toLong()
                                        val o0 = c.inMs + (len * b).toLong()
                                        c.copy(id = if (i == 0) c.id else newId(), inMs = i0, outMs = o0.coerceAtLeast(i0 + 100L), speed = sp, trans = if (i == 0) c.trans else 0, keys = if (i == 0) c.keys else emptyList())
                                    }
                                    change { p -> p.copy(clips = p.clips.flatMap { if (it.id == c.id) parts else listOf(it) }) }
                                    toast("Speed ramp added")
                                }
                            }
                        }
                        Text("Whole clip speed", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(top = 10.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 3f, 4f).forEach { s -> PChip(if (s == 1f) "Normal" else s.toString().removeSuffix(".0") + "x", sc?.speed == s) { val c = needVideo() ?: return@PChip; change { p -> p.copy(clips = p.clips.map { if (it.id == c.id) it.copy(speed = s) else it }) } } }
                        }
                    }
                    2 -> {
                        Text(if (sc == null) "Select a clip in the timeline to use these." else "Selected clip: " + timeStr(sc.durMs), color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            PBtn("❄️ Freeze frame (2 s)") {
                                val c = needVideo() ?: return@PBtn
                                val lt = t - starts[idx]
                                if (lt < 300 || lt > c.durMs - 300) { toast("Move the playhead inside the clip"); return@PBtn }
                                val src = c.inMs + (lt * c.speed).toLong()
                                scope.launch {
                                    val file = withContext(Dispatchers.IO) { frameFile(ctx, c.path, src) }
                                    if (file == null) { toast("Could not take the frame"); return@launch }
                                    val first = c.copy(outMs = src, keys = c.keys.filter { it.tMs <= lt })
                                    val still = Clip(id = newId(), path = file, isVideo = false, srcMs = 0, inMs = 0, outMs = 2000L, w = c.w, h = c.h)
                                    val second = c.copy(id = newId(), inMs = src, trans = 0, keys = emptyList())
                                    change { p -> p.copy(clips = p.clips.flatMap { if (it.id == c.id) listOf(first, still, second) else listOf(it) }) }
                                    toast("Freeze frame added")
                                }
                            }
                            PBtn("🎵 Extract audio") {
                                val c = needVideo() ?: return@PBtn
                                val a = AudioClip(id = newId(), path = c.path, name = "Audio from clip", srcMs = c.srcMs, inMs = c.inMs, outMs = c.outMs, startMs = starts[idx])
                                change { p -> p.copy(audios = p.audios + a, clips = p.clips.map { if (it.id == c.id) it.copy(volume = 0f) else it }) }
                                toast("Audio is now its own track. The clip is silent.")
                            }
                            PBtn("🔇 Remove clip sound") { val c = needVideo() ?: return@PBtn; change { p -> p.copy(clips = p.clips.map { if (it.id == c.id) it.copy(volume = 0f) else it }) } }
                            listOf(2, 3, 4).forEach { n ->
                                PBtn("✂️ Split in $n") {
                                    val c = sc ?: run { toast("Select a clip first"); return@PBtn }
                                    val len = c.outMs - c.inMs
                                    if (len < n * 600L) { toast("The clip is too short"); return@PBtn }
                                    val parts = (0 until n).map { i ->
                                        val a = c.inMs + len * i / n
                                        val b = c.inMs + len * (i + 1) / n
                                        c.copy(id = if (i == 0) c.id else newId(), inMs = a, outMs = b, trans = if (i == 0) c.trans else 0, keys = if (i == 0) c.keys else emptyList())
                                    }
                                    change { p -> p.copy(clips = p.clips.flatMap { if (it.id == c.id) parts else listOf(it) }) }
                                }
                            }
                            listOf(2, 3).forEach { n ->
                                PBtn("🔁 Repeat x$n") {
                                    val c = sc ?: run { toast("Select a clip first"); return@PBtn }
                                    val copies = (1 until n).map { c.copy(id = newId(), trans = 0) }
                                    change { p -> p.copy(clips = p.clips.flatMap { if (it.id == c.id) listOf(it) + copies else listOf(it) }) }
                                }
                            }
                            PBtn("↔️ Mirror") {
                                val c = sc ?: run { toast("Select a clip first"); return@PBtn }
                                if (c.keys.isNotEmpty()) { toast("Clear the animations of this clip first"); return@PBtn }
                                change { p -> p.copy(clips = p.clips.map { if (it.id == c.id) it.copy(tr = it.tr.copy(sx = -it.tr.sx)) else it }) }
                            }
                            PBtn("🔍 Zoom to fill") {
                                val c = sc ?: run { toast("Select a clip first"); return@PBtn }
                                if (c.keys.isNotEmpty()) { toast("Clear the animations of this clip first"); return@PBtn }
                                change { p -> p.copy(clips = p.clips.map { if (it.id == c.id) it.copy(tr = it.tr.copy(scale = 1.18f)) else it }) }
                            }
                            PBtn("⏩ Cut first second") { val c = needVideo() ?: return@PBtn; change { p -> p.copy(clips = p.clips.map { if (it.id == c.id && it.outMs - it.inMs > 1500) it.copy(inMs = it.inMs + 1000) else it }) } }
                            PBtn("⏪ Cut last second") { val c = needVideo() ?: return@PBtn; change { p -> p.copy(clips = p.clips.map { if (it.id == c.id && it.outMs - it.inMs > 1500) it.copy(outMs = it.outMs - 1000) else it }) } }
                        }
                    }
                    3 -> {
                        Text("Text that appears at the playhead (" + timeStr(t) + ")", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            PBtn("Big title") {
                                val s = layerStart(); val e = layerEnd(s, 3000)
                                addLayers(mkLayer("Your title", s, e, 0.12f, 0.45f, style = 1, keys = listOf(Keyframe(0, Tr(x = 0.5f, y = 0.45f, scale = 0f)), Keyframe(300, Tr(x = 0.5f, y = 0.45f, scale = 1.2f)), Keyframe(500, Tr(x = 0.5f, y = 0.45f)))))
                            }
                            PBtn("Lower third") {
                                val s = layerStart(); val e = layerEnd(s, 4000)
                                addLayers(mkLayer("Your name", s, e, 0.06f, 0.78f, x = 0.3f, bg = true), mkLayer("What you do", s, e, 0.04f, 0.84f, x = 0.3f))
                            }
                            PBtn("Caption") { val s = layerStart(); addLayers(mkLayer("Your caption", s, layerEnd(s, 3000), 0.055f, 0.85f, bg = true)) }
                            PBtn("Neon sign" + if (premium) "" else " ★") {
                                if (!premium) { needPremium(); return@PBtn }
                                val s = layerStart(); addLayers(mkLayer("NEON", s, layerEnd(s, 3000), 0.14f, 0.5f, style = 2))
                            }
                            PBtn("3 2 1 countdown") {
                                val s = layerStart()
                                addLayers(*listOf("3", "2", "1").mapIndexed { i, n -> mkLayer(n, s + i * 1000L, layerEnd(s + i * 1000L, 1000), 0.3f, 0.5f, style = 1, keys = listOf(Keyframe(0, Tr(scale = 1.6f, alpha = 0f)), Keyframe(250, Tr()))) }.toTypedArray())
                            }
                            PBtn("@" + username.take(12)) { val s = layerStart(); addLayers(mkLayer("@$username", s, layerEnd(s, maxOf(total, 3000L)), 0.04f, 0.06f, x = 0.82f, bg = true)) }
                            PBtn("Follow me") { val s = layerStart(); addLayers(mkLayer("Follow @$username", s, layerEnd(s, 3000), 0.06f, 0.9f, bg = true)) }
                        }
                        Text("Quick captions from a script", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
                        Text("One line per caption. They are spread over " + (if (sc != null) "the selected clip." else "the whole video."), color = Color.Gray, fontSize = 12.sp)
                        OutlinedTextField(script, { script = it.take(1200) }, label = { Text("Your lines") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                        Button(enabled = script.isNotBlank(), onClick = {
                            val lines = script.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(30)
                            val from = if (sc != null) starts[idx] else 0L
                            val to = if (sc != null) from + sc.durMs else total
                            if (to - from < lines.size * 400L) { toast("Not enough time for that many lines"); return@Button }
                            val step = (to - from) / lines.size
                            addLayers(*lines.mapIndexed { i, ln -> mkLayer(ln, from + i * step, from + (i + 1) * step, 0.055f, 0.82f, bg = true) }.toTypedArray())
                            script = ""
                        }, modifier = Modifier.padding(top = 6.dp)) { Text("Add captions") }
                    }
                    4 -> {
                        Text("Text to speech", fontWeight = FontWeight.Bold)
                        Text("Turns your words into a voice track at the playhead (" + timeStr(t) + "). It works offline with the voices on your phone.", color = Color.Gray, fontSize = 12.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TTS_LANGS.forEach { (k, n) -> PChip(n, ttsLang == k) { ttsLang = k } }
                        }
                        OutlinedTextField(ttsText, { ttsText = it.take(400) }, label = { Text("What should it say?") }, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth())
                        Button(enabled = ttsText.isNotBlank() && ttsReady && !ttsBusy, onClick = {
                            val tts = ttsRef[0] ?: return@Button
                            val r = tts.setLanguage(Locale(ttsLang))
                            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) { toast("This voice is not installed on your phone. Add it in the phone's text-to-speech settings."); return@Button }
                            val f = File(ctx.filesDir, "tts_" + System.nanoTime() + ".wav")
                            val said = ttsText.trim()
                            val at = t
                            ttsBusy = true
                            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(id: String?) {}
                                override fun onError(id: String?) { main.post { ttsBusy = false; toast("Could not make the voice") } }
                                override fun onDone(id: String?) {
                                    val dur = try { videoDuration(ctx, f.absolutePath) } catch (e: Exception) { 0L }
                                    main.post {
                                        ttsBusy = false
                                        if (dur <= 0L) { toast("Could not make the voice"); return@post }
                                        change { p -> p.copy(audios = p.audios + AudioClip(id = newId(), path = f.absolutePath, name = "Voice: " + said.take(16), srcMs = dur, inMs = 0, outMs = dur, startMs = at)) }
                                        toast("Voice added")
                                    }
                                }
                            })
                            tts.synthesizeToFile(said, Bundle(), f, "twirlly_tts")
                        }, modifier = Modifier.padding(top = 6.dp)) { Text(if (ttsBusy) "Making the voice..." else if (!ttsReady) "Getting the voice ready..." else "Add voice") }
                        Text("More audio tools", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PBtn("🎵 Extract audio from clip") {
                                val c = needVideo() ?: return@PBtn
                                val a = AudioClip(id = newId(), path = c.path, name = "Audio from clip", srcMs = c.srcMs, inMs = c.inMs, outMs = c.outMs, startMs = starts[idx])
                                change { p -> p.copy(audios = p.audios + a, clips = p.clips.map { if (it.id == c.id) it.copy(volume = 0f) else it }) }
                                toast("Audio is now its own track")
                            }
                            PBtn("🔉 Lower all music to 40%") { change { p -> p.copy(audios = p.audios.map { it.copy(volume = 0.4f) }) } }
                            PBtn("🌅 Fade in and out all audio") { change { p -> p.copy(audios = p.audios.map { it.copy(fadeInMs = 1000, fadeOutMs = 1500) }) } }
                        }
                    }
                    else -> {
                        Text("Cards", fontWeight = FontWeight.Bold)
                        OutlinedTextField(cardText, { cardText = it.take(80) }, label = { Text("Big text") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(cardSub, { cardSub = it.take(120) }, label = { Text("Small text (optional)") }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                            PBtn("Add at start") {
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) { makeCard(ctx, cardText.ifBlank { "My video" }, cardSub, 0xFFFF2D87.toInt(), 0xFF7B2FF7.toInt(), aspect) } ?: run { toast("Could not make the card"); return@launch }
                                    val c = Clip(id = newId(), path = r.first, isVideo = false, srcMs = 0, inMs = 0, outMs = 2500L, w = r.second.first, h = r.second.second)
                                    change { p -> p.copy(clips = listOf(c) + p.clips) }
                                }
                            }
                            PBtn("Add at end") {
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) { makeCard(ctx, cardText.ifBlank { "Follow @$username" }, cardSub.ifBlank { "Made with Twirlly" }, 0xFF00E5FF.toInt(), 0xFF7B2FF7.toInt(), aspect) } ?: run { toast("Could not make the card"); return@launch }
                                    val c = Clip(id = newId(), path = r.first, isVideo = false, srcMs = 0, inMs = 0, outMs = 2500L, w = r.second.first, h = r.second.second)
                                    change { p -> p.copy(clips = p.clips + c) }
                                }
                            }
                        }
                        Text("Whole video", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            PBtn("Vignette") { if (total > 0) change { p -> p.copy(fx = p.fx + Fx(newId(), 0, 0L, total)) } else toast("Add a clip first") }
                            PBtn("Cinema bars") { if (total > 0) change { p -> p.copy(fx = p.fx + Fx(newId(), 9, 0L, total)) } else toast("Add a clip first") }
                            PBtn("Fade out ending") { if (total > 1500) change { p -> p.copy(fx = p.fx + Fx(newId(), 11, total - 1500L, total)) } else toast("The video is too short") }
                            PBtn("Flash at playhead") { if (total > 0) { val s = layerStart(); change { p -> p.copy(fx = p.fx + Fx(newId(), 3, s, layerEnd(s, 400))) } } else toast("Add a clip first") }
                            PBtn("Remove all animations") { change { p -> p.copy(clips = p.clips.map { it.copy(keys = emptyList()) }, layers = p.layers.map { it.copy(keys = emptyList()) }) } }
                            PBtn("Remove all effects") { change { p -> p.copy(fx = emptyList(), clips = p.clips.map { it.copy(fx = 0) }) } }
                        }
                        Text(project.clips.size.toString() + " clips · " + project.layers.size + " texts and stickers · " + project.audios.size + " audio tracks · " + timeStr(total), color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }
        }
    }
}
