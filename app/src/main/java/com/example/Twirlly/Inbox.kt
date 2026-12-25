package com.example.twirlly

import android.Manifest
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material.icons.filled.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import kotlinx.coroutines.delay
import java.io.File
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** Remembers which notifications you have read, on this phone. */
object InboxRead {
    private fun p(ctx: Context) = ctx.getSharedPreferences("twirlly_inbox", Context.MODE_PRIVATE)
    fun ids(ctx: Context): Set<String> = HashSet(p(ctx).getStringSet("read", emptySet()) ?: emptySet())
    fun addKey(ctx: Context, key: String) {
        val cur = ArrayList(ids(ctx)); cur.add(key)
        p(ctx).edit().putStringSet("read", cur.distinct().takeLast(500).toSet()).apply()
    }
    fun add(ctx: Context, ids: Collection<Long>) {
        val cur = ArrayList(ids(ctx)); ids.forEach { cur.add(it.toString()) }
        p(ctx).edit().putStringSet("read", cur.distinct().takeLast(500).toSet()).apply()
    }
}

private fun ago(ms: Long): String {
    if (ms <= 0) return ""
    val s = (System.currentTimeMillis() - ms) / 1000
    return when { s < 60 -> "now"; s < 3600 -> (s / 60).toString() + "m"; s < 86400 -> (s / 3600).toString() + "h"; else -> (s / 86400).toString() + "d" }
}

private val BRAND = Brush.horizontalGradient(listOf(Color(0xFFFF2D87), Color(0xFF7B2FF7)))

