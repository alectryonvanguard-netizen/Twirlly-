package com.example.twirlly

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

class MiniApp(val id: String, val name: String, val desc: String, val emoji: String, val url: String, val category: String, val order: Int)

/** Small apps from the Twirlly team that open inside Twirlly. Add or remove them on the website (Admin > Mini apps). */
object MiniAppsRepo {
    private val _apps = MutableStateFlow<List<MiniApp>>(emptyList())
    val apps: StateFlow<List<MiniApp>> = _apps.asStateFlow()
    private var last = 0L
    private var loaded = false
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("twirlly_miniapps", Context.MODE_PRIVATE)

    private fun fromJson(a: JSONArray): List<MiniApp> = (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        MiniApp(o.getString("id"), o.optString("name"), o.optString("desc"), o.optString("emoji", "🧩"), o.getString("url"), o.optString("category", "Other"), o.optInt("order", 100))
    }.sortedWith(compareBy({ it.order }, { it.name.lowercase() }))

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        try { prefs(ctx).getString("list", null)?.let { _apps.value = fromJson(JSONArray(it)) } } catch (_: Exception) {}
    }

    fun refresh(ctx: Context) {
        val now = System.currentTimeMillis()
        if (now - last < 300_000L) return
        last = now
        val app = ctx.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val arr = JSONArray()
                for (d in FirebaseFirestore.getInstance().collection("miniapps").whereEqualTo("status", "active").get().await().documents) {
                    val url = d.getString("url") ?: continue
                    if (!url.startsWith("https://")) continue
                    arr.put(JSONObject().put("id", d.id).put("name", d.getString("name") ?: "").put("desc", d.getString("desc") ?: "").put("emoji", d.getString("emoji") ?: "🧩")
                        .put("url", url).put("category", d.getString("category") ?: "Other").put("order", (d.getLong("order") ?: 100L).toInt()))
                }
                prefs(app).edit().putString("list", arr.toString()).apply()
                _apps.value = fromJson(arr)
            } catch (_: Exception) {}
        }
    }
}

/** What a mini app can ask Twirlly to do. Only apps added by the team can use it. */
class MiniBridge(private val ctx: Context, private val user: String, private val onCloseRequest: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    @JavascriptInterface fun username(): String = user
    @JavascriptInterface fun toast(msg: String) { main.post { Toast.makeText(ctx, msg.take(120), Toast.LENGTH_SHORT).show() } }
    @JavascriptInterface fun share(text: String) {
        main.post { try { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text.take(500)), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} }
    }
    @JavascriptInterface fun close() { main.post { onCloseRequest() } }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MiniAppViewer(app: MiniApp, username: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var progress by remember { mutableIntStateOf(0) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val host = remember(app.url) { try { Uri.parse(app.url).host ?: "" } catch (e: Exception) { "" } }
    DisposableEffect(Unit) { onDispose { try { web?.destroy() } catch (_: Exception) {} } }
    Dialog(
        onDismissRequest = { val w = web; if (w != null && w.canGoBack()) w.goBack() else onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Close") }
                Text(app.emoji + "  " + app.name, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { web?.reload() }) { Icon(Icons.Default.Refresh, "Reload") }
            }
            if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            AndroidView(
                factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.setSupportMultipleWindows(false)
                        addJavascriptInterface(MiniBridge(c, username, onClose), "Twirlly")
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val u = request?.url ?: return true
                                val h = u.host ?: ""
                                val ok = u.scheme == "https" && (h == host || h.endsWith(".$host"))
                                if (!ok) try { ctx.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                                return !ok
                            }
                        }
                        webChromeClient = object : WebChromeClient() { override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress } }
                        loadUrl(app.url)
                        web = this
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        }
    }
}

@Composable
private fun Tile(emoji: String, label: String, onClick: () -> Unit) {
    Column(Modifier.width(84.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x22888888)), contentAlignment = Alignment.Center) { Text(emoji, fontSize = 26.sp) }
        Text(label, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

/** "Apps and more": the features of Twirlly in one place, and the mini apps. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MiniAppsScreen(vm: AppViewModel, onClose: () -> Unit, onOpen: (List<Long>, Int) -> Unit) {
    val ctx = LocalContext.current
    val apps by MiniAppsRepo.apps.collectAsState()
    val flags by Features.flags.collectAsState()
    val profile by vm.profile.collectAsState()
    var sub by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<MiniApp?>(null) }
    var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { MiniAppsRepo.load(ctx); MiniAppsRepo.refresh(ctx) }
    if (sub == "communities") { CommunitiesScreen(vm, onBack = { sub = null }, onOpen = onOpen); return }
    BackHandler(enabled = true) { onClose() }
    val shown = apps.filter { q.isBlank() || it.name.contains(q.trim(), ignoreCase = true) || it.desc.contains(q.trim(), ignoreCase = true) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Apps and more", fontWeight = FontWeight.Bold, fontSize = 22.sp)
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            item {
                Text("Your tools", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (Features.on("communities", flags)) Tile("👥", "Communities and groups") { sub = "communities" }
                    Tile("🌐", "Language, notifications and safety") { dialog = "settings" }
                    Tile("✔️", "Verified badge") { dialog = "verify" }
                }
                Text("Mini apps", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp))
                OutlinedTextField(q, { q = it.take(30) }, singleLine = true, placeholder = { Text("Search apps") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(50))
                if (shown.isEmpty()) Text("Mini apps from the Twirlly team will show here.", color = Color.Gray, modifier = Modifier.padding(16.dp))
            }
            shown.groupBy { it.category }.forEach { (cat, list) ->
                item(key = "c_$cat") {
                    Text(cat, color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, top = 12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { list.forEach { a -> Tile(a.emoji, a.name) { open = a } } }
                }
            }
        }
    }
    if (dialog == "settings") NotificationSettingsDialog { dialog = null }
    if (dialog == "verify") VerificationDialog(vm) { dialog = null }
    open?.let { a -> MiniAppViewer(a, profile.name) { open = null } }
}
