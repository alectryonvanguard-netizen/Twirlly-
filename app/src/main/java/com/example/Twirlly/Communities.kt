package com.example.twirlly

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Communities (public, with a feed, a chat and moderators) and group chats (private, friends only).
 * Both live in the Firestore collection "communities"; "kind" tells them apart.
 */
object Groups {
    class Community(val id: String, val kind: String, val name: String, val desc: String, val topic: String, val rules: String, val ownerUid: String, val joinMode: String,
        val avatarUrl: String? = null, val coverUrl: String? = null, val accent: Long = 0L, val announcement: String = "")
    class Mine(val id: String, val name: String, val kind: String, val role: String)
    class Member(val uid: String, val name: String, val role: String)
    class CPost(val id: String, val postId: String, val uid: String, val username: String, val caption: String, val cover: String?, val pinned: Boolean)
    class GMsg(
        val id: String, val from: String, val name: String, val text: String, val kind: String, val mediaUrl: String?, val sticker: String?,
        val at: Long, val replyName: String?, val replyText: String?, val reactions: Map<String, String>
    )

    private fun db() = FirebaseFirestore.getInstance()
    private fun me() = Cloud.uid()
    private val _mine = MutableStateFlow<List<Mine>>(emptyList())
    val mine: StateFlow<List<Mine>> = _mine.asStateFlow()
    private var reg: ListenerRegistration? = null
    private var regUid: String? = null

    fun start() {
        val m = me() ?: return
        if (regUid == m) return
        reg?.remove()
        regUid = m
        reg = db().collection("users").document(m).collection("communities").addSnapshotListener { s, e ->
            if (e != null || s == null) return@addSnapshotListener
            _mine.value = s.documents.map { Mine(it.id, it.getString("name") ?: "Community", it.getString("kind") ?: "community", it.getString("role") ?: "member") }
                .sortedBy { it.name.lowercase() }
        }
    }

    private fun parse(d: DocumentSnapshot): Community? {
        if (!d.exists()) return null
        return Community(d.id, d.getString("kind") ?: "community", d.getString("name") ?: "Community", d.getString("desc") ?: "", d.getString("topic") ?: "",
            d.getString("rules") ?: "", d.getString("ownerUid") ?: "", d.getString("joinMode") ?: "open",
            d.getString("avatarUrl"), d.getString("coverUrl"), d.getLong("accent") ?: 0L, d.getString("announcement") ?: "")
    }

    suspend fun get(cid: String): Community? = try { parse(db().collection("communities").document(cid).get().await()) } catch (e: Exception) { null }

    /** Public communities, newest first. */
    suspend fun discover(): List<Community> = try {
        db().collection("communities").whereEqualTo("kind", "community").limit(80).get().await().documents.mapNotNull { parse(it) }.reversed()
    } catch (e: Exception) { emptyList() }

    suspend fun memberCount(cid: String): Long = try {
        db().collection("communities").document(cid).collection("members").count().get(AggregateSource.SERVER).await().count
    } catch (e: Exception) { 0L }

    suspend fun create(kind: String, name: String, desc: String, topic: String, rules: String, joinMode: String, friends: List<CloudChat.Friend>, myName: String): String? {
        val m = me() ?: return null
        return try {
            val ref = db().collection("communities").document()
            val bt = db().batch()
            val n = name.trim()
            bt.set(ref, hashMapOf("kind" to kind, "name" to n, "desc" to desc.trim(), "topic" to topic, "rules" to rules.trim(), "joinMode" to joinMode, "ownerUid" to m, "createdAt" to FieldValue.serverTimestamp()))
            bt.set(ref.collection("members").document(m), hashMapOf("role" to "owner", "name" to myName, "at" to FieldValue.serverTimestamp()))
            bt.set(db().collection("users").document(m).collection("communities").document(ref.id), hashMapOf("name" to n, "kind" to kind, "role" to "owner", "at" to FieldValue.serverTimestamp()))
            if (kind == "group") friends.take(30).forEach { f ->
                bt.set(ref.collection("members").document(f.uid), hashMapOf("role" to "member", "name" to f.name, "at" to FieldValue.serverTimestamp()))
                bt.set(db().collection("users").document(f.uid).collection("communities").document(ref.id), hashMapOf("name" to n, "kind" to kind, "role" to "member", "at" to FieldValue.serverTimestamp()))
            }
            bt.commit().await()
            start()
            ref.id
        } catch (e: Exception) { null }
    }

    /** Joins a public community. Returns "member", "pending" (the moderators must approve) or "" if it failed. */
    suspend fun join(c: Community, myName: String): String {
        val m = me() ?: return ""
        val role = if (c.joinMode == "approval") "pending" else "member"
        return try {
            val bt = db().batch()
            bt.set(db().collection("communities").document(c.id).collection("members").document(m), hashMapOf("role" to role, "name" to myName, "at" to FieldValue.serverTimestamp()))
            bt.set(db().collection("users").document(m).collection("communities").document(c.id), hashMapOf("name" to c.name, "kind" to c.kind, "role" to role, "at" to FieldValue.serverTimestamp()))
            bt.commit().await()
            role
        } catch (e: Exception) { "" }
    }