/** Inbox in three parts: Messages (friends and shared videos), Activity (likes, comments, follows) and System. Read ones get a tick. */
@Composable
fun InboxScreen(vm: AppViewModel, onOpen: (List<Long>, Int) -> Unit) {
    val ctx = LocalContext.current
    val events by vm.events.collectAsState()
    val videos by vm.videos.collectAsState()
    val allChats by CloudChat.chats.collectAsState()
    val blockedList by Safety.blocked.collectAsState()
    val featureFlags by Features.flags.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var chat by remember { mutableStateOf<CloudChat.Chat?>(null) }
    var picker by remember { mutableStateOf(false) }
    var readIds by remember { mutableStateOf(InboxRead.ids(ctx)) }
    val visited = remember { mutableSetOf<Int>() }
    val eventsNow by rememberUpdatedState(events)
    val me = Cloud.uid() ?: ""
    val blockedIds = blockedList.map { it.uid }.toSet()
    val chats = allChats.filter { it.otherUid !in blockedIds && it.status != "declined" && (it.status != "request" || it.requestedBy == me) }
    val requests = allChats.filter { it.otherUid !in blockedIds && it.status == "request" && it.requestedBy != me }
    var showRequests by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showCommunities by remember { mutableStateOf(false) }
    val notice by RemoteContent.notice.collectAsState()
    val noticeNow by rememberUpdatedState(notice)
    LaunchedEffect(Unit) { RemoteContent.load(ctx); RemoteContent.refresh(ctx) }
    LaunchedEffect(me) { if (me.isNotEmpty()) { CloudChat.start(); Safety.start() } }
    LaunchedEffect(tab) { visited.add(tab) }
    // what you looked at is marked as read when you leave
    DisposableEffect(Unit) {
        onDispose {
            InboxRead.add(ctx, eventsNow.filter { (if (it.sys) 2 else 1) in visited }.map { it.id })
            if (2 in visited) noticeNow?.let { InboxRead.addKey(ctx, "notice_" + it.id) }
        }
    }
    BackHandler(enabled = chat != null) { chat = null }

    val activity = events.filter { !it.sys }
    val system = events.filter { it.sys }
    val msgUnread = chats.count { it.lastFrom != me && it.lastAt > it.myRead }
    val actUnread = activity.count { it.id.toString() !in readIds }
    val noticeUnread = notice != null && ("notice_" + notice!!.id) !in readIds
    val sysUnread = system.count { it.id.toString() !in readIds } + (if (noticeUnread) 1 else 0)

    val openChat = chat
    if (openChat != null) { ChatView(openChat, vm, onBack = { chat = null }, onOpen = onOpen); return }
    if (showCommunities) { CommunitiesScreen(vm, onBack = { showCommunities = false }, onOpen = onOpen); return }
    if (showRequests) { RequestsScreen(requests, onBack = { showRequests = false }, onOpenChat = { chat = it; showRequests = false }); return }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Inbox", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (Features.on("communities", featureFlags)) IconButton(onClick = { showCommunities = true }) { Icon(Icons.Default.Groups, "Communities and groups") }
            IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "Notifications and safety") }
            TextButton(onClick = {
                when (tab) {
                    0 -> chats.filter { it.lastFrom != me && it.lastAt > it.myRead }.forEach { CloudChat.markRead(it.id) }
                    1 -> { InboxRead.add(ctx, activity.map { it.id }); readIds = InboxRead.ids(ctx) }
                    else -> { InboxRead.add(ctx, system.map { it.id }); notice?.let { InboxRead.addKey(ctx, "notice_" + it.id) }; readIds = InboxRead.ids(ctx) }
                }
            }) { Text("Mark all read") }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InboxTab("Messages", msgUnread, tab == 0, Modifier.weight(1f)) { tab = 0 }
            InboxTab("Activity", actUnread, tab == 1, Modifier.weight(1f)) { tab = 1 }
            InboxTab("System", sysUnread, tab == 2, Modifier.weight(1f)) { tab = 2 }
        }
        when (tab) {
            0 -> {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(BRAND)
                        .clickable { if (me.isEmpty()) Toast.makeText(ctx, "Sign in to send messages", Toast.LENGTH_SHORT).show() else picker = true }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Edit, null, tint = Color.White)
                    Text("  New message", color = Color.White, fontWeight = FontWeight.Bold)
                }
                if (requests.isNotEmpty()) Row(
                    Modifier.fillMaxWidth().clickable { showRequests = true }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Message requests", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(requests.size.toString(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.clip(CircleShape).background(Color(0xFFFF2D87)).padding(horizontal = 9.dp, vertical = 2.dp))
                }
                if (chats.isEmpty()) Text("No messages yet. Message a friend, or send them a video from the share button.", color = Color.Gray, modifier = Modifier.padding(24.dp))
                LazyColumn(Modifier.weight(1f)) {
                    items(chats) { c ->
                        val unread = c.lastFrom != me && c.lastAt > c.myRead
                        var av by remember(c.otherUid) { mutableStateOf<String?>(null) }
                        LaunchedEffect(c.otherUid) { av = CloudChat.avatarOf(c.otherUid) }
                        Row(Modifier.fillMaxWidth().clickable { chat = c }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(av, c.otherName, 48.dp)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text("@" + c.otherName, fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium)
                                Text(
                                    (if (c.lastFrom == me) "You: " else "") + c.lastText, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp,
                                    color = if (unread) MaterialTheme.colorScheme.onBackground else Color.Gray, fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(ago(c.lastAt), fontSize = 11.sp, color = Color.Gray)
                                if (unread) Box(Modifier.padding(top = 4.dp).size(10.dp).clip(CircleShape).background(Color(0xFFFF2D87)))
                                else if (c.lastFrom == me) Text(if (c.otherRead >= c.lastAt) "✓✓" else "✓", fontSize = 11.sp, color = if (c.otherRead >= c.lastAt) Color(0xFF4FC3F7) else Color.Gray)
                                else Text("✓", fontSize = 11.sp, color = Color.Gray)
                            }
                        }
                    }
                }
            }
            else -> {
                val list = if (tab == 1) activity else system
                if (tab == 2) notice?.let { n -> NoticeCard(n, noticeUnread) { InboxRead.addKey(ctx, "notice_" + n.id); readIds = InboxRead.ids(ctx) } }
                if (list.isEmpty()) Text(if (tab == 1) "Likes, comments and new followers show here." else "Messages from Twirlly show here.", color = Color.Gray, modifier = Modifier.padding(24.dp))
                LazyColumn(Modifier.weight(1f)) {
                    items(list, key = { it.id }) { e ->
                        val unread = e.id.toString() !in readIds
                        val canOpen = e.videoId != 0L && videos.any { it.id == e.videoId }
                        Row(
                            Modifier.fillMaxWidth().background(if (unread) Color(0x14FF2D87) else Color.Transparent)
                                .clickable {
                                    InboxRead.add(ctx, listOf(e.id)); readIds = InboxRead.ids(ctx)
                                    if (canOpen) onOpen(listOf(e.videoId), 0)
                                }.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(44.dp).clip(CircleShape).background(if (e.sys) Color(0x337B2FF7) else Color(0x33FF2D87)), contentAlignment = Alignment.Center) {
                                Text(if (e.sys) "🔔" else when (e.type) { 1 -> "❤️"; 2 -> "💬"; 5 -> "👤"; 6 -> "🎬"; else -> "✨" }, fontSize = 20.sp)
                            }
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(e.text, fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal, fontSize = 14.sp)
                                Text(ago(e.time), fontSize = 11.sp, color = Color.Gray)
                            }
                            if (unread) Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFFF2D87)))
                            else Text("✓", color = Color.Gray, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
    if (showSettings) NotificationSettingsDialog { showSettings = false }
    if (picker) FriendPickerSheet(onDismiss = { picker = false }) { f ->
        picker = false
        chat = CloudChat.Chat(CloudChat.chatId(me, f.uid), f.uid, f.name, "", 0L, "", 0L, 0L)
    }
}

