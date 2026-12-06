package com.example.twirlly

import android.content.Context
import android.graphics.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Switch
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Look shared by both widgets. Every widget on your home screen keeps its own choices. */
val W_THEME = intPreferencesKey("w_theme")
val W_ALPHA = intPreferencesKey("w_alpha")     // 40..100 (how see-through)
val W_RADIUS = intPreferencesKey("w_radius")   // 0 square .. 3 pill
val W_BG = intPreferencesKey("w_bg")           // 0 theme, 1 photo from gallery, 2 my latest story
val W_PHOTO = stringPreferencesKey("w_photo")  // saved copy of the chosen photo
val W_DIM = intPreferencesKey("w_dim")         // 0..80 darkening over a photo so text stays readable
val W_DECO = booleanPreferencesKey("w_deco")   // theme decoration on top of a photo

class WTheme(val name: String, val c1: Int, val c2: Int, val deco: Int)

val W_THEMES = listOf(
    WTheme("Candy Cane", 0xFFD7263D.toInt(), 0xFF7A1020.toInt(), 4),
    WTheme("Aurora", 0xFF0B1B3F.toInt(), 0xFF12806F.toInt(), 2),
    WTheme("Snow Globe", 0xFF1D3B6E.toInt(), 0xFF5B8DEF.toInt(), 1),
    WTheme("Pine Forest", 0xFF0F3D2E.toInt(), 0xFF2A8A57.toInt(), 1),
    WTheme("Golden Hour", 0xFF6B3D00.toInt(), 0xFFE0A030.toInt(), 5),
    WTheme("Twirlly", 0xFFFF2D87.toInt(), 0xFF7B2FF7.toInt(), 5),
    WTheme("Midnight", 0xFF0A0A14.toInt(), 0xFF2B1B4A.toInt(), 2),
    WTheme("Hot Cocoa", 0xFF4B2E1E.toInt(), 0xFFA9744F.toInt(), 1),
    WTheme("Mint Frost", 0xFF0E5C63.toInt(), 0xFF7FE0D0.toInt(), 1),
    WTheme("Sunset", 0xFFFF6B35.toInt(), 0xFFB5179E.toInt(), 3)
)

fun radiusDp(i: Int): Float = floatArrayOf(4f, 16f, 28f, 48f)[i.coerceIn(0, 3)]

/** Draws the widget background with the code: gradient plus snow, stars, lights, stripes or sparkles. */
fun artBackground(ctx: Context, wDp: Float, hDp: Float, themeIdx: Int, radiusIdx: Int, alphaPct: Int, photo: Bitmap? = null, dim: Int = 0, deco: Boolean = true): Bitmap {
    val d = ctx.resources.displayMetrics.density
    val w = (wDp * d).toInt().coerceIn(80, 720)
    val h = (hDp * d).toInt().coerceIn(80, 720)
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    val t = W_THEMES[themeIdx.coerceIn(0, W_THEMES.lastIndex)]
    val r = radiusDp(radiusIdx) * d
    c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, Path.Direction.CW) })
    val a = alphaPct.coerceIn(40, 100) / 100f
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    if (photo != null) {
        val s = maxOf(w / photo.width.toFloat(), h / photo.height.toFloat())
        val dw = photo.width * s; val dh = photo.height * s
        p.alpha = (a * 255).toInt()
        c.drawBitmap(photo, null, RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f), p)
        p.color = android.graphics.Color.BLACK; p.alpha = (dim.coerceIn(0, 80) / 100f * 255 * a).toInt()
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    } else {
        p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), t.c1, t.c2, Shader.TileMode.CLAMP)
        p.alpha = (a * 255).toInt()
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
    }
    val rnd = java.util.Random(themeIdx * 31L + 7)
    fun dot(x: Float, y: Float, rad: Float, col: Int, al: Int) { p.style = Paint.Style.FILL; p.color = col; p.alpha = (al * a).toInt(); c.drawCircle(x, y, rad, p) }
    fun plus(x: Float, y: Float, s: Float, al: Int) { p.style = Paint.Style.STROKE; p.strokeWidth = d * 1.4f; p.color = android.graphics.Color.WHITE; p.alpha = (al * a).toInt(); c.drawLine(x - s, y, x + s, y, p); c.drawLine(x, y - s, x, y + s, p) }
    when (if (photo != null && !deco) 0 else t.deco) {
        1 -> { // snow
            repeat(50) { dot(rnd.nextFloat() * w, rnd.nextFloat() * h, (0.6f + rnd.nextFloat() * 1.8f) * d, android.graphics.Color.WHITE, 120 + rnd.nextInt(110)) }
            repeat(6) { dot(rnd.nextFloat() * w, rnd.nextFloat() * h, (6f + rnd.nextFloat() * 10f) * d, android.graphics.Color.WHITE, 28) }
        }
        2 -> { // stars
            repeat(34) { dot(rnd.nextFloat() * w, rnd.nextFloat() * h, (0.5f + rnd.nextFloat() * 1.2f) * d, android.graphics.Color.WHITE, 110 + rnd.nextInt(140)) }
            repeat(5) { plus(rnd.nextFloat() * w, rnd.nextFloat() * h, (3f + rnd.nextFloat() * 3f) * d, 230) }
        }
        3 -> { // string of lights
            p.style = Paint.Style.STROKE; p.strokeWidth = d * 1.5f; p.color = 0xFF222222.toInt(); p.alpha = (200 * a).toInt()
            val wire = Path(); wire.moveTo(0f, 8f * d)
            var x = 0f
            while (x < w) { wire.quadTo(x + 18f * d, 24f * d, x + 36f * d, 8f * d); x += 36f * d }
            c.drawPath(wire, p)
            val cols = intArrayOf(0xFFFF5252.toInt(), 0xFFFFD54F.toInt(), 0xFF69F0AE.toInt(), 0xFF40C4FF.toInt())
            x = 18f * d; var k = 0
            while (x < w) { dot(x, 17f * d, 9f * d, cols[k % 4], 70); dot(x, 17f * d, 4f * d, cols[k % 4], 255); x += 36f * d; k++ }
        }
        4 -> { // candy stripes
            p.style = Paint.Style.STROKE; p.strokeWidth = 14f * d; p.color = android.graphics.Color.WHITE; p.alpha = (26 * a).toInt()
            var s = -h.toFloat()
            while (s < w) { c.drawLine(s, h.toFloat(), s + h, 0f, p); s += 40f * d }
        }
        5 -> { // sparkles and soft glow
            repeat(7) { dot(rnd.nextFloat() * w, rnd.nextFloat() * h, (10f + rnd.nextFloat() * 22f) * d, android.graphics.Color.WHITE, 24) }
            repeat(9) { plus(rnd.nextFloat() * w, rnd.nextFloat() * h, (2.5f + rnd.nextFloat() * 4f) * d, 200) }
        }
    }
    return out
}

