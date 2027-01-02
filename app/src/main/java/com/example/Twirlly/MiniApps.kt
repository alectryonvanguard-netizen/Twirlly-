package com.cipher.twirlly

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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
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
        if (now - last < 30_000L) return
        last = now
        val app = ctx.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val arr = JSONArray()
                for (d in FirebaseFirestore.getInstance().collection("miniapps").get().await().documents) {
                    if ((d.getString("status") ?: "active") == "off") continue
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

private val NEON_C = Color(0xFF00E5FF)
private val NEON_M = Color(0xFFFF2DD1)
private val NEON_V = Color(0xFF7B2FF7)
private val ICON_COLORS = listOf(
    Color(0xFF00E5FF) to Color(0xFF2979FF), Color(0xFFFF2DD1) to Color(0xFF7B2FF7), Color(0xFF69F0AE) to Color(0xFF00BFA5),
    Color(0xFFFFD740) to Color(0xFFFF6D00), Color(0xFFB388FF) to Color(0xFF536DFE), Color(0xFFFF5252) to Color(0xFFFF4081)
)
private fun iconBrush(seed: String): Brush {
    val p = ICON_COLORS[(seed.hashCode() and 0x7fffffff) % ICON_COLORS.size]
    return Brush.linearGradient(listOf(p.first, p.second))
}
private val GLASS = Color(0x14FFFFFF)
private val EDGE = Brush.linearGradient(listOf(Color(0x5500E5FF), Color(0x337B2FF7), Color(0x55FF2DD1)))

@Composable
private fun SectionTitle(text: String) {
    Row(Modifier.padding(top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 18.dp, height = 3.dp).clip(RoundedCornerShape(2.dp)).background(NEON_C))
        Text("  " + text, color = Color(0xFFB8C4FF), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
    }
}

@Composable
private fun ToolCard(emoji: String, title: String, hint: String, onClick: () -> Unit) {
    Column(
        Modifier.width(150.dp).clip(RoundedCornerShape(20.dp)).background(GLASS).border(1.dp, EDGE, RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(14.dp)
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(iconBrush(title)), contentAlignment = Alignment.Center) { Text(emoji, fontSize = 22.sp) }
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2, modifier = Modifier.padding(top = 10.dp))
        Text(hint, color = Color(0xFF8E9BD6), fontSize = 11.sp, maxLines = 2)
    }
}