@Composable
private fun InboxTab(label: String, unread: Int, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(if (on) Color(0xFF7B2FF7) else Color(0x22888888)).clickable(onClick = onClick).padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = if (on) Color.White else MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        if (unread > 0) Text(
            " " + (if (unread > 99) "99+" else unread.toString()), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 4.dp).clip(RoundedCornerShape(50)).background(Color(0xFFFF2D87)).padding(horizontal = 6.dp)
        )
    }
}

private class ChatStickerPack(val name: String, val premium: Boolean, val items: List<String>)

/** Stickers for chats. The first two packs are free, the others need Premium. They move by themselves. */
private val CHAT_STICKER_PACKS = listOf(
    ChatStickerPack("Classic", false, listOf("😂", "❤️", "🔥", "👍", "😍", "🥳", "😭", "🙌", "💯", "😎", "🤩", "👏")),
    ChatStickerPack("Party", false, listOf("🎉", "🎂", "🍾", "🎈", "🪩", "💃", "🕺", "🎁", "🥂", "🎊", "🍕", "🚀")),
    ChatStickerPack("Christmas", true, listOf("🎄", "🎅", "🤶", "🦌", "☃️", "❄️", "🔔", "⛄", "🕯️", "🍪", "🌟", "🧦")),
    ChatStickerPack("Neon", true, listOf("⚡", "💎", "🌈", "🪐", "🔮", "💫", "🌙", "🧿", "💜", "💙", "🩷", "🫧")),
    ChatStickerPack("Cute", true, listOf("🐱", "🐶", "🦊", "🐼", "🐰", "🐻", "🦄", "🐸", "🐥", "🐙", "🍓", "🧸")),
    ChatStickerPack("Spooky", true, listOf("👻", "🎃", "🦇", "💀", "🕷️", "🧛", "🧟", "🕸️", "🌕", "🪦", "🍬", "🧙"))
)
private val REACTIONS = listOf("❤️", "😂", "👍", "😮", "😢", "🔥")

private val LINK_RE = Regex("https?://\\S+")

private fun chatLinks(text: String, color: Color): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (m in LINK_RE.findAll(text)) {
        append(text.substring(last, m.range.first))
        val url = m.value.trimEnd('.', ',', ')', '!', '?')
        withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline)))) { append(url) }
        append(m.value.substring(url.length))
        last = m.range.last + 1
    }
    append(text.substring(last))
}

private fun sizeText(n: Long): String = if (n >= 1_000_000L) String.format("%.1f MB", n / 1_000_000.0) else (n / 1000L).coerceAtLeast(1L).toString() + " KB"
private fun clock(ms: Long): String = String.format("%d:%02d", ms / 60000, (ms / 1000) % 60)

