package com.example.twirlly

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import java.util.Calendar

val XMAS_TYPE = intPreferencesKey("xmas_type")

class XmasLook(val name: String, val bg: Color, val fg: Color, val accent: Color, val emoji: String, val line: String)

/** The 5 types you can choose when you add the widget. */
val XMAS_LOOKS = listOf(
    XmasLook("Classic Red", Color(0xFFB3122B), Color.White, Color(0xFFFFFD5D), "🎅", "days until Christmas"),
    XmasLook("Forest Green", Color(0xFFF14532D), Color.White, Color(0xFFFFF5252), "🎅", "sleeps until Santa comes"),
    XmasLook("Snowy Night", Color(0xFF0D1B3E), Color.White, Color(0xFF80D8FF), "❄️", "days until the snow party"),
    XmasLook("Golden Glow", Color(0xFFF7A4A00), Color(0xFFFFF3C4), Color(0xFFFFFD5D), "🕯️", "days until Christmas"),
    XmasLook("Twirlly Xmas", Color(0xFF7B2FF7), Color.White, Color(0xFFFFF2D87), "🎄", "days to make your Christmas video")
)

/** Days left until 25 December (0 on the day itself, then it counts to next year). */
fun daysToXmas(): Int {
    val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    val xmas = Calendar.getInstance().apply { set(today.get(Calendar.YEAR), Calendar.DECEMBER, 25, 0, 0, 0); set(Calendar.MILLISECOND, 0) }
    var d = Math.round((xmas.timeInMillis - today.timeInMillis) / 86400000.0).toInt()
    if (d < 0) { xmas.add(Calendar.YEAR, 1); d = Math.round((xmas.timeInMillis - today.timeInMillis) / 86400000.0).toInt() }
    return d
}

/** Responsive widget: small, medium and large layouts. Resize it on the home screen. */
class XmasWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(110.dp, 110.dp), DpSize(250.dp, 110.dp), DpSize(250.dp, 250.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val type = currentState<Preferences>()[XMAS_TYPE] ?: 0
            val d = daysToXmas()
            XmasContent(type, d, (1f - d / 24f).coerceIn(0f, 1f))
        }
    }
}

class XmasWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = XmasWidget()
}

@Composable
private fun XmasContent(type: Int, days: Int, progress: Float) {
    val look = XMAS_LOOKS[type.coerceIn(0, XMAS_LOOKS.lastIndex)]
    val size = LocalSize.current
    val wide = size.width >= 220.dp
    val tall = size.height >= 200.dp
    val big = if (days == 0) "Merry Christmas!" else days.toString()
    val fg = ColorProvider(look.fg)
    val ac = ColorProvider(look.accent)
    val intent = Intent(LocalContext.current, MainActivity::class.java)
    Box(GlanceModifier.fillMaxSize().clickable(actionStartActivity(intent)), contentAlignment = Alignment.Center) {
        Image(
            provider = ImageProvider(R.drawable.xmas_bg), contentDescription = null, modifier = GlanceModifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds, colorFilter = ColorFilter.tint(ColorProvider(look.bg))
        )
        if (tall) {
            Column(GlanceModifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(look.emoji, style = TextStyle(fontSize = 56.sp))
                Text(big, style = TextStyle(fontSize = if (days == 0) 30.sp else 64.sp, fontWeight = FontWeight.Bold, color = ac))
                Text(if (days == 0) "Have a lovely day" else look.line, style = TextStyle(fontSize = 16.sp, color = fg))
                Spacer(GlanceModifier.height(12.dp))
                LinearProgressIndicator(
                    progress = progress, modifier = GlanceModifier.fillMaxWidth().height(8.dp),
                    color = ac, backgroundColor = ColorProvider(look.fg.copy(alpha = 0.25f))
                )
                Spacer(GlanceModifier.height(6.dp))
                Text("Open Twirlly →  Dec 25", style = TextStyle(fontSize = 12.sp, color = fg))
            }
        } else if (wide) {
            Row(GlanceModifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(look.emoji, style = TextStyle(fontSize = 46.sp))
                Spacer(GlanceModifier.width(12.dp))
                Column {
                    Text(big, style = TextStyle(fontSize = if (days == 0) 22.sp else 40.sp, fontWeight = FontWeight.Bold, color = ac))
                    Text(if (days == 0) "Have a lovely day" else look.line, style = TextStyle(fontSize = 13.sp, color = fg))
                }
            }
        } else {
            Column(GlanceModifier.fillMaxSize().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(look.emoji, style = TextStyle(fontSize = 28.sp))
                Text(if (days == 0) "Xmas!" else days.toString(), style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = ac))
                Text(if (days == 0) "Merry" else "days", style = TextStyle(fontSize = 12.sp, color = fg))
            }
        }
    }
}
