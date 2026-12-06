package com.example.twirlly

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
    val chats by CloudChat.chats.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var chat by remember { mutableStateOf<CloudChat.Chat?>(null) }
    var picker by remember { mutableStateOf(false) }
    var readIds by remember { mutableStateOf(InboxRead.ids(ctx)) }
    val visited = remember { mutableSetOf<Int>() }
    val eventsNow by rememberUpdatedState(events)
    val me = Cloud.uid() ?: ""
    LaunchedEffect(me) { if (me.isNotEmpty()) CloudChat.start() }
    LaunchedEffect(tab) { visited.add(tab) }
    // what you looked at is marked as read when you leave
    DisposableEffect(Unit) {
        onDispose { InboxRead.add(ctx, eventsNow.filter { (if (it.sys) 2 else 1) in visited }.map { it.id }) }
    }
    BackHandler(enabled = chat != null) { chat = null }

    val activity = events.filter { !it.sys }
    val system = events.filter { it.sys }
    val msgUnread = chats.count { it.lastFrom != me && it.lastAt > it.myRead }
    val actUnread = activity.count { it.id.toString() !in readIds }
    val sysUnread = system.count { it.id.toString() !in readIds }

    val openChat = chat
    if (openChat != null) { ChatView(openChat, vm, onBack = { chat = null }, onOpen = onOpen); return }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Inbox", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                when (tab) {
                    0 -> chats.filter { it.lastFrom != me && it.lastAt > it.myRead }.forEach { CloudChat.markRead(it.id) }
                    1 -> { InboxRead.add(ctx, activity.map { it.id }); readIds = InboxRead.ids(ctx) }
                    else -> { InboxRead.add(ctx, system.map { it.id }); readIds = InboxRead.ids(ctx) }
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

@Composable
private fun ChatView(chat: CloudChat.Chat, vm: AppViewModel, onBack: () -> Unit, onOpen: (List<Long>, Int) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = Cloud.uid() ?: ""
    val profile by vm.profile.collectAsState()
    val allChats by CloudChat.chats.collectAsState()
    var msgs by remember { mutableStateOf<List<CloudChat.Msg>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var epoch by remember { mutableIntStateOf(0) }
    var av by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val otherRead = allChats.firstOrNull { it.id == chat.id }?.otherRead ?: chat.otherRead
    LaunchedEffect(chat.otherUid) { av = CloudChat.avatarOf(chat.otherUid) }
    DisposableEffect(chat.id, epoch) { val r = CloudChat.listen(chat.id) { msgs = it }; onDispose { r.remove() } }
    LaunchedEffect(msgs.size) {
        if (msgs.isNotEmpty()) {
            listState.animateScrollToItem(msgs.size - 1)
            if (msgs.last().from != me) CloudChat.markRead(chat.id)
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Avatar(av, chat.otherName, 38.dp)
            Text("  @" + chat.otherName, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(msgs, key = { it.id }) { m ->
                val mine = m.from == me
                Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                    Column(
                        Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(18.dp))
                            .then(if (mine) Modifier.background(BRAND) else Modifier.background(Color(0x33888888)))
                            .then(if (m.postId != null) Modifier.clickable {
                                scope.launch {
                                    val id = vm.openLinkedPost(m.postId)
                                    if (id != null) onOpen(listOf(id), 0) else Toast.makeText(ctx, "This video is no longer available", Toast.LENGTH_SHORT).show()
                                }
                            } else Modifier)
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        if (m.postId != null) {
                            Text("🎬 Video from @" + m.postUser, color = if (mine) Color.White else MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
                            Text("Tap to watch", fontSize = 12.sp, color = if (mine) Color(0xCCFFFFFF) else Color.Gray)
                        }
                        if (m.text.isNotBlank()) Text(m.text, color = if (mine) Color.White else MaterialTheme.colorScheme.onBackground)
                    }
                    Row {
                        Text(ago(m.at), fontSize = 10.sp, color = Color.Gray)
                        if (mine) Text("  " + (if (otherRead >= m.at) "✓✓" else "✓"), fontSize = 10.sp, color = if (otherRead >= m.at) Color(0xFF4FC3F7) else Color.Gray)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it.take(1000) }, Modifier.weight(1f), placeholder = { Text("Message...") }, shape = RoundedCornerShape(24.dp), maxLines = 4)
            IconButton(enabled = text.isNotBlank(), onClick = {
                val t = text.trim(); text = ""
                scope.launch {
                    val ok = CloudChat.send(chat.otherUid, chat.otherName, profile.name, t)
                    if (ok) epoch++ else Toast.makeText(ctx, "Could not send", Toast.LENGTH_SHORT).show()
                }
            }) { Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = if (text.isNotBlank()) Color(0xFFFF2D87) else Color.Gray) }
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
        list = if (q.trim().length >= 2) CloudChat.search(q.trim().lowercase().removePrefix("@")) else CloudChat.friends()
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
                        Text("  @" + f.name, color = Color.White, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}