@Composable
private fun VoiceBubble(url: String, durationMs: Long, fg: Color) {
    var playing by remember { mutableStateOf(false) }
    var started by remember(url) { mutableStateOf(false) }
    var pos by remember { mutableIntStateOf(0) }
    val mp = remember(url) { MediaPlayer() }
    DisposableEffect(url) { onDispose { try { mp.release() } catch (_: Exception) {} } }
    LaunchedEffect(playing) { while (playing) { pos = try { mp.currentPosition } catch (e: Exception) { 0 }; delay(300) } }
    Row(
        Modifier.clickable {
            try {
                if (!started) {
                    started = true
                    mp.setDataSource(url)
                    mp.setOnPreparedListener { it.start(); playing = true }
                    mp.setOnCompletionListener { playing = false; pos = 0 }
                    mp.prepareAsync()
                } else if (playing) { mp.pause(); playing = false } else { mp.start(); playing = true }
            } catch (_: Exception) {}
        }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play", tint = fg)
        LinearProgressIndicator(progress = { if (durationMs > 0) (pos / durationMs.toFloat()).coerceIn(0f, 1f) else 0f }, modifier = Modifier.width(120.dp).padding(horizontal = 8.dp), color = fg, trackColor = fg.copy(alpha = 0.3f))
        Text(clock(durationMs), color = fg, fontSize = 12.sp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatView(chat: CloudChat.Chat, vm: AppViewModel, onBack: () -> Unit, onOpen: (List<Long>, Int) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = Cloud.uid() ?: ""
    val profile by vm.profile.collectAsState()
    val settings by vm.settings.collectAsState()
    val myGifs by vm.myGifs.collectAsState()
    val allChats by CloudChat.chats.collectAsState()
    var msgs by remember { mutableStateOf<List<CloudChat.Msg>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var epoch by remember { mutableIntStateOf(0) }
    var av by remember { mutableStateOf<String?>(null) }
    var panel by remember { mutableIntStateOf(0) }          // 0 closed, 1 stickers / GIFs / emoji
    var pack by remember { mutableIntStateOf(0) }           // 0..packs-1 stickers, then GIFs, then emoji keyboard
    var up by remember { mutableFloatStateOf(-1f) }         // upload progress, -1 = none
    var replyTo by remember { mutableStateOf<CloudChat.Msg?>(null) }
    var plus by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<CloudChat.Msg?>(null) }
    var viewImage by remember { mutableStateOf<String?>(null) }
    var viewVideo by remember { mutableStateOf<String?>(null) }
    var rec by remember { mutableStateOf<MediaRecorder?>(null) }
    var recFile by remember { mutableStateOf<File?>(null) }
    var recStart by remember { mutableLongStateOf(0L) }
    var recMs by remember { mutableLongStateOf(0L) }
    val listState = rememberLazyListState()
    val sharedUrl = allChats.firstOrNull { it.id == chat.id }?.themeUrl ?: chat.themeUrl
    var themeBmp by remember { mutableStateOf<Bitmap?>(null) }
    var themed by remember { mutableStateOf<ChatColors?>(null) }
    var themeEpoch by remember { mutableIntStateOf(0) }
    var themeMenu by remember { mutableStateOf(false) }
    var safetyMenu by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }
    val mutedSet by Safety.muted.collectAsState()
    var themeShare by remember { mutableStateOf(true) }
    val defaultText = MaterialTheme.colorScheme.onBackground
    val cc = themed ?: ChatColors.default(defaultText)
    LaunchedEffect(chat.id, sharedUrl, themeEpoch) {
        val b = ChatTheme.picture(ctx, chat.id, sharedUrl)
        themeBmp = b
        themed = if (b != null) withContext(Dispatchers.Default) { chatColorsFrom(b) } else null
    }
    val pickTheme = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch {
            val ok = ChatTheme.set(ctx, chat.id, u, themeShare)
            if (!ok && themeShare) Toast.makeText(ctx, "Saved on your phone. To share it, send a message first and try again.", Toast.LENGTH_LONG).show()
            themeEpoch++
        }
    }
    val gifLoader = remember { ImageLoader.Builder(ctx).components { if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory()) }.build() }
    val otherRead = allChats.firstOrNull { it.id == chat.id }?.otherRead ?: chat.otherRead
    val gifTab = CHAT_STICKER_PACKS.size
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()
    suspend fun deliver(kind: String, text: String = "", media: String? = null, thumb: String? = null, sticker: String? = null, name: String? = null, size: Long = 0L, dur: Long = 0L) {
        val rt = replyTo
        val ok = CloudChat.send(chat.otherUid, chat.otherName, profile.name, text, null, kind, media, thumb, sticker, name, size, dur,
            rt?.let { if (it.from == me) "You" else chat.otherName }, rt?.let { it.text.ifBlank { "[" + it.kind + "]" } })
        if (ok) replyTo = null
        if (ok) epoch++ else toast(CloudChat.lastError.ifBlank { "Could not send" })
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch {
            up = 0f
            val r = CloudChat.uploadMedia(ctx, u, false) { up = it }
            if (r == null) toast("Could not upload the photo") else deliver("photo", media = r.first)
            up = -1f
        }
    }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch {
            if (CloudChat.sizeOf(ctx, u) > 40_000_000L) { toast("Videos can be up to 40 MB"); return@launch }
            up = 0f
            val r = CloudChat.uploadMedia(ctx, u, true) { up = it }
            if (r == null) toast("Could not upload the video") else deliver("video", media = r.first, thumb = r.second)
            up = -1f
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch {
            val (name, size, mime) = CloudChat.fileInfo(ctx, u)
            if (size > 40_000_000L) { toast("Files can be up to 40 MB"); return@launch }
            up = 0f
            val url = CloudChat.uploadRaw(ctx, u, "f", name, mime) { up = it }
            if (url == null) toast("Could not upload the file") else deliver("file", media = url, name = name, size = size)
            up = -1f
        }
    }
    fun startRec() {
        try {
            val f = File(ctx.cacheDir, "voice_" + System.currentTimeMillis() + ".m4a")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64000)
            r.setAudioSamplingRate(44100)
            r.setOutputFile(f.absolutePath)
            r.prepare(); r.start()
            recFile = f; rec = r; recStart = System.currentTimeMillis(); recMs = 0L
        } catch (e: Exception) { toast("Could not start recording") }
    }
    fun stopRec(send: Boolean) {
        val r = rec ?: return
        val f = recFile
        val ms = System.currentTimeMillis() - recStart
        rec = null
        try { r.stop() } catch (_: Exception) {}
        try { r.release() } catch (_: Exception) {}
        if (send && f != null && ms > 700) scope.launch {
            up = 0f
            val url = CloudChat.uploadRaw(ctx, Uri.fromFile(f), "a", "voice.m4a", "audio/mp4") { up = it }
            if (url == null) toast("Could not send the voice message") else deliver("voice", media = url, dur = ms)
            up = -1f
            f.delete()
        } else f?.delete()
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) startRec() else toast("Allow the microphone to send voice messages") }
    fun record() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRec() else micPerm.launch(Manifest.permission.RECORD_AUDIO)
    }
    LaunchedEffect(rec) { while (rec != null) { recMs = System.currentTimeMillis() - recStart; delay(250); if (recMs > 120_000L) stopRec(true) } }
    DisposableEffect(Unit) { onDispose { try { rec?.release() } catch (_: Exception) {} } }
    LaunchedEffect(chat.otherUid) { av = CloudChat.avatarOf(chat.otherUid) }
    DisposableEffect(chat.id, epoch) { val r = CloudChat.listen(chat.id) { msgs = it }; onDispose { r.remove() } }
    LaunchedEffect(msgs.size) {
        if (msgs.isNotEmpty()) {
            listState.animateScrollToItem(msgs.size - 1)
            if (msgs.last().from != me) CloudChat.markRead(chat.id)
        }
    }
    Box(Modifier.fillMaxSize()) {
    themeBmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop); Box(Modifier.fillMaxSize().background(cc.scrim)) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = cc.text) }
            Avatar(av, chat.otherName, 38.dp)
            Text("  @" + chat.otherName, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = cc.text, modifier = Modifier.weight(1f))
            Box {
                IconButton(onClick = { safetyMenu = true }) { Icon(Icons.Default.MoreVert, "More", tint = cc.text) }
                DropdownMenu(expanded = safetyMenu, onDismissRequest = { safetyMenu = false }) {
                    DropdownMenuItem(text = { Text(if (chat.id in mutedSet) "🔔  Unmute notifications" else "🔕  Mute notifications") }, onClick = { safetyMenu = false; Safety.mute(chat.id, chat.id !in mutedSet) })
                    DropdownMenuItem(text = { Text("🚫  Block @" + chat.otherName) }, onClick = { safetyMenu = false; Safety.block(chat.otherUid, chat.otherName); Toast.makeText(ctx, "Blocked @" + chat.otherName, Toast.LENGTH_SHORT).show(); onBack() })
                    DropdownMenuItem(text = { Text("⚠️  Report") }, onClick = { safetyMenu = false; showReport = true })
                }
            }
            Box {
                IconButton(onClick = { themeMenu = true }) { Icon(Icons.Default.Palette, "Chat theme", tint = cc.text) }
                DropdownMenu(expanded = themeMenu, onDismissRequest = { themeMenu = false }) {
                    DropdownMenuItem(text = { Text("🖼  Photo theme for both of us") }, onClick = { themeMenu = false; themeShare = true; pickTheme.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                    DropdownMenuItem(text = { Text("📱  Photo only on my phone") }, onClick = { themeMenu = false; themeShare = false; pickTheme.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                    DropdownMenuItem(text = { Text("Remove theme on my phone") }, onClick = { themeMenu = false; ChatTheme.hide(ctx, chat.id); themeEpoch++ })
                    if (sharedUrl != null) DropdownMenuItem(text = { Text("Remove shared theme for both") }, onClick = { themeMenu = false; scope.launch { ChatTheme.removeShared(chat.id); ChatTheme.hide(ctx, chat.id); themeEpoch++ } })
                }
            }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(msgs, key = { it.id }) { m ->
                val mine = m.from == me
                val fg = if (mine) cc.mineText else cc.text
                val media = m.kind == "photo" || m.kind == "video" || m.kind == "gif"
                Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                    if (m.kind == "sticker" && m.sticker != null) {
                        val p = m.sticker.split(":")
                        Box(Modifier.combinedClickable(onClick = {}, onLongClick = { menu = m })) { AnimatedEmoji(p.getOrElse(1) { "✨" }, p.getOrNull(2)?.toIntOrNull() ?: 0, 96.dp) }
                    } else Column(
                        Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(18.dp))
                            .then(if (mine) Modifier.background(cc.mine) else Modifier.background(cc.other))
                            .combinedClickable(
                                onClick = {
                                    when {
                                        m.postId != null -> scope.launch {
                                            val id = vm.openLinkedPost(m.postId)
                                            if (id != null) onOpen(listOf(id), 0) else toast("This video is no longer available")
                                        }
                                        (m.kind == "photo" || m.kind == "gif") && m.mediaUrl != null -> viewImage = m.mediaUrl
                                        m.kind == "video" && m.mediaUrl != null -> viewVideo = m.mediaUrl
                                        m.kind == "file" && m.mediaUrl != null -> try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(m.mediaUrl))) } catch (_: Exception) { toast("No app can open this file") }
                                    }
                                },
                                onLongClick = { menu = m }
                            )
                            .padding(if (media) PaddingValues(4.dp) else PaddingValues(horizontal = 14.dp, vertical = 9.dp))
                    ) {
                        if (m.replyText != null) Text("↩ " + (m.replyName ?: "") + ": " + m.replyText, fontSize = 11.sp, color = fg.copy(alpha = 0.7f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (m.postId != null) {
                            Text("🎬 Video from @" + m.postUser, color = fg, fontWeight = FontWeight.Bold)
                            Text("Tap to watch", fontSize = 12.sp, color = if (mine) Color(0xCCFFFFFF) else Color.Gray)
                        }
                        if ((m.kind == "photo" || m.kind == "gif") && m.mediaUrl != null) AsyncImage(model = m.mediaUrl, contentDescription = "Picture", imageLoader = gifLoader, modifier = Modifier.heightIn(max = 280.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Fit)
                        if (m.kind == "video" && m.mediaUrl != null) Box(Modifier.size(180.dp, 240.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                            if (m.thumbUrl != null) AsyncImage(m.thumbUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            Box(Modifier.size(52.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) { Icon(Icons.Default.PlayArrow, "Play", tint = Color.White) }
                        }
                        if (m.kind == "voice" && m.mediaUrl != null) VoiceBubble(m.mediaUrl, m.durationMs, fg)
                        if (m.kind == "file") Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("📎", fontSize = 26.sp)
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(m.fileName ?: "File", color = fg, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(sizeText(m.fileSize) + " · tap to open", fontSize = 11.sp, color = if (mine) Color(0xCCFFFFFF) else Color.Gray)
                            }
                        }
                        if (m.text.isNotBlank()) Text(chatLinks(m.text, if (mine) Color(0xFFFFE082) else Color(0xFF7FB0FF)), color = fg, modifier = if (media) Modifier.padding(8.dp) else Modifier)
                    }
                    if (m.reactions.isNotEmpty()) Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        m.reactions.values.groupingBy { it }.eachCount().forEach { (e, n) ->
                            Text(e + (if (n > 1) " $n" else ""), fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x33888888)).padding(horizontal = 8.dp, vertical = 2.dp))
                        }
                    }
                    Row {
                        Text(ago(m.at), fontSize = 10.sp, color = cc.sub)
                        if (mine) Text("  " + (if (otherRead >= m.at) "✓✓" else "✓"), fontSize = 10.sp, color = if (otherRead >= m.at) Color(0xFF4FC3F7) else cc.sub)
                    }
                }
            }
        }
        replyTo?.let { rt ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Replying: " + rt.text.ifBlank { "[" + rt.kind + "]" }, fontSize = 12.sp, color = cc.sub, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextButton(onClick = { replyTo = null }) { Text("✕") }
            }
        }
        if (up >= 0f) LinearProgressIndicator(progress = { up }, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), color = Color(0xFFFF2D87))
        if (panel == 1) Column(Modifier.fillMaxWidth().height(260.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CHAT_STICKER_PACKS.forEachIndexed { i, p -> FilterChip(selected = pack == i, onClick = { pack = i }, label = { Text(p.name + (if (p.premium) " ⭐" else "")) }) }
                FilterChip(selected = pack == gifTab, onClick = { pack = gifTab }, label = { Text("GIFs") })
                FilterChip(selected = pack == gifTab + 1, onClick = { pack = gifTab + 1 }, label = { Text("Emoji") })
            }
            when {
                pack < gifTab -> { val curPack = CHAT_STICKER_PACKS[pack.coerceIn(0, CHAT_STICKER_PACKS.lastIndex)]
                  LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    gridItems(curPack.items.withIndex().toList()) { (i, e) ->
                        Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0x22888888)).clickable {
                            if (curPack.premium && !settings.premium) toast("This pack is for Premium members. Get Premium in Settings.")
                            else { panel = 0; scope.launch { deliver("sticker", sticker = "anim:$e:$i") } }
                        }.padding(6.dp), contentAlignment = Alignment.Center) { AnimatedEmoji(e, i, 52.dp) }
                    }
                  }
                }
                pack == gifTab -> {
                    if (myGifs.isEmpty()) Text("Your GIFs show here. Add them with the GIF button in comments (My GIFs).", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
                    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        gridItems(myGifs) { g ->
                            AsyncImage(model = g, contentDescription = "GIF", imageLoader = gifLoader, modifier = Modifier.height(90.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x22888888)).clickable { panel = 0; scope.launch { deliver("gif", media = g) } }, contentScale = ContentScale.Crop)
                        }
                    }
                }
                else -> EmojiPicker(Modifier.fillMaxWidth().weight(1f)) { text += it }
            }
        }
        if (rec != null) Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(Color(0xFFFF3B30)))
            Text("  Recording  " + clock(recMs), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { stopRec(false) }) { Text("Cancel") }
            Button(onClick = { stopRec(true) }) { Text("Send") }
        } else Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                IconButton(enabled = up < 0f, onClick = { plus = true }) { Icon(Icons.Default.Add, "Attach") }
                DropdownMenu(expanded = plus, onDismissRequest = { plus = false }) {
                    DropdownMenuItem(text = { Text("📷  Photo") }, onClick = { plus = false; pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                    DropdownMenuItem(text = { Text("🎥  Video (up to 40 MB)") }, onClick = { plus = false; pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) })
                    DropdownMenuItem(text = { Text("📎  File (up to 40 MB)") }, onClick = { plus = false; pickFile.launch(arrayOf("*/*")) })
                    DropdownMenuItem(text = { Text("🎤  Voice message") }, onClick = { plus = false; record() })
                }
            }
            IconButton(onClick = { panel = if (panel == 1) 0 else 1 }) { Icon(Icons.Default.EmojiEmotions, "Stickers") }
            OutlinedTextField(
                text, { text = it.take(1000) }, Modifier.weight(1f), placeholder = { Text("Message...", color = cc.sub) }, shape = RoundedCornerShape(24.dp), maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = cc.text, unfocusedTextColor = cc.text, focusedContainerColor = cc.input, unfocusedContainerColor = cc.input)
            )
            if (text.isBlank()) IconButton(enabled = up < 0f, onClick = { record() }) { Icon(Icons.Default.Mic, "Voice message") }
            else IconButton(onClick = {
                val t = text.trim(); text = ""
                scope.launch { deliver("text", t) }
            }) { Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = Color(0xFFFF2D87)) }
        }
    }
    }
    if (showReport) ReportDialog("Report @" + chat.otherName, onDismiss = { showReport = false }) { reason ->
        showReport = false
        Safety.report("user", chat.otherUid, chat.otherName, reason, chatId = chat.id, context = msgs.takeLast(6).map { (if (it.from == me) "me: " else "them: ") + it.text.ifBlank { "[" + it.kind + "]" } })
        Toast.makeText(ctx, "Thank you. We will review it.", Toast.LENGTH_SHORT).show()
    }
    menu?.let { m ->
        AlertDialog(
            onDismissRequest = { menu = null },
            confirmButton = { TextButton(onClick = { menu = null }) { Text("Close") } },
            title = { Text("React") },
            text = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        REACTIONS.forEach { e ->
                            Text(e, fontSize = 28.sp, modifier = Modifier.clickable { CloudChat.react(chat.id, m.id, if (m.reactions[me] == e) null else e); menu = null })
                        }
                    }
                    if (m.text.isNotBlank()) TextButton(onClick = { val tx = m.text; menu = null; scope.launch { val t = translateText(ctx, tx, AppLang.get(ctx)); Toast.makeText(ctx, t ?: "Already in your language", Toast.LENGTH_LONG).show() } }) { Text("🌐  Translate") }
                    TextButton(onClick = { replyTo = m; menu = null }) { Text("↩  Reply") }
                    if (m.from == me) TextButton(onClick = { CloudChat.deleteMsg(chat.id, m.id); menu = null }) { Text("Delete for everyone", color = Color(0xFFFF6B6B)) }
                }
            }
        )
    }
    viewImage?.let { u ->
        Dialog(onDismissRequest = { viewImage = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { viewImage = null }, contentAlignment = Alignment.Center) { AsyncImage(model = u, contentDescription = "Picture", imageLoader = gifLoader, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        }
    }
    viewVideo?.let { u -> ChatVideoDialog(u) { viewVideo = null } }
}

@Composable
private fun ChatVideoDialog(url: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val player = remember(url) { ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(url)); prepare(); playWhenReady = true } }
    DisposableEffect(player) { onDispose { player.release() } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(factory = { c -> PlayerView(c).apply { this.player = player; useController = true } }, modifier = Modifier.fillMaxSize())
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding()) { Icon(Icons.Default.Close, "Close", tint = Color.White) }
        }
    }
}

