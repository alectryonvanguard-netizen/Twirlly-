package com.example.twirlly

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** What the server knows about a post besides the video: AI label, activities, remix settings. Cached while the app runs. */
object PostMeta {
    class Meta(val ai: Boolean, val actCount: Int, val remixMode: String, val remixOf: String?, val remixOfUser: String?, val duetOf: String? = null, val duetUser: String? = null, val duetLayout: String = "side")
    private val cache = HashMap<String, Meta>()
    suspend fun get(cid: String): Meta {
        cache[cid]?.let { return it }
        val m = try {
            val d = FirebaseFirestore.getInstance().collection("posts").document(cid).get().await()
            val ro = d.get("remixOf") as? Map<*, *>
            val du = d.get("duetOf") as? Map<*, *>
            Meta(d.getBoolean("ai") == true, (d.getLong("actCount") ?: 0L).toInt(), d.getString("remixMode") ?: "approval", ro?.get("postId") as? String, ro?.get("username") as? String,
                du?.get("postId") as? String, du?.get("username") as? String, (du?.get("layout") as? String) ?: "side")
        } catch (e: Exception) { return Meta(false, 0, "approval", null, null) }
        cache[cid] = m
        return m
    }
    fun refresh(cid: String) { cache.remove(cid) }
}

/** Votes, ideas, challenges, predictions, decisions and remixes. Every rule (one vote each, deadlines, approvals) is enforced by Firestore rules. */
object Interact {
    class Act(val id: String, val type: String, val title: String, val options: List<String>, val deadline: Long, val open: Boolean, val result: Int)
    class Sug(val id: String, val uid: String, val username: String, val text: String, val status: String)
    class Sub(val id: String, val uid: String, val username: String, val postId: String, val status: String)
    class Rmx(val id: String, val uid: String, val username: String, val status: String, val kind: String = "remix")

    private fun db() = FirebaseFirestore.getInstance()
    private fun me() = Cloud.uid()
    private fun acts(pid: String) = db().collection("posts").document(pid).collection("activities")

    fun isOpen(a: Act): Boolean = a.open && (a.deadline == 0L || a.deadline > System.currentTimeMillis())