@Composable
fun StylePicker(theme: Int, onTheme: (Int) -> Unit, alpha: Int, onAlpha: (Int) -> Unit, radius: Int, onRadius: (Int) -> Unit) {
    Column {
        Text("Theme", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            W_THEMES.forEachIndexed { i, t ->
                Box(
                    Modifier.size(74.dp, 58.dp).clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(Color(t.c1), Color(t.c2))))
                        .then(if (theme == i) Modifier.border(3.dp, Color.White, RoundedCornerShape(14.dp)) else Modifier)
                        .clickable { onTheme(i) },
                    contentAlignment = Alignment.BottomStart
                ) { Text(t.name, color = Color.White, fontSize = 10.sp, modifier = Modifier.padding(6.dp)) }
            }
        }
        Text("Transparency", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
        Slider(value = alpha.toFloat(), onValueChange = { onAlpha(it.toInt()) }, valueRange = 40f..100f)
        Text("Corners", color = Color.White, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Square", "Soft", "Round", "Pill").forEachIndexed { i, n -> FilterChip(selected = radius == i, onClick = { onRadius(i) }, label = { Text(n) }) }
        }
    }
}

/** Copies the chosen gallery photo into the app (shrunk to 1080 px) so the widget can always read it. */
fun savePhoto(ctx: Context, uri: Uri, widgetId: Int): String? {
    try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (o.outWidth / (s * 2) >= 1080 && o.outHeight / (s * 2) >= 1080) s *= 2
        val b = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) } ?: return null
        val dir = File(ctx.filesDir, "widgets").apply { mkdirs() }
        val f = File(dir, "bg_" + widgetId + "_" + System.currentTimeMillis() + ".jpg")
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        return f.absolutePath
    } catch (e: Throwable) { return null }
}

fun decodeFileCover(path: String, side: Int): Bitmap? {
    if (path.isBlank()) return null
    return try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        var s = 1
        while (o.outWidth / (s * 2) >= side && o.outHeight / (s * 2) >= side) s *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })
    } catch (e: Throwable) { null }
}

/** The picture under the widget: your photo, or your newest story, or nothing (then the theme shows). */
suspend fun resolveBackground(ctx: Context, p: Preferences, defaultSource: Int = 0): Bitmap? = withContext(Dispatchers.IO) {
    when (p[W_BG] ?: defaultSource) {
        1 -> decodeFileCover(p[W_PHOTO] ?: "", 900)
        2 -> latestStoryPicture(ctx, 700)
        else -> null
    }
}

/** Everything about the background in one place: theme, your photo, or your story. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackgroundPicker(
    ctx: Context, widgetId: Int,
    source: Int, onSource: (Int) -> Unit, photoPath: String, onPhoto: (String) -> Unit,
    dim: Int, onDim: (Int) -> Unit, deco: Boolean, onDeco: (Boolean) -> Unit,
    theme: Int, onTheme: (Int) -> Unit, alpha: Int, onAlpha: (Int) -> Unit, radius: Int, onRadius: (Int) -> Unit
) {
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch {
            val path = withContext(Dispatchers.IO) { savePhoto(ctx, u, widgetId) }
            if (path != null) { onPhoto(path); onSource(1) }
        }
    }
    Column {
        Text("Background", color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Theme", "My photo", "My story").forEachIndexed { i, n -> FilterChip(selected = source == i, onClick = { onSource(i) }, label = { Text(n) }) }
        }
        if (source == 1) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                androidx.compose.material3.Button(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Text(if (photoPath.isBlank()) "Choose a photo from your gallery" else "Change photo")
                }
            }
        }
        if (source == 2) Text("Your newest story (last 24 hours) shows under the widget. If you have none, the theme shows.", color = Color(0xFFB4B4C8), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        if (source != 0) {
            Text("Darken the picture", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
            Slider(value = dim.toFloat(), onValueChange = { onDim(it.toInt()) }, valueRange = 0f..80f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Add theme decoration on top", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Switch(checked = deco, onCheckedChange = onDeco)
            }
        }
        StylePicker(theme, onTheme, alpha, onAlpha, radius, onRadius)
    }
}