/** Pick a friend (people you follow, or search a username). Used by the inbox and the share sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendPickerSheet(onDismiss: () -> Unit, onPick: (CloudChat.Friend) -> Unit) {
    var q by remember { mutableStateOf("") }
    var list by remember { mutableStateOf<List<CloudChat.Friend>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    LaunchedEffect(q) {
        busy = true
        list = (if (q.trim().length >= 2) CloudChat.search(q.trim().lowercase().removePrefix("@")) else CloudChat.friends()).filter { it.uid !in Safety.blockedUids }
        busy = false
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF1A1A1A)) {
        Column(Modifier.fillMaxWidth().heightIn(min = 320.dp, max = 560.dp).navigationBarsPadding().padding(horizontal = 16.dp)) {
            Text("Send to", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            OutlinedTextField(q, { q = it.take(24) }, singleLine = true, placeholder = { Text("Search a username") }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), shape = RoundedCornerShape(50))
            if (Cloud.uid() == null) Text("Sign in to send messages.", color = Color.Gray)
            else if (list.isEmpty() && !busy) Text("Follow people to see them here, or search a username.", color = Color.Gray)
            LazyColumn {
                items(list, key = { it.uid }) { f ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(f) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(f.avatar, f.name, 42.dp)
                        Text("  @" + f.name + (if (f.mutual) "  ·  friends" else ""), color = Color.White, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}