    fun listenActs(pid: String, on: (List<Act>) -> Unit): ListenerRegistration = acts(pid).orderBy("at").addSnapshotListener { s, e ->
        if (e != null || s == null) return@addSnapshotListener
        on(s.documents.map { d ->
            Act(d.id, d.getString("type") ?: "poll", d.getString("title") ?: "", (d.get("options") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                d.getLong("deadline") ?: 0L, d.getBoolean("open") != false, (d.getLong("result") ?: -1L).toInt())
        })
    }

    suspend fun createAct(pid: String, type: String, title: String, options: List<String>, deadline: Long): Boolean {
        val m = me() ?: return false
        return try {
            acts(pid).add(hashMapOf("type" to type, "title" to title.trim().take(120), "options" to options.map { it.trim().take(40) }, "deadline" to deadline, "open" to true, "by" to m, "at" to FieldValue.serverTimestamp())).await()
            syncCount(pid)
            true
        } catch (e: Exception) { false }
    }

    private suspend fun syncCount(pid: String) {
        try {
            val n = acts(pid).count().get(AggregateSource.SERVER).await().count
            db().collection("posts").document(pid).update("actCount", n).await()
            PostMeta.refresh(pid)
        } catch (_: Exception) {}
    }

    fun setOpen(pid: String, aid: String, open: Boolean) { try { acts(pid).document(aid).update("open", open) } catch (_: Exception) {} }
    fun setResult(pid: String, aid: String, idx: Int) { try { acts(pid).document(aid).update("result", idx) } catch (_: Exception) {} }
    suspend fun deleteAct(pid: String, aid: String) { try { acts(pid).document(aid).delete().await(); syncCount(pid) } catch (_: Exception) {} }

    suspend fun counts(pid: String, aid: String, n: Int): List<Long> = try {
        (0 until n).map { i -> acts(pid).document(aid).collection("votes").whereEqualTo("choice", i.toLong()).count().get(AggregateSource.SERVER).await().count }
    } catch (e: Exception) { List(n) { 0L } }

    suspend fun myVote(pid: String, aid: String): Int? {
        val m = me() ?: return null
        return try { acts(pid).document(aid).collection("votes").document(m).get().await().getLong("choice")?.toInt() } catch (e: Exception) { null }
    }

    suspend fun vote(pid: String, aid: String, choice: Int): Boolean {
        val m = me() ?: return false
        return try { acts(pid).document(aid).collection("votes").document(m).set(hashMapOf("choice" to choice.toLong(), "at" to FieldValue.serverTimestamp())).await(); true } catch (e: Exception) { false }
    }

    // ideas
    fun listenSuggestions(pid: String, aid: String, owner: Boolean, on: (List<Sug>) -> Unit): ListenerRegistration {
        val c = acts(pid).document(aid).collection("suggestions")
        val q = if (owner) c.limit(100) else c.whereIn("status", listOf("approved", "chosen")).limit(100)
        return q.addSnapshotListener { s, e ->
            if (e != null || s == null) return@addSnapshotListener
            on(s.documents.map { Sug(it.id, it.getString("uid") ?: "", it.getString("username") ?: "", it.getString("text") ?: "", it.getString("status") ?: "pending") })
        }
    }

    /** Each person can send up to 3 ideas per activity. Returns false when the limit is reached or it failed. */
    suspend fun suggest(pid: String, aid: String, username: String, text: String): Boolean {
        val m = me() ?: return false
        val c = acts(pid).document(aid).collection("suggestions")
        return try {
            for (i in 1..3) {
                val ref = c.document(m + "_" + i)
                if (!ref.get().await().exists()) {
                    ref.set(hashMapOf("uid" to m, "username" to username, "text" to text.trim().take(200), "status" to "pending", "at" to FieldValue.serverTimestamp())).await()
                    return true
                }
            }
            false
        } catch (e: Exception) { false }
    }

    fun moderateSug(pid: String, aid: String, sid: String, status: String) { try { acts(pid).document(aid).collection("suggestions").document(sid).update("status", status) } catch (_: Exception) {} }

    // challenge entries
    fun listenSubs(pid: String, aid: String, owner: Boolean, on: (List<Sub>) -> Unit): ListenerRegistration {
        val c = acts(pid).document(aid).collection("entries")
        val q = if (owner) c.limit(100) else c.whereEqualTo("status", "approved").limit(100)
        return q.addSnapshotListener { s, e ->
            if (e != null || s == null) return@addSnapshotListener
            on(s.documents.map { Sub(it.id, it.getString("uid") ?: "", it.getString("username") ?: "", it.getString("postId") ?: "", it.getString("status") ?: "pending") })
        }
    }

    suspend fun submit(pid: String, aid: String, username: String, postId: String): Boolean {
        val m = me() ?: return false
        return try {
            acts(pid).document(aid).collection("entries").document(m).set(hashMapOf("uid" to m, "username" to username, "postId" to postId, "status" to "pending", "at" to FieldValue.serverTimestamp())).await(); true
        } catch (e: Exception) { false }
    }

    fun moderateSub(pid: String, aid: String, id: String, status: String) { try { acts(pid).document(aid).collection("entries").document(id).update("status", status) } catch (_: Exception) {} }

    // remixes
    fun listenRemixes(pid: String, owner: Boolean, on: (List<Rmx>) -> Unit): ListenerRegistration {
        val c = db().collection("posts").document(pid).collection("remixes")
        val q = if (owner) c.limit(100) else c.whereEqualTo("status", "approved").limit(100)
        return q.addSnapshotListener { s, e ->
            if (e != null || s == null) return@addSnapshotListener
            on(s.documents.map { Rmx(it.id, it.getString("uid") ?: "", it.getString("username") ?: "", it.getString("status") ?: "pending", it.getString("kind") ?: "remix") })
        }
    }

    /** Marks one of your own posts as a remix of another post. The creator of the original decides if it is shown there. */
    suspend fun linkRemix(origPid: String, origUid: String, origUser: String, myPostId: String, myUser: String, mode: String): Boolean {
        val m = me() ?: return false
        return try {
            val bt = db().batch()
            bt.update(db().collection("posts").document(myPostId), "remixOf", mapOf("postId" to origPid, "uid" to origUid, "username" to origUser))
            bt.set(db().collection("posts").document(origPid).collection("remixes").document(myPostId),
                hashMapOf("uid" to m, "username" to myUser, "status" to (if (mode == "open") "approved" else "pending"), "at" to FieldValue.serverTimestamp()))
            bt.commit().await()
            PostMeta.refresh(myPostId)
            true
        } catch (e: Exception) { false }
    }

    /** Marks one of your own posts as a duet with another post: the original plays next to yours. */
    suspend fun linkDuet(origPid: String, origUid: String, origUser: String, myPostId: String, myUser: String, layout: String, mode: String): Boolean {
        val m = me() ?: return false
        return try {
            val bt = db().batch()
            bt.update(db().collection("posts").document(myPostId), "duetOf", mapOf("postId" to origPid, "uid" to origUid, "username" to origUser, "layout" to layout))
            bt.set(db().collection("posts").document(origPid).collection("remixes").document(myPostId),
                hashMapOf("uid" to m, "username" to myUser, "status" to (if (mode == "open") "approved" else "pending"), "kind" to "duet", "at" to FieldValue.serverTimestamp()))
            bt.commit().await()
            PostMeta.refresh(myPostId)
            true
        } catch (e: Exception) { false }
    }

    fun moderateRemix(pid: String, rid: String, status: String) { try { db().collection("posts").document(pid).collection("remixes").document(rid).update("status", status) } catch (_: Exception) {} }
    fun setRemixMode(pid: String, mode: String) { try { db().collection("posts").document(pid).update("remixMode", mode); PostMeta.refresh(pid) } catch (_: Exception) {} }
}

private val TYPES = listOf("poll" to "🗳 Vote", "suggest" to "💡 Ideas", "challenge" to "🏁 Challenge", "predict" to "🔮 Prediction", "decide" to "🧭 Decision")
private val ACCENT = Brush.horizontalGradient(listOf(Color(0xFFFF2D87), Color(0xFF7B2FF7)))

private fun leftText(a: Interact.Act): String {
    if (!a.open) return "Closed"
    if (a.deadline == 0L) return "Open"
    val s = (a.deadline - System.currentTimeMillis()) / 1000
    return when { s <= 0 -> "Closed"; s < 3600 -> "Ends in " + (s / 60 + 1) + " min"; s < 86400 -> "Ends in " + (s / 3600) + " h"; else -> "Ends in " + (s / 86400) + " d" }
}

/**
 * Under a post: join the activities the creator added, remix the post, and (for the creator) add and manage them.
 * Where it is added: the "Join" button on the right side of every published post (FeedScreen.kt).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InteractiveSheet(v: Video, vm: AppViewModel, onOpenPost: (String) -> Unit, onDismiss: () -> Unit) {
    val pid = v.cloudId
    if (pid == null) { LaunchedEffect(Unit) { onDismiss() }; return }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile by vm.profile.collectAsState()
    val myVideos by vm.videos.collectAsState()
    val owner = v.local || (v.uid != null && v.uid == Cloud.uid())
    val ownerUid = if (v.local) (Cloud.uid() ?: "") else (v.uid ?: "")
    var acts by remember { mutableStateOf<List<Interact.Act>>(emptyList()) }
    var remixes by remember { mutableStateOf<List<Interact.Rmx>>(emptyList()) }
    var meta by remember { mutableStateOf<PostMeta.Meta?>(null) }
    var addOpen by remember { mutableStateOf(false) }
    var pickRemix by remember { mutableStateOf(false) }
    var pickDuet by remember { mutableStateOf(false) }
    var duetLayout by remember { mutableStateOf("side") }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(pid, tick) { PostMeta.refresh(pid); meta = PostMeta.get(pid) }
    DisposableEffect(pid) { val r = Interact.listenActs(pid) { acts = it }; onDispose { r.remove() } }
    DisposableEffect(pid, owner) { val r = Interact.listenRemixes(pid, owner) { remixes = it }; onDispose { r.remove() } }
    val mode = meta?.remixMode ?: "approval"
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF14141C)) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text("Don't just watch. Participate.", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            Text("by @" + v.user, color = Color.Gray, fontSize = 12.sp)
            meta?.remixOf?.let { o -> Text("🔁 Remix of @" + (meta?.remixOfUser ?: ""), color = Color(0xFF7FD6FF), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp).clickable { onOpenPost(o) }) }

            if (acts.isEmpty()) Text(if (owner) "No activities yet. Add a vote, ideas, a challenge, a prediction or a decision." else "The creator has not added activities to this post.", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(vertical = 10.dp))
            acts.forEach { a -> ActivityCard(pid, a, owner, profile.name, myVideos, onOpenPost) }
            if (owner) Button(onClick = { addOpen = true }, modifier = Modifier.padding(top = 8.dp)) { Text("+ Add an activity") }

            // remix
            Text("Remix", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 20.dp))
            if (owner) {
                Text("Who can remix or duet this post", color = Color.Gray, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("off" to "Nobody", "approval" to "Ask me first", "open" to "Anyone").forEach { (k, n) -> FilterChip(selected = mode == k, onClick = { Interact.setRemixMode(pid, k); tick++ }, label = { Text(n) }) }
                }
            } else if (mode != "off") {
                Button(onClick = { pickRemix = true }) { Text("🔁  Add my video as a remix") }
                Text(if (mode == "open") "Your remix shows here right away." else "Your remix shows here after the creator approves it.", color = Color.Gray, fontSize = 12.sp)
            } else Text("The creator turned remixes off for this post.", color = Color.Gray, fontSize = 13.sp)
            if (v.project != null && (owner || mode != "off")) Button(onClick = {
                if (RemixBridge.start(ctx, vm, v, pid, ownerUid, mode)) { toast("Remix started. Your editor opens with this edit."); onDismiss() } else toast("Could not start the remix")
            }, modifier = Modifier.padding(top = 6.dp)) { Text("✂️  Remix this edit") }
            if (!owner && mode != "off") Button(onClick = { pickDuet = true }, modifier = Modifier.padding(top = 6.dp)) { Text("🎭  Duet this video") }
            val approved = remixes.filter { it.status == "approved" }
            if (approved.isNotEmpty()) {
                Text("Contributors", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    approved.forEach { r -> Text((if (r.kind == "duet") "🎭 @" else "🔁 @") + r.username, color = Color.White, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x337B2FF7)).clickable { onOpenPost(r.id) }.padding(horizontal = 12.dp, vertical = 6.dp)) }
                }
            }
            if (owner) remixes.filter { it.status == "pending" }.forEach { r ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("@" + r.username + (if (r.kind == "duet") " wants to duet" else " wants to remix"), color = Color.White, modifier = Modifier.weight(1f).clickable { onOpenPost(r.id) })
                    TextButton(onClick = { Interact.moderateRemix(pid, r.id, "approved") }) { Text("Approve") }
                    TextButton(onClick = { Interact.moderateRemix(pid, r.id, "rejected") }) { Text("Reject", color = Color(0xFFFF6B6B)) }
                }
            }
        }
    }
    if (addOpen) AddActivityDialog(onDismiss = { addOpen = false }) { type, title, opts, deadline ->
        addOpen = false
        scope.launch { val ok = Interact.createAct(pid, type, title, opts, deadline); toast(if (ok) "Added" else "Could not add it"); tick++ }
    }
    if (pickDuet) {
        val mine = myVideos.filter { it.local && it.cloudId != null && !it.story && it.cloudId != pid }
        AlertDialog(
            onDismissRequest = { pickDuet = false }, confirmButton = { TextButton(onClick = { pickDuet = false }) { Text("Close") } },
            title = { Text("Duet with @" + v.user) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Layout", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = duetLayout == "side", onClick = { duetLayout = "side" }, label = { Text("Side by side") })
                        FilterChip(selected = duetLayout == "pip", onClick = { duetLayout = "pip" }, label = { Text("Small window") })
                    }
                    Text("Post your video first, then pick it here.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
                    if (mine.isEmpty()) Text("You have no posted videos yet.", color = Color.Gray)
                    mine.forEach { m ->
                        Text(m.caption.ifBlank { "Video" }, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().clickable {
                            pickDuet = false
                            scope.launch { val ok = Interact.linkDuet(pid, ownerUid, v.user, m.cloudId!!, profile.name, duetLayout, mode); toast(if (ok) "Duet added" else "Could not add it. A post can only be linked once."); tick++ }
                        }.padding(vertical = 10.dp))
                        HorizontalDivider()
                    }
                }
            }
        )
    }
    if (pickRemix) {
        val mine = myVideos.filter { it.local && it.cloudId != null && !it.story && it.cloudId != pid }
        AlertDialog(
            onDismissRequest = { pickRemix = false }, confirmButton = { TextButton(onClick = { pickRemix = false }) { Text("Close") } },
            title = { Text("Pick your remix") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (mine.isEmpty()) Text("Post your remix first, then come back and pick it.", color = Color.Gray)
                    mine.forEach { m ->
                        Text(m.caption.ifBlank { "Video" }, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().clickable {
                            pickRemix = false
                            scope.launch { val ok = Interact.linkRemix(pid, ownerUid, v.user, m.cloudId!!, profile.name, mode); toast(if (ok) "Remix added" else "Could not add it. You can only link a post once."); tick++ }
                        }.padding(vertical = 10.dp))
                        HorizontalDivider()
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivityCard(pid: String, a: Interact.Act, owner: Boolean, myName: String, myVideos: List<Video>, onOpenPost: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val open = Interact.isOpen(a)
    var counts by remember(a.id) { mutableStateOf<List<Long>>(emptyList()) }
    var mine by remember(a.id) { mutableStateOf<Int?>(null) }
    var tick by remember(a.id) { mutableIntStateOf(0) }
    var sugs by remember(a.id) { mutableStateOf<List<Interact.Sug>>(emptyList()) }
    var subs by remember(a.id) { mutableStateOf<List<Interact.Sub>>(emptyList()) }
    var idea by remember(a.id) { mutableStateOf("") }
    var pick by remember(a.id) { mutableStateOf(false) }
    val isVote = a.type == "poll" || a.type == "predict" || a.type == "decide"
    LaunchedEffect(a.id, tick) { if (isVote) { mine = Interact.myVote(pid, a.id); counts = Interact.counts(pid, a.id, a.options.size) } }
    DisposableEffect(a.id, owner) {
        val r = when (a.type) {
            "suggest" -> Interact.listenSuggestions(pid, a.id, owner) { sugs = it }
            "challenge" -> Interact.listenSubs(pid, a.id, owner) { subs = it }
            else -> null
        }
        onDispose { r?.remove() }
    }
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()
    val label = TYPES.firstOrNull { it.first == a.type }?.second ?: "Activity"
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x1AFFFFFF)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Color(0xFF7FD6FF), fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(leftText(a), color = if (open) Color(0xFF69F0AE) else Color.Gray, fontSize = 12.sp)
        }
        Text(a.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
        if (isVote) {
            val total = counts.sum().coerceAtLeast(1)
            val showBars = mine != null || !open || owner
            a.options.forEachIndexed { i, o ->
                val n = counts.getOrElse(i) { 0L }
                val winner = a.type == "decide" && !open && n == (counts.maxOrNull() ?: 0L) && n > 0
                Box(
                    Modifier.padding(top = 6.dp).fillMaxWidth().height(40.dp).clip(RoundedCornerShape(50)).background(Color(0x22FFFFFF))
                        .clickable(enabled = open && mine == null) {
                            scope.launch { if (Interact.vote(pid, a.id, i)) { tick++ } else toast("Could not save your vote") }
                        }
                ) {
                    if (showBars) Box(Modifier.fillMaxHeight().fillMaxWidth((n.toFloat() / total).coerceIn(0.02f, 1f)).background(ACCENT))
                    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((if (mine == i) "✓ " else "") + (if (a.type == "predict" && a.result == i) "✔ " else "") + (if (winner) "🏆 " else "") + o, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (showBars) Text((n * 100 / total).toString() + "%  ·  " + n, color = Color.White, fontSize = 12.sp)
                    }
                }
            }
            if (a.type == "predict" && a.result >= 0) Text("The answer was: " + a.options.getOrElse(a.result) { "" }, color = Color(0xFF69F0AE), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            if (mine == null && open) Text("One vote each. You cannot change it.", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            if (owner && a.type == "predict") {
                Text("Set the real answer", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { a.options.forEachIndexed { i, o -> FilterChip(selected = a.result == i, onClick = { Interact.setResult(pid, a.id, i) }, label = { Text(o) }) } }
            }
        }
        if (a.type == "suggest") {
            sugs.filter { it.status == "approved" || it.status == "chosen" }.forEach { s ->
                Text((if (s.status == "chosen") "⭐ " else "💡 ") + s.text + "  — @" + s.username, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            }
            if (open && !owner) {
                OutlinedTextField(idea, { idea = it.take(200) }, placeholder = { Text("Your idea") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(16.dp))
                Button(enabled = idea.isNotBlank(), onClick = {
                    val t = idea; idea = ""
                    scope.launch { toast(if (Interact.suggest(pid, a.id, myName, t)) "Sent. The creator will review it." else "You can send up to 3 ideas.") }
                }, modifier = Modifier.padding(top = 6.dp)) { Text("Send idea") }
            }
            if (owner) sugs.filter { it.status == "pending" || it.status == "approved" }.forEach { s ->
                Column(Modifier.padding(top = 8.dp)) {
                    Text("@" + s.username + ": " + s.text + (if (s.status == "approved") "  (shown)" else "  (new)"), color = Color.White, fontSize = 13.sp)
                    Row {
                        if (s.status == "pending") TextButton(onClick = { Interact.moderateSug(pid, a.id, s.id, "approved") }) { Text("Approve") }
                        TextButton(onClick = { Interact.moderateSug(pid, a.id, s.id, "chosen") }) { Text("⭐ Choose") }
                        TextButton(onClick = { Interact.moderateSug(pid, a.id, s.id, "rejected") }) { Text("Reject", color = Color(0xFFFF6B6B)) }
                    }
                }
            }
        }
        if (a.type == "challenge") {
            subs.filter { it.status == "approved" }.forEach { s ->
                Text("🏁 @" + s.username + " — watch", color = Color(0xFF7FD6FF), fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp).clickable { onOpenPost(s.postId) })
            }
            if (open && !owner) Button(onClick = { pick = true }, modifier = Modifier.padding(top = 8.dp)) { Text("Submit my video") }
            if (owner) subs.filter { it.status == "pending" }.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    Text("@" + s.username + " sent a video", color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f).clickable { onOpenPost(s.postId) })
                    TextButton(onClick = { Interact.moderateSub(pid, a.id, s.id, "approved") }) { Text("Approve") }
                    TextButton(onClick = { Interact.moderateSub(pid, a.id, s.id, "rejected") }) { Text("Reject", color = Color(0xFFFF6B6B)) }
                }
            }
        }
        if (owner) Row(Modifier.padding(top = 8.dp)) {
            TextButton(onClick = { Interact.setOpen(pid, a.id, !a.open) }) { Text(if (a.open) "Close" else "Reopen") }
            TextButton(onClick = { scope.launch { Interact.deleteAct(pid, a.id) } }) { Text("Delete", color = Color(0xFFFF6B6B)) }
        }
    }
    if (pick) {
        val list = myVideos.filter { it.local && it.cloudId != null && !it.story && it.cloudId != pid }
        AlertDialog(
            onDismissRequest = { pick = false }, confirmButton = { TextButton(onClick = { pick = false }) { Text("Close") } },
            title = { Text("Pick your video") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (list.isEmpty()) Text("Post your video first, then come back.", color = Color.Gray)
                    list.forEach { m ->
                        Text(m.caption.ifBlank { "Video" }, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().clickable {
                            pick = false
                            scope.launch { toast(if (Interact.submit(pid, a.id, myName, m.cloudId!!)) "Sent. The creator will review it." else "Could not send it") }
                        }.padding(vertical = 10.dp))
                        HorizontalDivider()
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddActivityDialog(onDismiss: () -> Unit, onCreate: (String, String, List<String>, Long) -> Unit) {
    var type by remember { mutableStateOf("poll") }
    var title by remember { mutableStateOf("") }
    val opts = remember { mutableStateListOf("", "") }
    var days by remember { mutableStateOf(1) }       // 0 = no deadline, -1 = one hour
    val needsOptions = type == "poll" || type == "predict" || type == "decide"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add an activity") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { TYPES.forEach { (k, n) -> FilterChip(selected = type == k, onClick = { type = k }, label = { Text(n) }) } }
                OutlinedTextField(
                    title, { title = it.take(120) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    label = { Text(when (type) { "suggest" -> "What ideas do you want?"; "challenge" -> "What should people make?"; "predict" -> "What will happen?"; "decide" -> "What should I do next?"; else -> "Your question" }) }
                )
                if (needsOptions) {
                    opts.forEachIndexed { i, o -> OutlinedTextField(o, { opts[i] = it.take(40) }, label = { Text("Option " + (i + 1)) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) }
                    if (opts.size < 6) TextButton(onClick = { opts.add("") }) { Text("+ Option") }
                }
                Text("Ends", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(-1 to "1 hour", 1 to "1 day", 3 to "3 days", 7 to "7 days", 0 to "No end").forEach { (k, n) -> FilterChip(selected = days == k, onClick = { days = k }, label = { Text(n) }) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && (!needsOptions || opts.count { it.isNotBlank() } >= 2), onClick = {
                val end = when (days) { 0 -> 0L; -1 -> System.currentTimeMillis() + 3_600_000L; else -> System.currentTimeMillis() + days * 86_400_000L }
                onCreate(type, title, if (needsOptions) opts.filter { it.isNotBlank() } else emptyList(), end)
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
