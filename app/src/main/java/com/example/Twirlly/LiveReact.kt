package com.example.twirlly

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.util.Date
import kotlin.random.Random

/** Emoji reactions that fly up the screen for everyone watching the same video at that moment. */
object LiveReact {
    val EMOJIS = listOf("❤️", "🔥", "😂", "😮", "👏", "😍")
    private var last = 0L
    private fun live(pid: String) = FirebaseFirestore.getInstance().collection("posts").document(pid).collection("live")

    fun send(pid: String, index: Int) {
        val me = Cloud.uid() ?: return
        val now = System.currentTimeMillis()
        if (now - last < 700) return
        last = now
        try { live(pid).document(me).set(hashMapOf("e" to index.toLong(), "at" to FieldValue.serverTimestamp())) } catch (_: Exception) {}
    }

    /** Calls back for every new reaction from other people while the video is on screen. */
    fun listen(pid: String, onReact: (Int) -> Unit): ListenerRegistration {
        val me = Cloud.uid()
        var first = true
        val cutoff = Timestamp(Date(System.currentTimeMillis() - 20_000L))
        return live(pid).whereGreaterThan("at", cutoff).addSnapshotListener { s, e ->
            if (e != null || s == null) return@addSnapshotListener
            if (first) { first = false; return@addSnapshotListener }
            s.documentChanges.forEach { ch ->
                if (ch.type != DocumentChange.Type.REMOVED && ch.document.id != me && !ch.document.metadata.hasPendingWrites()) {
                    val i = (ch.document.getLong("e") ?: -1L).toInt()
                    if (i in EMOJIS.indices) onReact(i)
                }
            }
        }
    }
}

private class FloatItem(val id: Long, val emoji: String, val x: Float)

@Composable
private fun FloatingEmoji(e: String, x: Float, onDone: () -> Unit) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(2400, easing = LinearEasing)); onDone() }
    Text(e, fontSize = 30.sp, modifier = Modifier.offset(x = (-(40 + x * 140)).dp, y = (-(p.value * 420)).dp).alpha(1f - p.value * p.value))
}

/** Flying reactions, and the emoji bar. Put it inside the video page; open = show the emoji bar. */
@Composable
fun LiveReactionsLayer(pid: String?, active: Boolean, open: Boolean, onPicked: () -> Unit) {
    val floats = remember { mutableStateListOf<FloatItem>() }
    fun add(i: Int) { if (floats.size < 24) floats.add(FloatItem(System.nanoTime(), LiveReact.EMOJIS[i], Random.nextFloat())) }
    DisposableEffect(pid, active) {
        val r = if (pid != null && active) LiveReact.listen(pid) { add(it) } else null
        onDispose { r?.remove() }
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.align(Alignment.BottomEnd).padding(bottom = 180.dp)) {
            floats.toList().forEach { f -> key(f.id) { FloatingEmoji(f.emoji, f.x) { floats.remove(f) } } }
        }
        if (open && pid != null) Row(
            Modifier.align(Alignment.BottomEnd).padding(end = 86.dp, bottom = 120.dp).clip(RoundedCornerShape(50)).background(Color(0xCC000000)).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiveReact.EMOJIS.forEachIndexed { i, e ->
                Text(e, fontSize = 26.sp, modifier = Modifier.clickable { LiveReact.send(pid, i); add(i); onPicked() })
            }
        }
    }
}
