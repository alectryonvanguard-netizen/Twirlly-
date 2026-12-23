package com.example.twirlly

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.io.File

/**
 * Catches crashes, keeps the details on the phone, and sends them to Firebase later without showing them to the person.
 * Look at them on the website: Admin > Crashes.
 */
object CrashReporter {
    private const val REPORT = "crash_report.json"
    private const val MARKER = "crash_marker"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("twirlly_crash", Context.MODE_PRIVATE)

    private class Reporting(val ctx: Context, val prev: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            try {
                save(ctx, e.stackTraceToString(), "handler", System.currentTimeMillis())
                File(ctx.filesDir, MARKER).writeText("1")
            } catch (_: Throwable) {}
            if (prev != null) prev.uncaughtException(t, e) else android.os.Process.killProcess(android.os.Process.myPid())
        }
    }

    private fun save(ctx: Context, trace: String, source: String, whenMs: Long) {
        val first = trace.lines().firstOrNull { it.contains("com.example") } ?: ""
        val version = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }
        File(ctx.filesDir, REPORT).writeText(
            JSONObject().put("trace", trace.take(6000)).put("where", first.trim().take(200)).put("source", source).put("when", whenMs)
                .put("device", Build.MANUFACTURER + " " + Build.MODEL).put("os", Build.VERSION.RELEASE + " / " + Build.VERSION.SDK_INT).put("app", version).toString()
        )
    }

    /** Runs when the app process starts. Takes over what the old crash screen saved, so people never see that screen. */
    fun early(ctx: Context) {
        try {
            val legacy = File(ctx.filesDir, "crash.txt")
            val marker = File(ctx.filesDir, MARKER)
            var crashed = false
            if (marker.exists()) { crashed = true; marker.delete() }
            if (legacy.exists()) {
                crashed = true
                if (!File(ctx.filesDir, REPORT).exists()) save(ctx, legacy.readText(), "legacy", legacy.lastModified())
                legacy.delete()
            }
            if (crashed) prefs(ctx).edit().putBoolean("crashed", true).apply()
        } catch (_: Throwable) {}
    }

    /** Make sure our catcher is the first one to hear about a crash. */
    fun install(ctx: Context) {
        val cur = Thread.getDefaultUncaughtExceptionHandler()
        if (cur is Reporting) return
        Thread.setDefaultUncaughtExceptionHandler(Reporting(ctx.applicationContext, cur))
    }

    fun takeCrashedFlag(ctx: Context): Boolean {
        val v = prefs(ctx).getBoolean("crashed", false)
        if (v) prefs(ctx).edit().putBoolean("crashed", false).apply()
        return v
    }

    /** Sends a saved report to Firebase when someone is signed in. The report is deleted once it arrived. */
    fun sendPending(ctx: Context) {
        val uid = Cloud.uid() ?: return
        val f = File(ctx.filesDir, REPORT)
        if (!f.exists()) return
        try {
            val o = JSONObject(f.readText())
            FirebaseFirestore.getInstance().collection("crashes").add(
                hashMapOf<String, Any>(
                    "uid" to uid, "trace" to o.optString("trace"), "where" to o.optString("where"), "device" to o.optString("device"),
                    "os" to o.optString("os"), "app" to o.optString("app"), "source" to o.optString("source"), "when" to o.optLong("when"), "at" to FieldValue.serverTimestamp()
                )
            ).addOnSuccessListener { f.delete() }
        } catch (_: Throwable) { f.delete() }
    }
}

/** Starts before everything else so a crash while the app opens is also caught. */
class CrashInitProvider : ContentProvider() {
    override fun onCreate(): Boolean { context?.let { CrashReporter.early(it.applicationContext); CrashReporter.install(it) }; return true }
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?): Int = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?): Int = 0
}

/** Put CrashHost() once in your main screen: keeps the catcher active, sends reports, and shows a friendly screen after a crash. */
@Composable
fun CrashHost() {
    val ctx = LocalContext.current
    var show by remember { mutableStateOf(CrashReporter.takeCrashedFlag(ctx)) }
    LaunchedEffect(Unit) {
        CrashReporter.install(ctx)
        while (true) { CrashReporter.sendPending(ctx); delay(15_000) }
    }
    if (show) Dialog(onDismissRequest = { show = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0A1030), Color(0xFF1B0A3A)))).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            Box(Modifier.size(96.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF00E5FF), Color(0xFF7B2FF7)))), contentAlignment = Alignment.Center) { Text("🛠️", fontSize = 44.sp) }
            Text("Twirlly took a short break", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 24.dp))
            Text("Something went wrong last time. We got the details automatically and we are fixing it. You can keep going.", color = Color(0xFFB8C4FF), fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
            Box(
                Modifier.padding(top = 28.dp).fillMaxWidth().height(54.dp).clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(Color(0xFFFF2D87), Color(0xFF7B2FF7)))).clickable { show = false },
                contentAlignment = Alignment.Center
            ) { Text("Continue", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
        }
    }
}
