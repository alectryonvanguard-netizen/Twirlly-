package com.example.twirlly

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import io.ktor.server.response.respond

/** Blocking, muting, who can message you, and reports. Saved in your account, so it follows you to a new phone. */
object Safety {
    class Blocked(val uid: String, val name: String)

    private fun db() = FirebaseFirestore.getInstance()
    private val _blocked = MutableStateFlow<List<Blocked>>(emptyList())
    private val _muted = MutableStateFlow<Set<String>>(emptySet())
    val blocked: StateFlow<List<Blocked>> = _blocked.asStateFlow()
    /** Chats whose notifications you muted. */
    val muted: StateFlow<Set<String>> = _muted.asStateFlow()
    val blockedUids: Set<String> get() = _blocked.value.map { it.uid }.toSet()
    private val regs = ArrayList<ListenerRegistration>()
    private var regUid: String? = null

    fun start() {
        val me = Cloud.uid() ?: return
        if (regUid == me) return
        stop()
        regUid = me
        regs.add(db().collection("users").document(me).collection("blocked").addSnapshotListener { s, e ->
            if (e == null && s != null) _blocked.value = s.documents.map { Blocked(it.id, it.getString("name") ?: "user") }
        })
        regs.add(db().collection("users").document(me).collection("muted").addSnapshotListener { s, e ->
            if (e == null && s != null) _muted.value = s.documents.map { it.id }.toSet()
        })
    }

    fun stop() { regs.forEach { it.remove() }; regs.clear(); regUid = null; _blocked.value = emptyList(); _muted.value = emptySet() }

    fun block(uid: String, name: String) {
        val me = Cloud.uid() ?: return
        try { db().collection("users").document(me).collection("blocked").document(uid).set(mapOf("name" to name, "at" to FieldValue.serverTimestamp())) } catch (_: Exception) {}
    }

    fun unblock(uid: String) {
        val me = Cloud.uid() ?: return
        try { db().collection("users").document(me).collection("blocked").document(uid).delete() } catch (_: Exception) {}
    }

    fun mute(chatId: String, on: Boolean) {
        val me = Cloud.uid() ?: return
        val ref = db().collection("users").document(me).collection("muted").document(chatId)
        try { if (on) ref.set(mapOf("at" to FieldValue.serverTimestamp())) else ref.delete() } catch (_: Exception) {}
    }

    /** "everyone", "following" (only people you follow) or "nobody". */
    suspend fun dmWho(): String {
        val me = Cloud.uid() ?: return "everyone"
        return try { db().collection("users").document(me).collection("safety").document("dm").get().await().getString("who") ?: "everyone" } catch (e: Exception) { "everyone" }
    }

    fun setDmWho(who: String) {
        val me = Cloud.uid() ?: return
        try { db().collection("users").document(me).collection("safety").document("dm").set(mapOf("who" to who)) } catch (_: Exception) {}
    }

    /** Sends a report. For a chat, the last few messages go with it so the team can see what happened. */
    fun report(kind: String, targetUid: String, targetName: String, reason: String, chatId: String? = null, postId: String? = null, context: List<String> = emptyList()) {
        val me = Cloud.uid() ?: return
        val d = hashMapOf<String, Any>(
            "reporter" to me, "kind" to kind, "targetUid" to targetUid, "targetName" to targetName, "reason" to reason,
            "context" to context.take(6).map { it.take(300) }, "status" to "open", "at" to FieldValue.serverTimestamp()
        )
        if (chatId != null) d["chatId"] = chatId
        if (postId != null) d["postId"] = postId
        try { db().collection("reports").add(d) } catch (_: Exception) {}
    }
}

@Composable
fun ReportDialog(title: String, onDismiss: () -> Unit, onSend: (String) -> Unit) {
    val reasons = listOf("Spam", "Harassment or bullying", "Nudity or sexual content", "Violence or threats", "Scam or fraud", "Child safety concern", "Something else")
    var sel by remember { mutableIntStateOf(-1) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text("The last messages of this chat are sent with the report so we can review what happened.", fontSize = 12.sp, color = Color.Gray)
                Spacer(Modifier.height(8.dp))
                reasons.forEachIndexed { i, r ->
                    Row(Modifier.fillMaxWidth().clickable { sel = i }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = sel == i, onClick = { sel = i })
                        Text(r)
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = sel >= 0, onClick = { onSend(reasons[sel]) }) { Text("Send report") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** People who are not your friends yet and wrote to you. You choose: accept, decline or block. */
@Composable
fun RequestsScreen(requests: List<CloudChat.Chat>, onBack: () -> Unit, onOpenChat: (CloudChat.Chat) -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Message requests", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
        Text("They cannot see if you read it. Accepting moves the chat to your messages.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        if (requests.isEmpty()) Text("No requests.", color = Color.Gray, modifier = Modifier.padding(24.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(requests, key = { it.id }) { c ->
                var av by remember(c.otherUid) { mutableStateOf<String?>(null) }
                LaunchedEffect(c.otherUid) { av = CloudChat.avatarOf(c.otherUid) }
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onOpenChat(c) }) {
                        Avatar(av, c.otherName, 46.dp)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("@" + c.otherName, fontWeight = FontWeight.Bold)
                            Text(c.lastText, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.Gray, fontSize = 13.sp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = { CloudChat.respond(c.id, true); onOpenChat(c) }) { Text("Accept") }
                        OutlinedButton(onClick = { CloudChat.respond(c.id, false) }) { Text("Decline") }
                        TextButton(onClick = { Safety.block(c.otherUid, c.otherName); CloudChat.respond(c.id, false) }) { Text("Block", color = Color(0xFFFF6B6B)) }
                    }
                }
            }
        }
    }
}
