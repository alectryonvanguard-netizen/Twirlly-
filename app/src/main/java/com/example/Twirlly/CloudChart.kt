package com.example.twirlly

import android.os.Handler
import android.os.Looper
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Messages between friends, and videos sent from the share sheet. Saved in Firebase (chats). */
object CloudChat {
    class Chat(val id: String, val otherUid: String, val otherName: String, val lastText: String, val lastAt: Long, val lastFrom: String, val myRead: Long, val otherRead: Long)
    class Msg(val id: String, val from: String, val text: String, val postId: String?, val postUser: String, val at: Long)
    class Friend(val uid: String, val name: String, val avatar: String?)

    private fun db() = FirebaseFirestore.getInstance()
    private val _chats = MutableStateFlow<List<Chat>>(emptyList())
    val chats: StateFlow<List<Chat>> = _chats.asStateFlow()
    private val _unread = MutableStateFlow(0)
    /** Chats with something you have not read. */
    val unread: StateFlow<Int> = _unread.asStateFlow()
    private var reg: ListenerRegistration? = null
    private var regUid: String? = null
    private val avatars = HashMap<String, String?>()

    private fun ms(v: Any?): Long = (v as? Timestamp)?.toDate()?.time ?: 0L

    fun start() {
        val me = Cloud.uid() ?: return
        if (reg != null && regUid == me) return
        stop()
        regUid = me
        reg = db().collection("chats").whereArrayContains("members", me).addSnapshotListener { snap, err ->
            if (err != null || snap == null) return@addSnapshotListener
            val list = snap.documents.mapNotNull { d ->
                val members = (d.get("members") as? List<*>)?.filterIsInstance<String>() ?: return@mapNotNull null
                val other = members.firstOrNull { it != me } ?: return@mapNotNull null
                val names = d.get("names") as? Map<*, *>
                val read = d.get("readAt") as? Map<*, *>
                Chat(
                    d.id, other, (names?.get(other) as? String) ?: "user", d.getString("lastText") ?: "",
                    d.getTimestamp("lastAt")?.toDate()?.time ?: System.currentTimeMillis(), d.getString("lastFrom") ?: "",
                    ms(read?.get(me)), ms(read?.get(other))
                )
            }.sortedByDescending { it.lastAt }
            _chats.value = list
            _unread.value = list.count { it.lastFrom != me && it.lastAt > it.myRead }
        }
    }

    fun stop() { reg?.remove(); reg = null; regUid = null; _chats.value = emptyList(); _unread.value = 0 }

    fun chatId(a: String, b: String) = if (a < b) a + "_" + b else b + "_" + a

    fun markRead(chatId: String) {
        val me = Cloud.uid() ?: return
        try { db().collection("chats").document(chatId).update("readAt.$me", FieldValue.serverTimestamp()) } catch (_: Exception) {}
    }

    fun listen(chatId: String, onMsgs: (List<Msg>) -> Unit): ListenerRegistration =
        db().collection("chats").document(chatId).collection("messages").orderBy("createdAt").limitToLast(150)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                onMsgs(snap.documents.map { d ->
                    Msg(d.id, d.getString("from") ?: "", d.getString("text") ?: "", d.getString("postId"), d.getString("postUser") ?: "",
                        d.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis())
                })
            }

    /** Sends a text, or a video from the share sheet (post = cloud id, author name, caption). */
    suspend fun send(otherUid: String, otherName: String, myName: String, text: String, post: Triple<String, String, String>? = null): Boolean {
        val me = Cloud.uid() ?: return false
        if (me == otherUid || (text.isBlank() && post == null)) return false
        return try {
            val id = chatId(me, otherUid)
            val a = if (me < otherUid) me else otherUid
            val b = if (me < otherUid) otherUid else me
            val chat = db().collection("chats").document(id)
            val msg = chat.collection("messages").document()
            val preview = if (post != null) "🎬 Video from @" + post.second else text.take(80)
            val bt = db().batch()
            bt.set(
                chat,
                mapOf(
                    "members" to listOf(a, b), "names" to mapOf(me to myName, otherUid to otherName),
                    "lastText" to preview, "lastAt" to FieldValue.serverTimestamp(), "lastFrom" to me,
                    "readAt" to mapOf(me to FieldValue.serverTimestamp())
                ),
                SetOptions.merge()
            )
            val m = hashMapOf<String, Any>("from" to me, "text" to text.take(1000), "createdAt" to FieldValue.serverTimestamp())
            if (post != null) { m["postId"] = post.first; m["postUser"] = post.second; m["postCaption"] = post.third.take(100) }
            bt.set(msg, m)
            bt.commit().await()
            true
        } catch (e: Exception) { false }
    }

    private suspend fun friendOf(uid: String): Friend? = try {
        val d = db().collection("users").document(uid).get().await()
        if (d.exists()) Friend(uid, d.getString("username") ?: "user", d.getString("avatarUrl")) else null
    } catch (e: Exception) { null }

    suspend fun avatarOf(uid: String): String? {
        if (avatars.containsKey(uid)) return avatars[uid]
        val a = friendOf(uid)?.avatar
        avatars[uid] = a
        return a
    }

    /** People you follow. */
    suspend fun friends(): List<Friend> {
        val me = Cloud.uid() ?: return emptyList()
        return try {
            db().collection("follows").whereEqualTo("follower", me).limit(40).get().await().documents
                .mapNotNull { it.getString("following") }.mapNotNull { friendOf(it) }
        } catch (e: Exception) { emptyList() }
    }

    suspend fun search(prefix: String): List<Friend> {
        val me = Cloud.uid() ?: return emptyList()
        return try {
            db().collection("usernames").orderBy(FieldPath.documentId()).startAt(prefix).endAt(prefix + "\uf8ff").limit(8).get().await().documents
                .mapNotNull { it.getString("uid") }.filter { it != me }.mapNotNull { friendOf(it) }
        } catch (e: Exception) { emptyList() }
    }
}

/** Sends the video you are watching to a friend. It shows in their inbox and opens from there. */
fun sendVideoTo(vm: AppViewModel, v: Video, f: CloudChat.Friend, done: (Boolean, String) -> Unit) {
    val main = Handler(Looper.getMainLooper())
    val cid = v.cloudId
    if (cid == null) { done(false, "Only posts shared online can be sent."); return }
    CoroutineScope(Dispatchers.IO).launch {
        val ok = CloudChat.send(f.uid, f.name, vm.profile.value.name, "", Triple(cid, v.user, v.caption))
        main.post { done(ok, if (ok) "Sent to @" + f.name else "Could not send. Check your connection.") }
    }
}
