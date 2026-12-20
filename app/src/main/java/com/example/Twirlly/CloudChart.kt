package com.example.twirlly

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.os.Handler
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import java.io.ByteArrayOutputStream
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
    class Chat(val id: String, val otherUid: String, val otherName: String, val lastText: String, val lastAt: Long, val lastFrom: String, val myRead: Long, val otherRead: Long, val themeUrl: String? = null, val status: String = "accepted", val requestedBy: String = "")
    class Msg(
        val id: String, val from: String, val text: String, val postId: String?, val postUser: String, val at: Long,
        val kind: String = "text", val mediaUrl: String? = null, val thumbUrl: String? = null, val sticker: String? = null,
        val reactions: Map<String, String> = emptyMap(), val fileName: String? = null, val fileSize: Long = 0L, val durationMs: Long = 0L,
        val replyName: String? = null, val replyText: String? = null
    )
    class Friend(val uid: String, val name: String, val avatar: String?, val mutual: Boolean = false)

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
                    ms(read?.get(me)), ms(read?.get(other)), ((d.get("theme") as? Map<*, *>)?.get("url") as? String),
                    status = d.getString("status") ?: "accepted", requestedBy = d.getString("requestedBy") ?: ""
                )
            }.sortedByDescending { it.lastAt }
            _chats.value = list
            _unread.value = list.count { it.lastFrom != me && it.lastAt > it.myRead && it.status != "declined" && (it.status != "request" || it.requestedBy == me) }
        }
    }

    fun stop() { reg?.remove(); reg = null; regUid = null; _chats.value = emptyList(); _unread.value = 0 }

    /** The reason the last send failed, to show to the person. */
    @Volatile var lastError: String = ""

    /** Accept or decline a message request. Only the person who received it can do this. */
    fun respond(chatId: String, accept: Boolean) {
        try { db().collection("chats").document(chatId).update("status", if (accept) "accepted" else "declined") } catch (_: Exception) {}
    }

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
                    val rx = (d.get("reactions") as? Map<*, *>)?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }?.toMap() ?: emptyMap()
                    Msg(d.id, d.getString("from") ?: "", d.getString("text") ?: "", d.getString("postId"), d.getString("postUser") ?: "",
                        d.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis(),
                        d.getString("kind") ?: "text", d.getString("mediaUrl"), d.getString("thumbUrl"), d.getString("sticker"), rx, d.getString("fileName"), d.getLong("fileSize") ?: 0L, d.getLong("durationMs") ?: 0L,
                        (d.get("replyTo") as? Map<*, *>)?.get("name") as? String, (d.get("replyTo") as? Map<*, *>)?.get("text") as? String)
                })
            }

    /** Sends a text, or a video from the share sheet (post = cloud id, author name, caption). */
    suspend fun send(
        otherUid: String, otherName: String, myName: String, text: String, post: Triple<String, String, String>? = null,
        kind: String = "text", mediaUrl: String? = null, thumbUrl: String? = null, sticker: String? = null,
        fileName: String? = null, fileSize: Long = 0L, durationMs: Long = 0L, replyName: String? = null, replyText: String? = null
    ): Boolean {
        val me = Cloud.uid() ?: return false
        if (me == otherUid || (text.isBlank() && post == null && mediaUrl == null && sticker == null)) return false
        return try {
            val id = chatId(me, otherUid)
            val a = if (me < otherUid) me else otherUid
            val b = if (me < otherUid) otherUid else me
            val chat = db().collection("chats").document(id)
            val msg = chat.collection("messages").document()
            val preview = when {
                post != null -> "🎬 Video from @" + post.second
                kind == "photo" -> "📷 Photo"
                kind == "video" -> "🎥 Video"
                kind == "sticker" -> "✨ Sticker"
                kind == "voice" -> "🎤 Voice message"
                kind == "file" -> "📎 " + (fileName ?: "File")
                kind == "gif" -> "GIF"
                else -> text.take(80)
            }
            val exists = chat.get().await().exists()
            if (!exists) {
                // a new chat: respect who the other person lets message them
                val who = try { db().collection("users").document(otherUid).collection("safety").document("dm").get().await().getString("who") } catch (_: Exception) { null } ?: "everyone"
                if (who == "nobody") { lastError = "@" + otherName + " is not taking messages."; return false }
                if (who == "following" && !db().collection("follows").document(otherUid + "_" + me).get().await().exists()) {
                    lastError = "@" + otherName + " only gets messages from people they follow."; return false
                }
            }
            val bt = db().batch()
            val head = hashMapOf<String, Any>(
                "members" to listOf(a, b), "names" to mapOf(me to myName, otherUid to otherName),
                "lastText" to preview, "lastAt" to FieldValue.serverTimestamp(), "lastFrom" to me,
                "readAt" to mapOf(me to FieldValue.serverTimestamp())
            )
            if (!exists) { head["requestedBy"] = me; head["status"] = "request" }
            bt.set(chat, head, SetOptions.merge())
            val m = hashMapOf<String, Any>("from" to me, "text" to text.take(1000), "kind" to (if (post != null) "post" else kind), "createdAt" to FieldValue.serverTimestamp())
            if (mediaUrl != null) m["mediaUrl"] = mediaUrl
            if (thumbUrl != null) m["thumbUrl"] = thumbUrl
            if (sticker != null) m["sticker"] = sticker
            if (fileName != null) { m["fileName"] = fileName.take(120); m["fileSize"] = fileSize }
            if (durationMs > 0) m["durationMs"] = durationMs
            if (replyName != null && replyText != null) m["replyTo"] = mapOf("name" to replyName, "text" to replyText.take(120))
            if (post != null) { m["postId"] = post.first; m["postUser"] = post.second; m["postCaption"] = post.third.take(100) }
            bt.set(msg, m)
            bt.commit().await()
            true
        } catch (e: Exception) { false }
    }

    fun react(chatId: String, msgId: String, emoji: String?) {
        val me = Cloud.uid() ?: return
        try { db().collection("chats").document(chatId).collection("messages").document(msgId).update("reactions.$me", emoji ?: FieldValue.delete()) } catch (_: Exception) {}
    }

    fun deleteMsg(chatId: String, msgId: String) {
        try { db().collection("chats").document(chatId).collection("messages").document(msgId).delete() } catch (_: Exception) {}
    }

    fun sizeOf(ctx: Context, uri: Uri): Long = try { ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L } catch (e: Exception) { 0L }

    /** Name, size and type of a file the person picked. */
    fun fileInfo(ctx: Context, uri: Uri): Triple<String, Long, String> {
        var name = "file"; var size = 0L
        try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); val s = c.getColumnIndex(OpenableColumns.SIZE)
                    if (n >= 0) name = c.getString(n) ?: name
                    if (s >= 0) size = c.getLong(s)
                }
            }
        } catch (_: Exception) {}
        return Triple(name.take(100), size, ctx.contentResolver.getType(uri) ?: "application/octet-stream")
    }

    /** Uploads any file or voice note up to 40 MB as it is. */
    suspend fun uploadRaw(ctx: Context, uri: Uri, prefix: String, name: String, mime: String, onProgress: (Float) -> Unit): String? {
        val uid = Cloud.uid() ?: return null
        return try {
            if (sizeOf(ctx, uri) > 40_000_000L) return null
            val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(60)
            val ref = FirebaseStorage.getInstance().reference.child("users/$uid/chat/" + prefix + "_" + System.currentTimeMillis() + "_" + safe)
            val t = ref.putFile(uri, StorageMetadata.Builder().setContentType(mime).build())
            t.addOnProgressListener { onProgress(it.bytesTransferred.toFloat() / maxOf(1L, it.totalByteCount)) }
            t.await()
            ref.downloadUrl.await().toString()
        } catch (e: Exception) { null }
    }

    /** Uploads a photo (shrunk to 1280 px) or a video (up to 40 MB, with a picture from it). Returns the web address and the picture. */
    suspend fun uploadMedia(ctx: Context, uri: Uri, video: Boolean, onProgress: (Float) -> Unit): Pair<String, String?>? {
        val uid = Cloud.uid() ?: return null
        val st = FirebaseStorage.getInstance().reference
        return try {
            val ts = System.currentTimeMillis()
            if (!video) {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
                var s = 1
                while (o.outWidth / (s * 2) >= 1280 && o.outHeight / (s * 2) >= 1280) s *= 2
                val b = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) } ?: return null
                val sc = 1280f / maxOf(b.width, b.height)
                val out = if (sc < 1f) Bitmap.createScaledBitmap(b, (b.width * sc).toInt(), (b.height * sc).toInt(), true) else b
                val bos = ByteArrayOutputStream()
                out.compress(Bitmap.CompressFormat.JPEG, 85, bos)
                val ref = st.child("users/$uid/chat/p_$ts.jpg")
                val t = ref.putBytes(bos.toByteArray(), StorageMetadata.Builder().setContentType("image/jpeg").build())
                t.addOnProgressListener { onProgress(it.bytesTransferred.toFloat() / maxOf(1L, it.totalByteCount)) }
                t.await()
                Pair(ref.downloadUrl.await().toString(), null)
            } else {
                val len = sizeOf(ctx, uri)
                if (len <= 0L || len > 40_000_000L) return null
                val ref = st.child("users/$uid/chat/v_$ts.mp4")
                val t = ref.putFile(uri, StorageMetadata.Builder().setContentType("video/mp4").build())
                t.addOnProgressListener { onProgress(it.bytesTransferred.toFloat() / maxOf(1L, it.totalByteCount)) }
                t.await()
                val url = ref.downloadUrl.await().toString()
                var thumb: String? = null
                try {
                    val r = MediaMetadataRetriever()
                    r.setDataSource(ctx, uri)
                    val f = r.getFrameAtTime(500_000) ?: r.getFrameAtTime(0)
                    r.release()
                    if (f != null) {
                        val sc = 360f / maxOf(f.width, f.height)
                        val small = if (sc < 1f) Bitmap.createScaledBitmap(f, (f.width * sc).toInt(), (f.height * sc).toInt(), true) else f
                        val bos = ByteArrayOutputStream()
                        small.compress(Bitmap.CompressFormat.JPEG, 80, bos)
                        val tr = st.child("users/$uid/chat/t_$ts.jpg")
                        tr.putBytes(bos.toByteArray(), StorageMetadata.Builder().setContentType("image/jpeg").build()).await()
                        thumb = tr.downloadUrl.await().toString()
                    }
                } catch (_: Exception) {}
                Pair(url, thumb)
            }
        } catch (e: Exception) { null }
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
                .mapNotNull { it.getString("following") }.mapNotNull { id ->
                    friendOf(id)?.let { f -> Friend(f.uid, f.name, f.avatar, try { db().collection("follows").document(id + "_" + me).get().await().exists() } catch (_: Exception) { false }) }
                }.sortedByDescending { it.mutual }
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
