package com.example.twirlly

import android.app.Activity
import android.app.DatePickerDialog
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** Make the countdown yours. Opens when you add the widget, and again when you reconfigure it. */
class XmasConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val ctx = this@XmasConfigActivity
                val scope = rememberCoroutineScope()
                var theme by remember { mutableIntStateOf(0) }
                var alpha by remember { mutableIntStateOf(100) }
                var radius by remember { mutableIntStateOf(2) }
                var accent by remember { mutableIntStateOf(0) }
                var emoji by remember { mutableStateOf("🎄") }
                var title by remember { mutableStateOf("") }
                var date by remember { mutableLongStateOf(0L) }
                var bar by remember { mutableStateOf(true) }
                var text by remember { mutableIntStateOf(1) }
                var bgSource by remember { mutableIntStateOf(0) }
                var photoPath by remember { mutableStateOf("") }
                var dim by remember { mutableIntStateOf(35) }
                var deco by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    try {
                        val gid = GlanceAppWidgetManager(ctx).getGlanceIdBy(id)
                        val p = getAppWidgetState(ctx, PreferencesGlanceStateDefinition, gid)
                        theme = p[W_THEME] ?: listOf(0, 3, 2, 4, 5)[(p[XMAS_TYPE] ?: 0).coerceIn(0, 4)]
                        alpha = p[W_ALPHA] ?: 100; radius = p[W_RADIUS] ?: 2; accent = p[X_ACCENT] ?: 0
                        emoji = p[X_EMOJI] ?: "🎄"; title = p[X_TITLE] ?: ""; date = p[X_DATE] ?: 0L; bar = p[X_BAR] ?: true; text = p[X_TEXT] ?: 1
                        bgSource = p[W_BG] ?: 0; photoPath = p[W_PHOTO] ?: ""; dim = p[W_DIM] ?: 35; deco = p[W_DECO] ?: false
                    } catch (_: Throwable) {}
                }
                val days = if (date > 0L) daysUntil(date) else daysToXmas()
                val photoBmp = remember(bgSource, photoPath) {
                    when (bgSource) { 1 -> decodeFileCover(photoPath, 500); 2 -> latestStoryPicture(ctx, 500); else -> null }
                }
                val bmp = remember(theme, alpha, radius, photoBmp, dim, deco) { artBackground(ctx, 200f, 120f, theme, radius, alpha, photoBmp, dim, deco) }
                Column(Modifier.fillMaxSize().background(Color(0xFF0A0A0F)).statusBarsPadding().navigationBarsPadding().padding(16.dp)) {
                    Text("Make it yours", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        Box(Modifier.padding(vertical = 12.dp).align(Alignment.CenterHorizontally), contentAlignment = Alignment.Center) {
                            Image(bmp.asImageBitmap(), null, Modifier.size(200.dp, 120.dp))
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(emoji, fontSize = (30 * listOf(.85f, 1f, 1.2f)[text]).sp)
                                Text(if (days == 0) "Today!" else kotlin.math.abs(days).toString(), color = Color(X_ACCENTS[accent]), fontSize = (34 * listOf(.85f, 1f, 1.2f)[text]).sp, fontWeight = FontWeight.Bold)
                                Text(title.ifBlank { if (date > 0L) "days to go" else "days until Christmas" }, color = Color.White, fontSize = 12.sp)
                            }
                        }
                        BackgroundPicker(ctx, id, bgSource, { bgSource = it }, photoPath, { photoPath = it }, dim, { dim = it }, deco, { deco = it }, theme, { theme = it }, alpha, { alpha = it }, radius, { radius = it })
                        Text("Countdown to", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(selected = date == 0L, onClick = { date = 0L }, label = { Text("Christmas") })
                            FilterChip(selected = date > 0L, onClick = {
                                val c = Calendar.getInstance().apply { if (date > 0L) timeInMillis = date }
                                DatePickerDialog(ctx, { _, y, m, d -> date = Calendar.getInstance().apply { set(y, m, d, 12, 0, 0) }.timeInMillis }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                            }, label = { Text(if (date > 0L) DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(date)) else "Pick a date") })
                        }
                        OutlinedTextField(title, { title = it.take(28) }, label = { Text("Your words (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                        Text("Emoji", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            X_EMOJIS.forEach { e ->
                                Box(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(if (emoji == e) Color(0xFF3A1A55) else Color(0xFF1B1B27)).clickable { emoji = e }, contentAlignment = Alignment.Center) { Text(e, fontSize = 24.sp) }
                            }
                        }
                        Text("Number colour", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            X_ACCENTS.forEachIndexed { i, c ->
                                Box(Modifier.size(34.dp).clip(CircleShape).background(Color(c)).then(if (accent == i) Modifier.border(3.dp, Color.White, CircleShape) else Modifier).clickable { accent = i })
                            }
                        }
                        Text("Text size", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Small", "Normal", "Large").forEachIndexed { i, n -> FilterChip(selected = text == i, onClick = { text = i }, label = { Text(n) }) }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Text("Progress bar (large size)", color = Color.White, modifier = Modifier.weight(1f))
                            Switch(checked = bar, onCheckedChange = { bar = it })
                        }
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                val gid = GlanceAppWidgetManager(ctx).getGlanceIdBy(id)
                                updateAppWidgetState(ctx, gid) {
                                    it[W_THEME] = theme; it[W_ALPHA] = alpha; it[W_RADIUS] = radius; it[X_ACCENT] = accent
                                    it[X_EMOJI] = emoji; it[X_TITLE] = title; it[X_DATE] = date; it[X_BAR] = bar; it[X_TEXT] = text
                                    it[W_BG] = bgSource; it[W_PHOTO] = photoPath; it[W_DIM] = dim; it[W_DECO] = deco
                                }
                                XmasWidget().updateAll(ctx)
                                setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                                finish()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    ) { Text("Save widget") }
                }
            }
        }
    }
}