    suspend fun leave(cid: String): Boolean {
        val m = me() ?: return false
        return try {
            val bt = db().batch()
            bt.delete(db().collection("communities").document(cid).collection("members").document(m))
            bt.delete(db().collection("users").document(m).collection("communities").document(cid))
            bt.commit().await()
            true
        } catch (e: Exception) { false }
    }

    fun listenMyRole(cid: String, onRole: (String?) -> Unit): ListenerRegistration {
        val m = me() ?: ""
        return db().collection("communities").document(cid).collection("members").document(m.ifEmpty { "none" }).addSnapshotListener { s, e ->
            if (e == null) onRole(if (s != null && s.exists()) s.getString("role") else null)
        }
    }

    fun listenMembers(cid: String, onList: (List<Member>) -> Unit): ListenerRegistration =
        db().collection("communities").document(cid).collection("members").limit(200).addSnapshotListener { s, e ->
            if (e != null || s == null) return@addSnapshotListener
            val order = listOf("owner", "mod", "pending", "member")
            onList(s.documents.map { Member(it.id, it.getString("name") ?: "user", it.getString("role") ?: "member") }.sortedWith(compareBy({ order.indexOf(it.role) }, { it.name.lowercase() })))
        }

    fun listenPosts(cid: String, onList: (List<CPost>) -> Unit): ListenerRegistration =
        db().collection("communities").document(cid).collection("posts").orderBy("at", Query.Direction.DESCENDING).limit(60).addSnapshotListener { s, e ->
            if (e != null || s == null) return@addSnapshotListener
            onList(s.documents.map { CPost(it.id, it.getString("postId") ?: it.id, it.getString("uid") ?: "", it.getString("username") ?: "", it.getString("caption") ?: "", it.getString("cover"), it.getBoolean("pinned") == true) }
                .sortedByDescending { it.pinned })
        }

    /** Puts one of your published videos into the community feed. */
    suspend fun sharePost(cid: String, cloudId: String): Boolean {
        val m = me() ?: return false
        return try {
            val p = db().collection("posts").document(cloudId).get().await()
            if (!p.exists() || p.getString("uid") != m) return false
            db().collection("communities").document(cid).collection("posts").document(cloudId).set(
                hashMapOf("postId" to cloudId, "uid" to m, "username" to (p.getString("username") ?: ""), "caption" to (p.getString("caption") ?: "").take(200),
                    "cover" to (p.getString("cover") ?: ""), "pinned" to false, "at" to FieldValue.serverTimestamp())
            ).await()
            true
        } catch (e: Exception) { false }
    }

    fun removePost(cid: String, pid: String) { try { db().collection("communities").document(cid).collection("posts").document(pid).delete() } catch (_: Exception) {} }
    fun pinPost(cid: String, pid: String, on: Boolean) { try { db().collection("communities").document(cid).collection("posts").document(pid).update("pinned", on) } catch (_: Exception) {} }

