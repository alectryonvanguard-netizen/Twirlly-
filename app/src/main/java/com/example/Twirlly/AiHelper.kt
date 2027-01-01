package com.cipher.twirlly

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Twirlly AI. The key and the daily limits stay on the server. */
object Ai {
    /** Returns the answer and no error, or no answer and a message to show. */
    suspend fun ask(mode: String, prompt: String): Pair<String?, String?> = try {
        val r = FirebaseFunctions.getInstance("us-central1").getHttpsCallable("aiAssist").call(mapOf("mode" to mode, "prompt" to prompt)).await()
        Pair((r.data as? Map<*, *>)?.get("text") as? String, null)
    } catch (e: Exception) {
        val fe = e as? FirebaseFunctionsException
        val m = if (fe != null && fe.code != FirebaseFunctionsException.Code.INTERNAL) fe.message else null
        Pair(null, m ?: "Twirlly AI is not available right now.")
    }

    fun lines(text: String): List<String> = text.lines().map { it.trim().trimStart('-', '*', '•', ' ').replace(Regex("^\\d+[.)]\\s*"), "").trim('"') }.filter { it.length > 3 }.take(6)
}

private val AI_BRAND = Brush.horizontalGradient(listOf(Color(0xFF00E5FF), Color(0xFF7B2FF7), Color(0xFFFF2D87)))

/** Three caption ideas for a post. Pick one and it fills the description. */
@Composable
fun AiCaptionDialog(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var idea by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var options by remember { mutableStateOf<List<String>>(emptyList()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("✨ Write it with AI") },
        text = {
            Column {
                OutlinedTextField(idea, { idea = it.take(200) }, label = { Text("What is your video about?") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                Button(enabled = idea.trim().length >= 3 && !busy, onClick = {
                    busy = true; error = ""
                    scope.launch {
                        val (t, e) = Ai.ask("caption", idea)
                        busy = false
                        if (t != null) options = Ai.lines(t) else error = e ?: ""
                    }
                }, modifier = Modifier.padding(top = 8.dp)) { Text(if (busy) "Thinking..." else "Write captions") }
                if (error.isNotBlank()) Text(error, color = Color(0xFFFF6B6B), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                options.forEach { o ->
                    Text(o, fontSize = 14.sp, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x22888888)).clickable { onPick(o) }.padding(12.dp))
                }
                if (options.isNotEmpty()) Text("Tap one to use it.", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

private class AiMsg(val mine: Boolean, val text: String)

/** A small chat with Twirlly AI for ideas, captions, hooks and editing tips. */
@Composable
fun AiAssistantDialog(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val msgs = remember { mutableStateListOf(AiMsg(false, "Hi! I can give you video ideas, write captions and hooks, and help you plan your content. What are you making?")) }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val state = rememberLazyListState()
    LaunchedEffect(msgs.size) { state.animateScrollToItem(msgs.size - 1) }
    fun send(mode: String, prompt: String) {
        if (busy || prompt.isBlank()) return
        msgs.add(AiMsg(true, prompt)); busy = true
        scope.launch {
            val (t, e) = Ai.ask(mode, prompt)
            msgs.add(AiMsg(false, t ?: e ?: "Something went wrong."))
            busy = false
        }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF070A1A), Color(0xFF14082E)))).statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(AI_BRAND), contentAlignment = Alignment.Center) { Text("✨", fontSize = 20.sp) }
                Text("Twirlly AI", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f).padding(start = 10.dp))
                TextButton(onClick = onClose) { Text("Close", color = Color.White) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("💡 Video ideas" to "ideas", "✍️ Captions" to "caption").forEach { (label, mode) ->
                    AssistChip(onClick = { if (text.isNotBlank()) { val p = text; text = ""; send(mode, p) } else msgs.add(AiMsg(false, if (mode == "ideas") "Tell me your topic, then tap Video ideas again." else "Tell me what your video is about, then tap Captions again.")) }, label = { Text(label) })
                }
                AssistChip(onClick = { send("chat", "Give me a strong hook for the first 3 seconds of a video") }, label = { Text("🎣 A hook") })
                AssistChip(onClick = { send("chat", "Give me 5 quick editing tips for short videos") }, label = { Text("✂️ Editing tips") })
            }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = state, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
                items(msgs) { m ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start) {
                        Text(
                            m.text, color = Color.White, fontSize = 15.sp,
                            modifier = Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp))
                                .then(if (m.mine) Modifier.background(Color(0xFF7B2FF7)) else Modifier.background(Color(0x26FFFFFF))).padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
                if (busy) item { Text("Thinking...", color = Color(0xFFB8C4FF), fontSize = 13.sp) }
            }
            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    text, { text = it.take(500) }, Modifier.weight(1f), placeholder = { Text("Ask me anything about your videos", color = Color(0xFF8E9BD6)) }, shape = RoundedCornerShape(24.dp), maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Color.White)
                )
                Button(enabled = text.isNotBlank() && !busy, onClick = { val p = text; text = ""; send("chat", p) }, modifier = Modifier.padding(start = 8.dp)) { Text("Send") }
            }
            Text("AI can make mistakes. Suggestions only.", color = Color(0xFF6F7BB5), fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp))
        }
    }
}
