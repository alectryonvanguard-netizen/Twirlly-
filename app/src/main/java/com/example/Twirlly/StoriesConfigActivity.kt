package com.example.twirlly

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.launch

/** Opens when you add the Stories widget: pick one of the 5 types. */
class StoriesConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val scope = rememberCoroutineScope()
                var chosen by remember { mutableIntStateOf(0) }
                Column(Modifier.fillMaxSize().background(Color(0xFF0A0A0F)).statusBarsPadding().navigationBarsPadding().padding(16.dp)) {
                    Text("Stories widget", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("Choose a type. Resize it on your home screen: small, medium or large.", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        STORY_TYPES.forEachIndexed { i, (name, desc) ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(18.dp))
                                    .background(if (chosen == i) Color(0xFF3A1A55) else Color(0xFF1B1B27)).clickable { chosen = i }.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    Text(desc, color = Color(0xFFB4B4C8), fontSize = 13.sp)
                                }
                                RadioButton(selected = chosen == i, onClick = { chosen = i })
                            }
                        }
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                val gid = GlanceAppWidgetManager(this@StoriesConfigActivity).getGlanceIdBy(id)
                                updateAppWidgetState(this@StoriesConfigActivity, gid) { it[STORY_TYPE] = chosen }
                                StoriesWidget().updateAll(this@StoriesConfigActivity)
                                setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                                finish()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Add widget") }
                }
            }
        }
    }
}