    fun listenMessages(cid: String, onList: (List<GMsg>) -> Unit): ListenerRegistration =
        db().collection("communities").document(cid).collection("messages").orderBy("createdAt").limitToLast(100).addSnapshotListener { s, e ->
            if (e != null || s == null) return@addSnapshotListener
            onList(s.documents.map { d ->
                val rx = (d.get("reactions") as? Map<*, *>)?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }?.toMap() ?: emptyMap()
                val rp = d.get("replyTo") as? Map<*, *>
                GMsg(d.id, d.getString("from") ?: "", d.getString("name") ?: "user", d.getString("text") ?: "", d.getString("kind") ?: "text", d.getString("mediaUrl"), d.getString("sticker"),
                    d.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis(), rp?.get("name") as? String, rp?.get("text") as? String, rx)
            })
        }

    suspend fun sendMessage(cid: String, myName: String, text: String, kind: String = "text", media: String? = null, sticker: String? = null, replyName: String? = null, replyText: String? = null): Boolean {
        val m = me() ?: return false
        if (text.isBlank() && media == null && sticker == null) return false
        return try {
            val d = hashMapOf<String, Any>("from" to m, "name" to myName, "text" to text.take(1000), "kind" to kind, "createdAt" to FieldValue.serverTimestamp())
            if (media != null) d["mediaUrl"] = media
            if (sticker != null) d["sticker"] = sticker
            if (replyName != null && replyText != null) d["replyTo"] = mapOf("name" to replyName, "text" to replyText.take(120))
            db().collection("communities").document(cid).collection("messages").add(d).await()
            true
        } catch (e: Exception) { false }
    }

    fun deleteMessage(cid: String, mid: String) { try { db().collection("communities").document(cid).collection("messages").document(mid).delete() } catch (_: Exception) {} }
    fun react(cid: String, mid: String, emoji: String?) {
        val m = me() ?: return
        try { db().collection("communities").document(cid).collection("messages").document(mid).update("reactions.$m", emoji ?: FieldValue.delete()) } catch (_: Exception) {}
    }

    fun setRole(cid: String, uid: String, role: String) {
        try {
            db().collection("communities").document(cid).collection("members").document(uid).update("role", role)
            db().collection("users").document(uid).collection("communities").document(cid).update("role", role)
        } catch (_: Exception) {}
    }

    fun removeMember(cid: String, uid: String, ban: Boolean) {
        try {
            val bt = db().batch()
            bt.delete(db().collection("communities").document(cid).collection("members").document(uid))
            bt.delete(db().collection("users").document(uid).collection("communities").document(cid))
            if (ban) bt.set(db().collection("communities").document(cid).collection("bans").document(uid), hashMapOf("at" to FieldValue.serverTimestamp()))
            bt.commit()
        } catch (_: Exception) {}
    }

    fun updateInfo(cid: String, desc: String, rules: String, joinMode: String, announcement: String, accent: Long, avatarUrl: String?, coverUrl: String?) {
        val m = hashMapOf<String, Any>("desc" to desc.trim().take(300), "rules" to rules.trim().take(800), "joinMode" to joinMode, "announcement" to announcement.trim().take(300), "accent" to accent)
        if (avatarUrl != null) m["avatarUrl"] = avatarUrl
        if (coverUrl != null) m["coverUrl"] = coverUrl
        try { db().collection("communities").document(cid).update(m) } catch (_: Exception) {}
    }

    class CEvent(val id: String, val title: String, val startsAt: Long, val place: String)

    fun listenEvents(cid: String, onList: (List<CEvent>) -> Unit): ListenerRegistration =
        db().collection("communities").document(cid).collection("events").orderBy("startsAt").limit(40).addSnapshotListener { s, e ->
            if (e != null || s == null) return@addSnapshotListener
            onList(s.documents.map { CEvent(it.id, it.getString("title") ?: "", it.getLong("startsAt") ?: 0L, it.getString("place") ?: "") })
        }

    suspend fun createEvent(cid: String, title: String, startsAt: Long, place: String): Boolean {
        val m = me() ?: return false
        return try {
            db().collection("communities").document(cid).collection("events").add(hashMapOf("title" to title.trim().take(60), "startsAt" to startsAt, "place" to place.trim().take(80), "by" to m, "at" to FieldValue.serverTimestamp())).await()
            true
        } catch (e: Exception) { false }
    }

    fun deleteEvent(cid: String, eid: String) { try { db().collection("communities").document(cid).collection("events").document(eid).delete() } catch (_: Exception) {} }

    suspend fun goingCount(cid: String, eid: String): Long = try {
        db().collection("communities").document(cid).collection("events").document(eid).collection("rsvps").count().get(AggregateSource.SERVER).await().count
    } catch (e: Exception) { 0L }

    suspend fun amGoing(cid: String, eid: String): Boolean {
        val m = me() ?: return false
        return try { db().collection("communities").document(cid).collection("events").document(eid).collection("rsvps").document(m).get().await().exists() } catch (e: Exception) { false }
    }

    suspend fun rsvp(cid: String, eid: String, on: Boolean) {
        val m = me() ?: return
        val ref = db().collection("communities").document(cid).collection("events").document(eid).collection("rsvps").document(m)
        try { if (on) ref.set(hashMapOf("at" to FieldValue.serverTimestamp())).await() else ref.delete().await() } catch (_: Exception) {}
    }
}

private val TOPICS_C = listOf("All", "Anime", "Gaming", "Music", "Learning", "Fashion", "Comedy", "Sports", "Art", "Chat")
private val GROUP_STICKERS = listOf("😂", "❤️", "🔥", "👍", "😍", "🥳", "😭", "🙌", "💯", "😎", "🤩", "👏", "🎉", "🎂", "🚀", "💪", "👀", "🙏", "😱", "🤯", "🍕", "🎮", "🌸", "⭐")
private val GBRAND = Brush.horizontalGradient(listOf(Color(0xFFFF2D87), Color(0xFF7B2FF7)))

private fun letterBadge(name: String) = (name.trim().firstOrNull() ?: '?').uppercaseChar().toString()

@Composable
private fun CBadge(name: String, size: Int, url: String? = null, accent: Long = 0L) {
    if (!url.isNullOrBlank()) { AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size.dp).clip(CircleShape)); return }
    Box(Modifier.size(size.dp).clip(CircleShape).background(if (accent != 0L) Brush.linearGradient(listOf(Color(accent), Color(0xFF7B2FF7))) else GBRAND), contentAlignment = Alignment.Center) {
        Text(letterBadge(name), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size / 2.2f).sp)
    }
}