@Composable
private fun AppCard(a: MiniApp, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.height(158.dp).clip(RoundedCornerShape(22.dp)).background(GLASS).border(1.dp, EDGE, RoundedCornerShape(22.dp)).clickable(onClick = onClick).padding(14.dp)
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(iconBrush(a.name)), contentAlignment = Alignment.Center) { Text(a.emoji, fontSize = 26.sp) }
        Text(a.name, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        Text(a.desc, color = Color(0xFF8E9BD6), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("OPEN  ›", color = NEON_C, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
    }
}

/**
 * "Apps and more": a full screen of its own that covers the whole app (no bottom bar, no feed tabs),
 * with only a back button. It shows your tools and the mini apps.
 */
@Composable
fun MiniAppsScreen(vm: AppViewModel, onClose: () -> Unit, onOpen: (List<Long>, Int) -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        HubContent(vm, onClose, onOpen)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HubContent(vm: AppViewModel, onClose: () -> Unit, onOpen: (List<Long>, Int) -> Unit) {
    val ctx = LocalContext.current
    val apps by MiniAppsRepo.apps.collectAsState()
    val flags by Features.flags.collectAsState()
    val profile by vm.profile.collectAsState()
    var sub by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<MiniApp?>(null) }
    var q by remember { mutableStateOf("") }
    var taps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { MiniAppsRepo.load(ctx); MiniAppsRepo.refresh(ctx); Features.refresh(ctx) }
    if (sub == "communities") {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { CommunitiesScreen(vm, onBack = { sub = null }, onOpen = onOpen) }
        return
    }
    BackHandler(enabled = true) { onClose() }
    val shown = apps.filter { q.isBlank() || it.name.contains(q.trim(), ignoreCase = true) || it.desc.contains(q.trim(), ignoreCase = true) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF040612), Color(0xFF0A1030), Color(0xFF160A33))))) {
        // a faint digital grid and two glows
        Canvas(Modifier.fillMaxSize()) {
            val step = 44.dp.toPx()
            var x = 0f
            while (x < size.width) { drawLine(Color(0x0F7FA6FF), Offset(x, 0f), Offset(x, size.height), 1f); x += step }
            var y = 0f
            while (y < size.height) { drawLine(Color(0x0F7FA6FF), Offset(0f, y), Offset(size.width, y), 1f); y += step }
            drawCircle(Brush.radialGradient(listOf(Color(0x5500E5FF), Color.Transparent), center = Offset(size.width * 0.9f, 0f), radius = size.width * 0.8f), size.width * 0.8f, Offset(size.width * 0.9f, 0f))
            drawCircle(Brush.radialGradient(listOf(Color(0x44FF2DD1), Color.Transparent), center = Offset(0f, size.height * 0.75f), radius = size.width * 0.9f), size.width * 0.9f, Offset(0f, size.height * 0.75f))
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Box(
                Modifier.padding(14.dp).size(44.dp).clip(CircleShape).background(Color(0x22FFFFFF)).border(1.dp, Color(0x44FFFFFF), CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp)) {
                item {
                    Text("APPS", modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        // hidden door: tap the title 7 times quickly to open the developer program
                        val now = System.currentTimeMillis()
                        taps = if (now - lastTap < 1500) taps + 1 else 1
                        lastTap = now
                        if (taps >= 7) { taps = 0; dialog = "dev" }
                    }, style = TextStyle(brush = Brush.horizontalGradient(listOf(NEON_C, NEON_M)), fontSize = 46.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 4.sp))
                    Text("Everything in Twirlly, in one place", color = Color(0xFF8E9BD6), fontSize = 14.sp)
                    OutlinedTextField(
                        q, { q = it.take(30) }, singleLine = true, placeholder = { Text("Search apps", color = Color(0xFF6F7BB5)) },
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp), shape = RoundedCornerShape(50),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedContainerColor = GLASS, unfocusedContainerColor = GLASS,
                            focusedBorderColor = NEON_C, unfocusedBorderColor = Color(0x44FFFFFF), cursorColor = NEON_C
                        )
                    )
                    SectionTitle("YOUR TOOLS")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (Features.on("communities", flags)) ToolCard("👥", "Communities", "Groups, chats and your people") { sub = "communities" }
                        ToolCard("🌐", "Language and safety", "Language, alerts, blocked") { dialog = "settings" }
                        ToolCard("✔️", "Verified badge", "Ask for your badge") { dialog = "verify" }
                        ToolCard("🔳", "My QR code", "Share your profile") { dialog = "qr" }
                        ToolCard("✨", "Twirlly AI", "Ideas and captions") { dialog = "ai" }
                        ToolCard("💎", "Earnings", "Gifts and payouts") { dialog = "earn" }
                        ToolCard("📷", "Scan a QR", "Open a friend's code") { scanQr(ctx) { handleScan(ctx, it) } }
                        if (Features.on("devprogram", flags)) ToolCard("🧪", "Developers", "Build mini apps") { dialog = "dev" }
                    }
                    SectionTitle("MINI APPS")
                    if (shown.isEmpty()) Text("Mini apps from the Twirlly team will show here.", color = Color(0xFF6F7BB5), modifier = Modifier.padding(vertical = 8.dp))
                }
                shown.groupBy { it.category }.forEach { (cat, list) ->
                    item(key = "c_$cat") {
                        Text(cat.uppercase(), color = NEON_M, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))
                        list.chunked(2).forEach { row ->
                            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { a -> AppCard(a, Modifier.weight(1f)) { open = a } }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
    if (dialog == "settings") NotificationSettingsDialog { dialog = null }
    if (dialog == "verify") VerificationDialog(vm) { dialog = null }
    if (dialog == "qr") MyQrDialog(profile.name) { dialog = null }
    if (dialog == "earn") CreatorEarningsDialog { dialog = null }
    if (dialog == "ai") AiAssistantDialog(vm) { dialog = null }
    if (dialog == "dev") DeveloperScreen { dialog = null }
    open?.let { a -> MiniAppViewer(a, profile.name) { open = null } }
}
