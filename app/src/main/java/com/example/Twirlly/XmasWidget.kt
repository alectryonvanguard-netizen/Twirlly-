package com.example.twirlly

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.*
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
import java.util.Calendar

val XMAS_TYPE = intPreferencesKey("xmas_type")        // kept so widgets added before still work
val X_ACCENT = intPreferencesKey("x_accent")
val X_EMOJI = stringPreferencesKey("x_emoji")
val X_TITLE = stringPreferencesKey("x_title")
val X_DATE = longPreferencesKey("x_date")              // 0 = Christmas, or any date you pick
val X_BAR = booleanPreferencesKey("x_bar")
val X_TEXT = intPreferencesKey("x_text")               // 0 small, 1 normal, 2 large

val X_ACCENTS = listOf(0xFFFFD54F, 0xFFFFFFFF, 0xFFFF2D87, 0xFF80D8FF, 0xFFB9F6CA, 0xFFFF9E80, 0xFFE040FB, 0xFFFF5252)
val X_EMOJIS = listOf("🎄", "🎅", "⭐", "❄️", "🎁", "🦌", "☃️", "🔔", "🎉", "🎂", "❤️", "✨")

private fun midnight(ms: Long): Long = Calendar.getInstance().apply { timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

/** Days from today until the date (negative when it has passed). */
fun daysUntil(target: Long): Int = Math.round((midnight(target) - midnight(System.currentTimeMillis())) / 86400000.0).toInt()

/** Days left until 25 December (0 on the day itself, then it counts to next year). */
fun daysToXmas(): Int {
    val y = Calendar.getInstance().get(Calendar.YEAR)
    val x = Calendar.getInstance().apply { set(y, Calendar.DECEMBER, 25, 12, 0, 0) }.timeInMillis
    val d = daysUntil(x)
    return if (d >= 0) d else daysUntil(Calendar.getInstance().apply { set(y + 1, Calendar.DECEMBER, 25, 12, 0, 0) }.timeInMillis)
}

/** Countdown widget: Christmas or any date, with your own theme, colours, emoji, words and size. */
class XmasWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(110.dp, 110.dp), DpSize(250.dp, 110.dp), DpSize(250.dp, 250.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val bg = resolveBackground(context, getAppWidgetState(context, PreferencesGlanceStateDefinition, id))
        provideContent { XmasContent(currentState<Preferences>(), bg) }
    }
}

class XmasWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = XmasWidget()
}

@Composable
private fun XmasContent(p: Preferences, bg: android.graphics.Bitmap?) {
    val ctx = LocalContext.current
    val size = LocalSize.current
    val wide = size.width >= 220.dp
    val tall = size.height >= 200.dp
    val theme = p[W_THEME] ?: listOf(0, 3, 2, 4, 5)[(p[XMAS_TYPE] ?: 0).coerceIn(0, 4)]
    val accent = ColorProvider(Color(X_ACCENTS[(p[X_ACCENT] ?: 0).coerceIn(0, X_ACCENTS.lastIndex)]))
    val fg = ColorProvider(Color.White)
    val emoji = p[X_EMOJI] ?: "🎄"
    val custom = (p[X_DATE] ?: 0L) > 0L
    val days = if (custom) daysUntil(p[X_DATE] ?: 0L) else daysToXmas()
    val sc = floatArrayOf(0.85f, 1f, 1.2f)[(p[X_TEXT] ?: 1).coerceIn(0, 2)]
    val title = p[X_TITLE]?.takeIf { it.isNotBlank() } ?: if (custom) "days to go" else "days until Christmas"
    val big = when { days == 0 -> if (custom) "Today!" else "Merry Christmas!"; days < 0 -> (-days).toString(); else -> days.toString() }
    val label = when { days == 0 -> "Have a lovely day"; days < 0 -> "days ago"; else -> title }
    val progress = (1f - days / (if (custom) 30f else 24f)).coerceIn(0f, 1f)
    val bigSize = if (days == 0) 26f else 40f
    val openApp = actionStartActivity(Intent(ctx, MainActivity::class.java))

    Box(GlanceModifier.fillMaxSize().clickable(openApp), contentAlignment = Alignment.Center) {
        Image(
            provider = ImageProvider(artBackground(ctx, size.width.value, size.height.value, theme, p[W_RADIUS] ?: 2, p[W_ALPHA] ?: 100, bg, p[W_DIM] ?: 35, p[W_DECO] ?: false)),
            contentDescription = null, modifier = GlanceModifier.fillMaxSize(), contentScale = ContentScale.FillBounds
        )
        if (tall) {
            Column(GlanceModifier.fillMaxSize().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(emoji, style = TextStyle(fontSize = (56 * sc).sp))
                Text(big, style = TextStyle(fontSize = (bigSize * 1.6f * sc).sp, fontWeight = FontWeight.Bold, color = accent))
                Text(label, style = TextStyle(fontSize = (16 * sc).sp, color = fg))
                if (p[X_BAR] ?: true) {
                    Spacer(GlanceModifier.height(12.dp))
                    LinearProgressIndicator(progress = progress, modifier = GlanceModifier.fillMaxWidth().height(8.dp), color = accent, backgroundColor = ColorProvider(Color.White.copy(alpha = 0.25f)))
                }
            }
        } else if (wide) {
            Row(GlanceModifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(emoji, style = TextStyle(fontSize = (46 * sc).sp))
                Spacer(GlanceModifier.width(12.dp))
                Column {
                    Text(big, style = TextStyle(fontSize = (bigSize * sc).sp, fontWeight = FontWeight.Bold, color = accent))
                    Text(label, style = TextStyle(fontSize = (13 * sc).sp, color = fg))
                }
            }
        } else {
            Column(GlanceModifier.fillMaxSize().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(emoji, style = TextStyle(fontSize = (28 * sc).sp))
                Text(if (days == 0) "Today!" else big, style = TextStyle(fontSize = (30 * sc).sp, fontWeight = FontWeight.Bold, color = accent))
                Text(if (days < 0) "ago" else if (days == 0) "" else "days", style = TextStyle(fontSize = (12 * sc).sp, color = fg))
            }
        }
    }
}