/** Your communities and group chats, finding new ones, and starting your own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommunitiesScreen(vm: AppViewModel, onBack: () -> Unit, onOpen: (List<Long>, Int) -> Unit) {
    val mine by Groups.mine.collectAsState()
    var openId by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    var found by remember { mutableStateOf<List<Groups.Community>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("All") }
    var createKind by remember { mutableStateOf<String?>(null) }
    var newMenu by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Groups.start() }
    LaunchedEffect(tab, createKind) { if (tab == 1) { loading = true; found = Groups.discover(); loading = false } }
    BackHandler(enabled = true) { if (createKind != null) createKind = null else if (openId != null) openId = null else onBack() }
    val id = openId
    if (id != null) { CommunityScreen(id, vm, onBack = { openId = null }, onOpen = onOpen); return }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Communities", fontWeight = FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.weight(1f))
            Box {
                Button(onClick = { newMenu = true }) { Icon(Icons.Default.Add, null); Text(" New") }
                DropdownMenu(expanded = newMenu, onDismissRequest = { newMenu = false }) {
                    DropdownMenuItem(text = { Text("🌍  Community (public)") }, onClick = { newMenu = false; createKind = "community" })
                    DropdownMenuItem(text = { Text("👥  Group chat (friends)") }, onClick = { newMenu = false; createKind = "group" })
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Mine (" + mine.size + ")") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Discover") })
        }
        if (tab == 0) {
            if (mine.isEmpty()) Text("You are not in any community or group yet. Find one in Discover, or start your own with New.", color = Color.Gray, modifier = Modifier.padding(24.dp))
            LazyColumn(Modifier.weight(1f)) {
                items(mine, key = { it.id }) { m ->
                    Row(Modifier.fillMaxWidth().clickable { openId = m.id }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CBadge(m.name, 46)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(m.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text((if (m.kind == "group") "Group chat" else "Community") + (if (m.role == "owner") " · you own it" else if (m.role == "mod") " · moderator" else if (m.role == "pending") " · waiting for approval" else ""), fontSize = 12.sp, color = Color.Gray)
                        }
                    }
                }
            }
        } else {
            OutlinedTextField(q, { q = it.take(30) }, singleLine = true, placeholder = { Text("Search communities") }, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), shape = RoundedCornerShape(50))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TOPICS_C.forEach { t -> FilterChip(selected = topic == t, onClick = { topic = t }, label = { Text(t) }) }
            }
            val list = found.filter { (topic == "All" || it.topic == topic) && (q.isBlank() || it.name.contains(q.trim(), ignoreCase = true)) }
            if (loading) Text("Loading...", color = Color.Gray, modifier = Modifier.padding(24.dp))
            else if (list.isEmpty()) Text("No communities here yet. Be the first: tap New.", color = Color.Gray, modifier = Modifier.padding(24.dp))
            LazyColumn(Modifier.weight(1f)) {
                items(list, key = { it.id }) { c ->
                    Row(Modifier.fillMaxWidth().clickable { openId = c.id }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CBadge(c.name, 46, c.avatarUrl, c.accent)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(c.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text((if (c.topic.isNotBlank()) c.topic + " · " else "") + c.desc, fontSize = 12.sp, color = Color.Gray, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    createKind?.let { k -> CreateGroupDialog(k, vm, onDismiss = { createKind = null }) { newId -> createKind = null; openId = newId } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateGroupDialog(kind: String, vm: AppViewModel, onDismiss: () -> Unit, onCreated: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile by vm.profile.collectAsState()
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var rules by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("Chat") }
    var approval by remember { mutableStateOf(false) }
    var friends by remember { mutableStateOf<List<CloudChat.Friend>>(emptyList()) }
    val picked = remember { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(kind) { if (kind == "group") friends = CloudChat.friends() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (kind == "group") "New group chat" else "New community") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name (3 to 40 letters)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (kind == "community") {
                    OutlinedTextField(desc, { desc = it.take(300) }, label = { Text("What is it about?") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    OutlinedTextField(rules, { rules = it.take(800) }, label = { Text("Rules (optional)") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    Text("Topic", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { TOPICS_C.drop(1).forEach { t -> FilterChip(selected = topic == t, onClick = { topic = t }, label = { Text(t) }) } }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Moderators approve new members", Modifier.weight(1f)); Switch(checked = approval, onCheckedChange = { approval = it })
                    }
                } else {
                    Text("Add friends (people you follow)", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                    if (friends.isEmpty()) Text("Follow people first to add them.", color = Color.Gray, fontSize = 12.sp)
                    friends.forEach { f ->
                        Row(Modifier.fillMaxWidth().clickable { if (f.uid in picked) picked.remove(f.uid) else picked.add(f.uid) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = f.uid in picked, onCheckedChange = { if (it) picked.add(f.uid) else picked.remove(f.uid) })
                            Text("@" + f.name)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && name.trim().length >= 3 && (kind == "community" || picked.isNotEmpty()), onClick = {
                busy = true
                scope.launch {
                    val id = Groups.create(kind, name, desc, if (kind == "group") "" else topic, rules, if (approval) "approval" else "open", friends.filter { it.uid in picked }, profile.name)
                    busy = false
                    if (id != null) onCreated(id) else Toast.makeText(ctx, "Could not create it. Check your connection.", Toast.LENGTH_LONG).show()
                }
            }) { Text(if (busy) "Creating..." else "Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommunityScreen(cid: String, vm: AppViewModel, onBack: () -> Unit, onOpen: (List<Long>, Int) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile by vm.profile.collectAsState()
    var c by remember { mutableStateOf<Groups.Community?>(null) }
    var role by remember { mutableStateOf<String?>(null) }
    var members by remember { mutableStateOf<List<Groups.Member>>(emptyList()) }
    var posts by remember { mutableStateOf<List<Groups.CPost>>(emptyList()) }
    var count by remember { mutableLongStateOf(0L) }
    var tab by remember { mutableIntStateOf(0) }
    var showRules by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    var sharePick by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(cid) { c = Groups.get(cid); count = Groups.memberCount(cid) }
    DisposableEffect(cid) { val r = Groups.listenMyRole(cid) { role = it }; onDispose { r.remove() } }
    val isMember = role == "member" || role == "mod" || role == "owner"
    val isMod = role == "mod" || role == "owner"
    val com = c
    DisposableEffect(cid, isMember) {
        val r = if (isMember || com?.kind == "community") Groups.listenMembers(cid) { members = it } else null
        onDispose { r?.remove() }
    }
    DisposableEffect(cid) { val r = Groups.listenPosts(cid) { posts = it }; onDispose { r.remove() } }
    if (com == null) { Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.Center) { Text("Loading...", color = Color.Gray) }; return }
    val isGroup = com.kind == "group"
    val tabs = if (isGroup) listOf("Chat", "Members") else listOf("Posts", "Chat", "Events", "Members")
    val accentColor = if (com.accent != 0L) Color(com.accent) else Color(0xFF7B2FF7)
    val tabName = tabs[tab.coerceIn(0, tabs.lastIndex)]
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Box(Modifier.fillMaxWidth().height(if (com.coverUrl.isNullOrBlank() && com.accent == 0L) 0.dp else 110.dp).background(Brush.linearGradient(listOf(accentColor, Color(0xFF14141C))))) {
            if (!com.coverUrl.isNullOrBlank()) AsyncImage(model = com.coverUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000)))))
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            CBadge(com.name, 44, com.avatarUrl, com.accent)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(com.name, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text((if (isGroup) "Group chat" else "Community") + " · " + count + " members" + (if (com.topic.isNotBlank()) " · " + com.topic else ""), fontSize = 12.sp, color = Color.Gray)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (!isGroup) DropdownMenuItem(text = { Text("📜  About and rules") }, onClick = { menu = false; showRules = true })
                    if (isMod && !isGroup) DropdownMenuItem(text = { Text("✏️  Edit") }, onClick = { menu = false; edit = true })
                    if (!isGroup) DropdownMenuItem(text = { Text("⚠️  Report") }, onClick = { menu = false; report = true })
                    if (isMember && role != "owner") DropdownMenuItem(text = { Text("🚪  Leave") }, onClick = { menu = false; scope.launch { Groups.leave(cid); onBack() } })
                }
            }
        }
        if (com.announcement.isNotBlank()) Text("📢  " + com.announcement, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(accentColor.copy(alpha = 0.18f)).padding(10.dp))
        if (!isMember) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (com.desc.isNotBlank()) Text(com.desc, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                if (role == "pending") Text("Your request is waiting for the moderators.", color = Color(0xFFFFB74D))
                else if (!isGroup) Button(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        val r = Groups.join(com, profile.name); busy = false
                        if (r.isEmpty()) Toast.makeText(ctx, "Could not join. You may have been removed from this community.", Toast.LENGTH_LONG).show()
                    }
                }) { Text(if (com.joinMode == "approval") "Ask to join" else "Join") }
                else Text("This is a private group.", color = Color.Gray)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEachIndexed { i, t -> FilterChip(selected = tab == i, onClick = { tab = i }, label = { Text(t + (if (t == "Members" && isMod && members.any { it.role == "pending" }) " •" else "")) }) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tabName) {
                "Posts" -> Column(Modifier.fillMaxSize()) {
                    if (isMember) Button(onClick = { sharePick = true }, modifier = Modifier.padding(12.dp)) { Text("Share one of my videos") }
                    if (posts.isEmpty()) Text("No videos here yet.", color = Color.Gray, modifier = Modifier.padding(24.dp))
                    LazyColumn(Modifier.weight(1f)) {
                        items(posts, key = { it.id }) { p ->
                            var pm by remember { mutableStateOf(false) }
                            Box {
                                Row(Modifier.fillMaxWidth().clickable { scope.launch { val vid = vm.openLinkedPost(p.postId); if (vid != null) onOpen(listOf(vid), 0) else Toast.makeText(ctx, "This video is no longer available", Toast.LENGTH_SHORT).show() } }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(70.dp, 96.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x22888888))) {
                                        if (!p.cover.isNullOrBlank()) AsyncImage(model = p.cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    }
                                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                        Text((if (p.pinned) "📌 " else "") + "@" + p.username, fontWeight = FontWeight.Bold)
                                        Text(p.caption, maxLines = 3, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = Color.Gray)
                                    }
                                    if (isMod || p.uid == Cloud.uid()) IconButton(onClick = { pm = true }) { Icon(Icons.Default.MoreVert, "Options") }
                                }
                                DropdownMenu(expanded = pm, onDismissRequest = { pm = false }) {
                                    if (isMod) DropdownMenuItem(text = { Text(if (p.pinned) "Unpin" else "📌  Pin to top") }, onClick = { pm = false; Groups.pinPost(cid, p.id, !p.pinned) })
                                    DropdownMenuItem(text = { Text("Remove from community") }, onClick = { pm = false; Groups.removePost(cid, p.id) })
                                }
                            }
                        }
                    }
                }
                "Events" -> EventsTab(cid, isMember, isMod)
                "Chat" -> if (isMember) GroupChatView(cid, role ?: "member", profile.name) else Text("Join to read and write in the chat.", color = Color.Gray, modifier = Modifier.padding(24.dp))
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    if (!isMember && !(com.kind == "community")) item { Text("Members are only visible to members.", color = Color.Gray, modifier = Modifier.padding(24.dp)) }
                    items(members, key = { it.uid }) { m ->
                        var mm by remember { mutableStateOf(false) }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            CBadge(m.name, 36)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text("@" + m.name, fontWeight = FontWeight.Medium)
                                Text(when (m.role) { "owner" -> "Owner"; "mod" -> "Moderator"; "pending" -> "Waiting for approval"; else -> "Member" }, fontSize = 12.sp, color = if (m.role == "pending") Color(0xFFFFB74D) else Color.Gray)
                            }
                            if (isMod && m.uid != Cloud.uid() && m.role != "owner") Box {
                                if (m.role == "pending") Row {
                                    TextButton(onClick = { Groups.setRole(cid, m.uid, "member") }) { Text("Approve") }
                                    TextButton(onClick = { Groups.removeMember(cid, m.uid, false) }) { Text("Reject") }
                                } else IconButton(onClick = { mm = true }) { Icon(Icons.Default.MoreVert, "Options") }
                                DropdownMenu(expanded = mm, onDismissRequest = { mm = false }) {
                                    if (role == "owner") DropdownMenuItem(text = { Text(if (m.role == "mod") "Remove as moderator" else "Make moderator") }, onClick = { mm = false; Groups.setRole(cid, m.uid, if (m.role == "mod") "member" else "mod") })
                                    DropdownMenuItem(text = { Text("Remove from " + (if (isGroup) "group" else "community")) }, onClick = { mm = false; Groups.removeMember(cid, m.uid, false) })
                                    if (!isGroup) DropdownMenuItem(text = { Text("Remove and ban") }, onClick = { mm = false; Groups.removeMember(cid, m.uid, true) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showRules) AlertDialog(
        onDismissRequest = { showRules = false }, confirmButton = { TextButton(onClick = { showRules = false }) { Text("Close") } },
        title = { Text(com.name) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(com.desc.ifBlank { "No description yet." }); Text("Rules", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp)); Text(com.rules.ifBlank { "Be kind. No spam, hate or nudity." }) } }
    )
    if (report) ReportDialog("Report " + com.name, onDismiss = { report = false }) { reason ->
        report = false
        Safety.report("community", com.ownerUid, com.name, reason, chatId = cid)
        Toast.makeText(ctx, "Thank you. We will review it.", Toast.LENGTH_SHORT).show()
    }
    if (edit) {
        var d by remember { mutableStateOf(com.desc) }
        var r by remember { mutableStateOf(com.rules) }
        var an by remember { mutableStateOf(com.announcement) }
        var ap by remember { mutableStateOf(com.joinMode == "approval") }
        var acc by remember { mutableLongStateOf(com.accent) }
        var av by remember { mutableStateOf(com.avatarUrl) }
        var cv by remember { mutableStateOf(com.coverUrl) }
        var upl by remember { mutableStateOf(false) }
        val pickAv = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { upl = true; av = CloudChat.uploadMedia(ctx, u, false) { }?.first ?: av; upl = false } }
        val pickCv = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { upl = true; cv = CloudChat.uploadMedia(ctx, u, false) { }?.first ?: cv; upl = false } }
        AlertDialog(
            onDismissRequest = { edit = false },
            title = { Text("Edit community") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Box(Modifier.fillMaxWidth().height(90.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x33888888)).clickable { pickCv.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, contentAlignment = Alignment.Center) {
                        if (!cv.isNullOrBlank()) AsyncImage(model = cv, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Text(if (cv.isNullOrBlank()) "Tap to add a background" else "Tap to change the background", color = Color.White, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x88000000)).padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.clickable { pickAv.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { CBadge(com.name, 56, av, acc) }
                        TextButton(onClick = { pickAv.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Change picture") }
                        if (upl) Text("Uploading...", color = Color.Gray, fontSize = 12.sp)
                    }
                    Text("Colour", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0xFFFF2D87, 0xFF7B2FF7, 0xFF00E5FF, 0xFF69F0AE, 0xFFFFD740, 0xFFFF6D00, 0xFFFF5252, 0xFF448AFF).forEach { c ->
                            Box(Modifier.size(34.dp).clip(CircleShape).background(Color(c)).then(if (acc == c) Modifier.border(3.dp, Color.White, CircleShape) else Modifier).clickable { acc = c })
                        }
                    }
                    OutlinedTextField(d, { d = it.take(300) }, label = { Text("About") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    OutlinedTextField(an, { an = it.take(300) }, label = { Text("Announcement (shown at the top)") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    OutlinedTextField(r, { r = it.take(800) }, label = { Text("Rules") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text("Moderators approve new members", Modifier.weight(1f)); Switch(checked = ap, onCheckedChange = { ap = it }) }
                }
            },
            confirmButton = { TextButton(enabled = !upl, onClick = { Groups.updateInfo(cid, d, r, if (ap) "approval" else "open", an, acc, av, cv); scope.launch { kotlinx.coroutines.delay(600); c = Groups.get(cid) }; edit = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { edit = false }) { Text("Cancel") } }
        )
    }
    if (sharePick) {
        val mineVideos = vm.videos.collectAsState().value.filter { it.local && it.cloudId != null && !it.story }
        AlertDialog(
            onDismissRequest = { sharePick = false }, confirmButton = { TextButton(onClick = { sharePick = false }) { Text("Close") } },
            title = { Text("Share a video") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (mineVideos.isEmpty()) Text("You have no published videos yet. Post one first.", color = Color.Gray)
                    mineVideos.forEach { v ->
                        Text(v.caption.ifBlank { "Video" }, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().clickable {
                            sharePick = false
                            scope.launch { val ok = Groups.sharePost(cid, v.cloudId!!); Toast.makeText(ctx, if (ok) "Shared to " + com.name else "Could not share it", Toast.LENGTH_SHORT).show() }
                        }.padding(vertical = 10.dp))
                        HorizontalDivider()
                    }
                }
            }
        )
    }
}

/** The chat of a community or a group: text, photos, stickers, replies and reactions. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupChatView(cid: String, role: String, myName: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = Cloud.uid() ?: ""
    var msgs by remember { mutableStateOf<List<Groups.GMsg>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var panel by remember { mutableIntStateOf(0) }
    var reply by remember { mutableStateOf<Groups.GMsg?>(null) }
    var menu by remember { mutableStateOf<Groups.GMsg?>(null) }
    var report by remember { mutableStateOf<Groups.GMsg?>(null) }
    var up by remember { mutableStateOf(false) }
    val state = rememberLazyListState()
    val isMod = role == "owner" || role == "mod"
    DisposableEffect(cid) { val r = Groups.listenMessages(cid) { msgs = it }; onDispose { r.remove() } }
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) state.animateScrollToItem(msgs.size - 1) }
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()
    fun send(kind: String = "text", t: String = "", media: String? = null, sticker: String? = null) {
        val r = reply
        scope.launch {
            val ok = Groups.sendMessage(cid, myName, t, kind, media, sticker, r?.name, r?.let { it.text.ifBlank { "[" + it.kind + "]" } })
            if (!ok) toast("Could not send") else reply = null
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch {
            up = true
            val r = CloudChat.uploadMedia(ctx, u, false) { }
            up = false
            if (r == null) toast("Could not upload the photo") else send("photo", media = r.first)
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (msgs.isEmpty()) Text("No messages yet. Say hello!", color = Color.Gray, modifier = Modifier.padding(24.dp))
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = state, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(msgs, key = { it.id }) { m ->
                val mine = m.from == me
                Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                    if (!mine) Text("@" + m.name, fontSize = 11.sp, color = Color.Gray, modifier = Modifier.padding(start = 6.dp))
                    if (m.kind == "sticker" && m.sticker != null) {
                        val p = m.sticker.split(":")
                        Box(Modifier.combinedClickable(onClick = {}, onLongClick = { menu = m })) { AnimatedEmoji(p.getOrElse(1) { "✨" }, p.getOrNull(2)?.toIntOrNull() ?: 0, 90.dp) }
                    } else Column(
                        Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(18.dp)).then(if (mine) Modifier.background(GBRAND) else Modifier.background(Color(0x33888888)))
                            .combinedClickable(onClick = {}, onLongClick = { menu = m }).padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        val fg = if (mine) Color.White else MaterialTheme.colorScheme.onBackground
                        if (m.replyText != null) Text("↩ " + (m.replyName ?: "") + ": " + m.replyText, fontSize = 11.sp, color = fg.copy(alpha = 0.7f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (m.kind == "photo" && m.mediaUrl != null) AsyncImage(model = m.mediaUrl, contentDescription = "Photo", contentScale = ContentScale.Fit, modifier = Modifier.heightIn(max = 260.dp).clip(RoundedCornerShape(12.dp)))
                        if (m.text.isNotBlank()) Text(m.text, color = fg)
                    }
                    if (m.reactions.isNotEmpty()) Text(m.reactions.values.groupingBy { it }.eachCount().entries.joinToString("  ") { it.key + (if (it.value > 1) " " + it.value else "") }, fontSize = 12.sp)
                }
            }
        }
        if (up) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), color = Color(0xFFFF2D87))
        reply?.let { r ->
            Row(Modifier.fillMaxWidth().background(Color(0x22888888)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Replying to @" + r.name + ": " + r.text.ifBlank { "[" + r.kind + "]" }, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextButton(onClick = { reply = null }) { Text("✕") }
            }
        }
        if (panel == 1) Column(Modifier.fillMaxWidth().height(230.dp)) {
            EmojiPicker(Modifier.fillMaxWidth().weight(1f)) { text += it }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GROUP_STICKERS.forEachIndexed { i, e -> Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0x22888888)).clickable { panel = 0; send("sticker", sticker = "anim:$e:$i") }.padding(6.dp)) { AnimatedEmoji(e, i, 38.dp) } }
            }
        }
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = !up, onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Default.Image, "Photo") }
            IconButton(onClick = { panel = if (panel == 1) 0 else 1 }) { Icon(Icons.Default.EmojiEmotions, "Stickers and emoji") }
            OutlinedTextField(text, { text = it.take(1000) }, Modifier.weight(1f), placeholder = { Text("Message...") }, shape = RoundedCornerShape(24.dp), maxLines = 4)
            IconButton(enabled = text.isNotBlank(), onClick = { val t = text.trim(); text = ""; send("text", t) }) { Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = if (text.isNotBlank()) Color(0xFFFF2D87) else Color.Gray) }
        }
    }
    menu?.let { m ->
        AlertDialog(
            onDismissRequest = { menu = null }, confirmButton = { TextButton(onClick = { menu = null }) { Text("Close") } },
            title = { Text("@" + m.name) },
            text = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("❤️", "😂", "👍", "😮", "😢", "🔥").forEach { e -> Text(e, fontSize = 28.sp, modifier = Modifier.clickable { Groups.react(cid, m.id, if (m.reactions[me] == e) null else e); menu = null }) }
                    }
                    TextButton(onClick = { reply = m; menu = null }) { Text("↩  Reply") }
                    if (m.from != me) TextButton(onClick = { report = m; menu = null }) { Text("⚠️  Report this message") }
                    if (m.from == me || isMod) TextButton(onClick = { Groups.deleteMessage(cid, m.id); menu = null }) { Text("Delete", color = Color(0xFFFF6B6B)) }
                }
            }
        )
    }
    report?.let { m ->
        ReportDialog("Report @" + m.name, onDismiss = { report = null }) { reason ->
            report = null
            Safety.report("message", m.from, m.name, reason, chatId = cid, context = msgs.takeLast(6).map { "@" + it.name + ": " + it.text.ifBlank { "[" + it.kind + "]" } })
            toast("Thank you. We will review it.")
        }
    }
}

@Composable
private fun EventsTab(cid: String, isMember: Boolean, isMod: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var events by remember { mutableStateOf<List<Groups.CEvent>>(emptyList()) }
    var counts by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var mine by remember { mutableStateOf<Set<String>>(emptySet()) }
    var add by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(cid) { val r = Groups.listenEvents(cid) { events = it }; onDispose { r.remove() } }
    LaunchedEffect(events, tick) {
        counts = events.associate { it.id to Groups.goingCount(cid, it.id) }
        mine = events.filter { Groups.amGoing(cid, it.id) }.map { it.id }.toSet()
    }
    Column(Modifier.fillMaxSize()) {
        if (isMod) Button(onClick = { add = true }, modifier = Modifier.padding(12.dp)) { Text("New event") }
        if (events.isEmpty()) Text("No events yet.", color = Color.Gray, modifier = Modifier.padding(24.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(events, key = { it.id }) { e ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x22888888)).padding(14.dp)) {
                    Text(e.title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("🗓  " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(e.startsAt)), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    if (e.place.isNotBlank()) Text("📍  " + e.place, fontSize = 13.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        Text((counts[e.id] ?: 0L).toString() + " going", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        if (isMember) {
                            val going = e.id in mine
                            if (going) OutlinedButton(onClick = { scope.launch { Groups.rsvp(cid, e.id, false); tick++ } }) { Text("Going ✓") }
                            else Button(onClick = { scope.launch { Groups.rsvp(cid, e.id, true); tick++ } }) { Text("I'm going") }
                        }
                        if (isMod) TextButton(onClick = { Groups.deleteEvent(cid, e.id) }) { Text("Delete", color = Color(0xFFFF6B6B)) }
                    }
                }
            }
        }
    }
    if (add) {
        var title by remember { mutableStateOf("") }
        var place by remember { mutableStateOf("") }
        val cal = remember { java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, 1); set(java.util.Calendar.MINUTE, 0) } }
        var label by remember { mutableStateOf("Pick date and time") }
        AlertDialog(
            onDismissRequest = { add = false },
            title = { Text("New event") },
            text = {
                Column {
                    OutlinedTextField(title, { title = it.take(60) }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(place, { place = it.take(80) }, label = { Text("Place or link") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    OutlinedButton(onClick = {
                        android.app.DatePickerDialog(ctx, { _, y, m, d ->
                            cal.set(y, m, d)
                            android.app.TimePickerDialog(ctx, { _, h, min -> cal.set(java.util.Calendar.HOUR_OF_DAY, h); cal.set(java.util.Calendar.MINUTE, min); label = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(cal.time) }, 18, 0, true).show()
                        }, cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH)).show()
                    }, modifier = Modifier.padding(top = 8.dp)) { Text(label) }
                }
            },
            confirmButton = { TextButton(enabled = title.isNotBlank(), onClick = { scope.launch { Groups.createEvent(cid, title, cal.timeInMillis, place); add = false } }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { add = false }) { Text("Cancel") } }
        )
    }
}
