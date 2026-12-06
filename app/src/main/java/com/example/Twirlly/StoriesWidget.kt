package com.example.twirlly

import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.*
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.layout.*
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

val STORY_TYPE = intPreferencesKey("story_type")

/** The 5 types you can choose when you add the widget. */
val STORY_TYPES = listOf(
    "Story ring" to "Your latest story in a glowing ring",
    "Stories row" to "Your stories and creators you follow, side by side",
    "Story card" to "Your latest story as a big card with the time left",
    "Feed peek" to "The newest post from your feed with likes",
    "Photo grid" to "A collage of the latest stories and posts"
)

class StoryItem(val label: String, val sub: String, val bmp: Bitmap?)
class StoryData(val me: String, val avatar: Bitmap?, val stories: List<StoryItem>, val posts: List<StoryItem>, val hoursLeft: Int, val storyCaption: String)

private val BG = Color(0xFF14141C)
private val WHITE = ColorProvider(Color.White)
private val DIM = ColorProvider(Color(0xFFB4B4C8))
private val PINK = ColorProvider(Color(0xFFFF2D87))

/** Reads the stories and posts the app saved on the phone. The widget never changes anything. */
fun decode(ctx: Context, url: String, isImage: Boolean, side: Int): Bitmap? {
    if (url.isBlank()) return null
    val uri = if (url.startsWith("content:") || url.startsWith("file:")) Uri.parse(url) else Uri.fromFile(File(url))
    return try {
        var b: Bitmap? = null
        if (isImage) {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var s = 1
            while (o.outWidth / (s * 2) >= side && o.outHeight / (s * 2) >= side) s *= 2
            ctx.contentResolver.openInputStream(uri)?.use { b = BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
        }
        if (b == null) {
            val r = MediaMetadataRetriever()
            try { r.setDataSource(ctx, uri); b = r.getFrameAtTime(500_000) ?: r.getFrameAtTime(0) } finally { r.release() }
        }
        val src = b ?: return null
        val m = minOf(src.width, src.height)
        Bitmap.createScaledBitmap(Bitmap.createBitmap(src, (src.width - m) / 2, (src.height - m) / 2, m, m), side, side, true)
    } catch (e: Throwable) { null }
}

private fun loadData(ctx: Context): StoryData {
    val f = listOf("twirlly_state.json", "clipzy_state.json").map { File(ctx.filesDir, it) }.firstOrNull { it.exists() }
    if (f == null) return StoryData("you", null, emptyList(), emptyList(), 0, "")
    return try {
        val o = JSONObject(f.readText())
        val now = System.currentTimeMillis()
        val me = o.optJSONObject("profile")?.optString("name", "you") ?: "you"
        val avatar = o.optJSONObject("profile")?.optString("avatar", "")?.takeIf { it.isNotBlank() }?.let { decode(ctx, it, true, 160) }
        val fol = HashSet<String>()
        o.optJSONArray("following")?.let { a -> for (i in 0 until a.length()) fol.add(a.getString(i)) }
        val arr = o.getJSONArray("videos")
        class Raw(val v: JSONObject, val t: Long)
        val mine = ArrayList<Raw>(); val feed = ArrayList<Raw>()
        for (i in 0 until arr.length()) {
            val v = arr.getJSONObject(i); val t = v.optLong("t")
            if (v.optBoolean("story")) { if (v.optBoolean("local") && now - t < 86_400_000L) mine.add(Raw(v, t)) }
            else feed.add(Raw(v, t))
        }
        mine.sortByDescending { it.t }
        val ordered = feed.sortedWith(compareByDescending<Raw> { it.v.optString("user") in fol }.thenByDescending { it.t })
        fun item(r: Raw, label: String, sub: String) =
            StoryItem(label, sub, decode(ctx, r.v.optString("url"), r.v.optBoolean("img"), 240))
        val stories = mine.take(5).map { r -> item(r, "Your story", ((now - r.t) / 3_600_000L).let { if (it < 1) "just now" else it.toString() + "h ago" }) }
        val posts = ordered.take(6).map { r -> item(r, "@" + r.v.optString("user"), r.v.optString("cap").take(60) + "|" + r.v.optInt("likes")) }
        val left = if (mine.isEmpty()) 0 else (24 - (now - mine[0].t) / 3_600_000L).toInt().coerceIn(0, 24)
        StoryData(me, avatar, stories, posts, left, mine.firstOrNull()?.v?.optString("cap") ?: "")
    } catch (e: Throwable) { StoryData("you", null, emptyList(), emptyList(), 0, "") }
}

private fun ring(src: Bitmap?, px: Int): Bitmap {
    val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = LinearGradient(0f, 0f, px.toFloat(), px.toFloat(), intArrayOf(0xFFFF2D87.toInt(), 0xFFB026FF.toInt(), 0xFF3D5AFE.toInt()), null, Shader.TileMode.CLAMP)
    c.drawCircle(px / 2f, px / 2f, px / 2f, p)
    p.shader = null; p.color = 0xFF14141C.toInt()
    c.drawCircle(px / 2f, px / 2f, px / 2f - px * 0.05f, p)
    val d = (px * 0.82f).toInt()
    val inner = Path().apply { addCircle(px / 2f, px / 2f, d / 2f, Path.Direction.CW) }
    if (src != null) {
        c.save(); c.clipPath(inner)
        c.drawBitmap(Bitmap.createScaledBitmap(src, d, d, true), (px - d) / 2f, (px - d) / 2f, null)
        c.restore()
    } else {
        p.color = 0xFF2A2A40.toInt(); c.drawCircle(px / 2f, px / 2f, d / 2f, p)
        p.color = 0xFFFFFFFF.toInt(); p.textSize = px * 0.5f; p.textAlign = Paint.Align.CENTER
        c.drawText("+", px / 2f, px / 2f + px * 0.18f, p)
    }
    return out
}

private fun collage(items: List<Bitmap?>, cols: Int, rows: Int, tile: Int): Bitmap {
    val gap = (tile * 0.06f).toInt().coerceAtLeast(2)
    val out = Bitmap.createBitmap(cols * tile + (cols - 1) * gap, rows * tile + (rows - 1) * gap, Bitmap.Config.ARGB_8888)
    val c = Canvas(out); val p = Paint(Paint.ANTI_ALIAS_FLAG)
    for (i in 0 until cols * rows) {
        val x = (i % cols) * (tile + gap).toFloat(); val y = (i / cols) * (tile + gap).toFloat()
        val rect = RectF(x, y, x + tile, y + tile)
        val path = Path().apply { addRoundRect(rect, tile * 0.16f, tile * 0.16f, Path.Direction.CW) }
        c.save(); c.clipPath(path)
        val b = items.getOrNull(i)
        if (b != null) c.drawBitmap(Bitmap.createScaledBitmap(b, tile, tile, true), x, y, null)
        else { p.color = 0xFF26263A.toInt(); c.drawRect(rect, p) }
        c.restore()
    }
    return out
}

private fun dpPx(ctx: Context, v: Float) = (v * ctx.resources.displayMetrics.density).toInt()

/** Your stories on the home screen: 5 types, small, medium and large. */
class StoriesWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(110.dp, 110.dp), DpSize(250.dp, 110.dp), DpSize(250.dp, 250.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = withContext(Dispatchers.IO) { loadData(context) }
        val bg = resolveBackground(context, getAppWidgetState(context, PreferencesGlanceStateDefinition, id), 2)
        provideContent {
            val p = currentState<Preferences>()
            StoriesContent(p[STORY_TYPE] ?: 0, p[W_THEME] ?: 5, p[W_RADIUS] ?: 2, p[W_ALPHA] ?: 100, bg, p[W_DIM] ?: 35, p[W_DECO] ?: false, data)
        }
    }
}

class StoriesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StoriesWidget()
}

/** Optional: call this after a story or post is saved so the widget updates at once. */
fun refreshStoriesWidget(ctx: Context) {
    CoroutineScope(Dispatchers.IO).launch { try { StoriesWidget().updateAll(ctx.applicationContext) } catch (_: Throwable) {} }
}

@Composable
private fun StoriesContent(type: Int, theme: Int, radius: Int, alpha: Int, bg: Bitmap?, dim: Int, deco: Boolean, d: StoryData) {
    val ctx = LocalContext.current
    val size = LocalSize.current
    val wide = size.width >= 220.dp
    val tall = size.height >= 200.dp
    val first = d.stories.firstOrNull()
    val sub = if (first == null) "Tap to add your story" else d.stories.size.toString() + " story" + (if (d.stories.size > 1) "s" else "") + " · " + d.hoursLeft + "h left"
    Box(GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()), contentAlignment = Alignment.Center) {
        Image(
            provider = ImageProvider(artBackground(ctx, size.width.value, size.height.value, theme, radius, alpha, bg, dim, deco)), contentDescription = null,
            modifier = GlanceModifier.fillMaxSize(), contentScale = ContentScale.FillBounds
        )
        when (type) {
            0 -> { // story ring
                val r = ring(first?.bmp ?: d.avatar, dpPx(ctx, if (tall) 130f else 90f))
                if (wide && !tall) Row(GlanceModifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(ImageProvider(r), null, GlanceModifier.size(84.dp))
                    Spacer(GlanceModifier.width(12.dp))
                    Column { Text("@" + d.me, style = TextStyle(color = WHITE, fontSize = 16.sp, fontWeight = FontWeight.Bold)); Text(sub, style = TextStyle(color = DIM, fontSize = 12.sp)) }
                } else Column(GlanceModifier.fillMaxSize().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(ImageProvider(r), null, GlanceModifier.size(if (tall) 120.dp else 70.dp))
                    Text(if (tall) "@" + d.me else "Your story", style = TextStyle(color = WHITE, fontSize = if (tall) 18.sp else 12.sp, fontWeight = FontWeight.Bold))
                    if (tall) { Text(sub, style = TextStyle(color = DIM, fontSize = 13.sp)); if (d.storyCaption.isNotBlank()) Text(d.storyCaption.take(50), style = TextStyle(color = WHITE, fontSize = 13.sp)) }
                }
            }
            1 -> { // stories row
                val all = d.stories.map { StoryItem(if (it === first) "You" else "Story", "", it.bmp) } + d.posts.map { StoryItem(it.label.removePrefix("@"), "", it.bmp) }
                val list = (if (all.isEmpty()) listOf(StoryItem("Add", "", d.avatar)) else all).take(if (tall) 5 else if (wide) 4 else 2)
                Column(GlanceModifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (tall) { Text("Stories", style = TextStyle(color = WHITE, fontSize = 18.sp, fontWeight = FontWeight.Bold)); Spacer(GlanceModifier.height(10.dp)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        list.forEach { s ->
                            Column(GlanceModifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(ImageProvider(ring(s.bmp, dpPx(ctx, 56f))), null, GlanceModifier.size(if (wide) 52.dp else 46.dp))
                                Text(s.label.take(8), style = TextStyle(color = DIM, fontSize = 10.sp), maxLines = 1)
                            }
                        }
                    }
                }
            }
            2 -> { // story card
                val pic = first?.bmp ?: d.posts.firstOrNull()?.bmp
                if (pic != null) Image(ImageProvider(pic), null, GlanceModifier.fillMaxSize().cornerRadius(24.dp), contentScale = ContentScale.Crop)
                Column(GlanceModifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.Bottom) {
                    Text(if (first == null) "Add your story" else "Your story", style = TextStyle(color = WHITE, fontSize = if (tall) 22.sp else 16.sp, fontWeight = FontWeight.Bold))
                    Text(sub, style = TextStyle(color = WHITE, fontSize = 12.sp))
                }
            }
            3 -> { // feed peek
                val p = d.posts.firstOrNull()
                val parts = (p?.sub ?: "").split("|")
                val cap = parts.getOrNull(0) ?: ""; val likes = parts.getOrNull(1) ?: "0"
                if (p == null) Text("Open Twirlly to see your feed", style = TextStyle(color = WHITE, fontSize = 14.sp))
                else if (tall) Column(GlanceModifier.fillMaxSize().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    p.bmp?.let { Image(ImageProvider(it), null, GlanceModifier.fillMaxWidth().height(150.dp).cornerRadius(18.dp), contentScale = ContentScale.Crop) }
                    Spacer(GlanceModifier.height(8.dp))
                    Text(p.label, style = TextStyle(color = WHITE, fontSize = 16.sp, fontWeight = FontWeight.Bold))
                    Text(cap, style = TextStyle(color = DIM, fontSize = 13.sp), maxLines = 2)
                    Text("♥ $likes", style = TextStyle(color = PINK, fontSize = 13.sp))
                } else Row(GlanceModifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    p.bmp?.let { Image(ImageProvider(it), null, GlanceModifier.size(if (wide) 90.dp else 64.dp).cornerRadius(16.dp), contentScale = ContentScale.Crop); Spacer(GlanceModifier.width(10.dp)) }
                    Column {
                        Text(p.label, style = TextStyle(color = WHITE, fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                        if (wide) Text(cap, style = TextStyle(color = DIM, fontSize = 12.sp), maxLines = 2)
                        Text("♥ $likes", style = TextStyle(color = PINK, fontSize = 12.sp))
                    }
                }
            }
            else -> { // photo grid
                val pics = (d.stories + d.posts).map { it.bmp }
                val (cols, rows) = if (tall) 3 to 3 else if (wide) 4 to 2 else 2 to 2
                Image(ImageProvider(collage(pics, cols, rows, dpPx(ctx, if (tall) 70f else 54f))), null, GlanceModifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
            }
        }
    }
}


/** Your newest story from the last 24 hours as a picture (a video story gives its first frame), or null. */
fun latestStoryPicture(ctx: Context, side: Int): Bitmap? {
    val f = listOf("twirlly_state.json", "clipzy_state.json").map { File(ctx.filesDir, it) }.firstOrNull { it.exists() } ?: return null
    return try {
        val arr = JSONObject(f.readText()).getJSONArray("videos")
        val now = System.currentTimeMillis()
        var best: JSONObject? = null; var bt = 0L
        for (i in 0 until arr.length()) {
            val v = arr.getJSONObject(i)
            if (v.optBoolean("story") && v.optBoolean("local")) { val t = v.optLong("t"); if (now - t < 86_400_000L && t >= bt) { best = v; bt = t } }
        }
        best?.let { decode(ctx, it.optString("url"), it.optBoolean("img"), side) }
    } catch (e: Throwable) { null }
}
