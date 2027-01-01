package com.cipher.twirlly

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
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

private val AI_CYAN = Color(0xFF00E5FF)
private val AI_PURPLE = Color(0xFF7B2FF7)
private val AI_PINK = Color(0xFFFF2D87)
private val AI_GOLD = Color(0xFFFFC83D)
private val AI_BG_TOP = Color(0xFF060714)
private val AI_BG_MID = Color(0xFF100B2C)
private val AI_BG_BOT = Color(0xFF070615)

private val AI_BRAND = Brush.horizontalGradient(listOf(AI_CYAN, AI_PURPLE, AI_PINK))
private val AI_BG_BRUSH = Brush.verticalGradient(listOf(AI_BG_TOP, AI_BG_MID, AI_BG_BOT))

/** Three caption ideas for a post. Pick one and it fills the description. */
@Composable
fun AiCaptionDialog(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var idea by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var options by remember { mutableStateOf<List<String>>(emptyList()) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF110D2B), Color(0xFF09081A))))
                .border(1.dp, AI_BRAND, RoundedCornerShape(24.dp))
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SparkleIcon(AI_CYAN, Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("Write it with AI", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = idea,
                onValueChange = { idea = it.take(200) },
                label = { Text("What is your video about?", color = Color(0xFF9BA6D8)) },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = AI_CYAN,
                    unfocusedBorderColor = Color(0x448E9BD6),
                    cursorColor = AI_CYAN
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (idea.trim().length >= 3 && !busy) AI_BRAND
                        else Brush.horizontalGradient(listOf(Color(0x337B2FF7), Color(0x33FF2D87)))
                    )
                    .clickable(enabled = idea.trim().length >= 3 && !busy) {
                        busy = true; error = ""
                        scope.launch {
                            val (t, e) = Ai.ask("caption", idea)
                            busy = false
                            if (t != null) options = Ai.lines(t) else error = e ?: ""
                        }
                    }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(if (busy) "Thinking..." else "Write captions", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
            if (error.isNotBlank()) {
                Text(error, color = Color(0xFFFF6B6B), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
            options.forEach { o ->
                Text(
                    o,
                    color = Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x22FFFFFF))
                        .border(1.dp, Color(0x3300E5FF), RoundedCornerShape(14.dp))
                        .clickable { onPick(o) }
                        .padding(12.dp)
                )
            }
            if (options.isNotEmpty()) {
                Text("Tap one to use it.", color = Color(0xFF9BA6D8), fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Close", color = AI_CYAN) }
            }
        }
    }
}

private class AiMsg(val mine: Boolean, val text: String)

private enum class TwirllyScreen { HOME, CHAT }

/** Full Twirlly AI Assistant dashboard + live chat without changing any server connection. */
@Composable
fun AiAssistantDialog(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val msgs = remember {
        mutableStateListOf(
            AiMsg(false, "Hi! I can give you video ideas, write captions and hooks, and help you plan your content. What are you making?")
        )
    }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var activeScreen by remember { mutableStateOf(TwirllyScreen.HOME) }
    var selectedNav by remember { mutableStateOf("Home") }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(msgs.size, activeScreen) {
        if (activeScreen == TwirllyScreen.CHAT && msgs.isNotEmpty()) {
            listState.animateScrollToItem(msgs.size - 1)
        }
    }

    fun send(mode: String, prompt: String) {
        if (busy || prompt.isBlank()) return
        activeScreen = TwirllyScreen.CHAT
        statusBanner = null
        msgs.add(AiMsg(true, prompt))
        busy = true
        scope.launch {
            val (t, e) = Ai.ask(mode, prompt)
            msgs.add(AiMsg(false, t ?: e ?: "Something went wrong."))
            busy = false
        }
    }

    fun openTool(mode: String, title: String, starterPrompt: String, assistantHint: String) {
        val current = text.trim()
        if (current.isNotEmpty()) {
            text = ""
            val finalPrompt = if (mode == "chat") "$title: $current" else current
            send(mode, finalPrompt)
        } else {
            activeScreen = TwirllyScreen.CHAT
            msgs.add(AiMsg(false, assistantHint))
            if (starterPrompt.isNotBlank()) text = starterPrompt
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AI_BG_BRUSH)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Ambient neon background glow
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x3300E5FF), Color.Transparent),
                        center = Offset(size.width * 0.22f, size.height * 0.22f),
                        radius = size.width * 0.55f
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x33FF2D87), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.26f),
                        radius = size.width * 0.5f
                    )
                )
            }

            Column(Modifier.fillMaxSize()) {
                TwirllyTopBar(
                    isChat = activeScreen == TwirllyScreen.CHAT,
                    onBackToHub = {
                        activeScreen = TwirllyScreen.HOME
                        selectedNav = "Home"
                    },
                    onPremiumClick = {
                        statusBanner = "Twirlly AI Pro unlocks higher daily limits & priority speed."
                    },
                    onClose = onClose
                )

                if (statusBanner != null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x337B2FF7))
                            .border(1.dp, Color(0x6600E5FF), RoundedCornerShape(12.dp))
                            .clickable { statusBanner = null }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(statusBanner ?: "", color = Color(0xFFDCE6FF), fontSize = 12.sp)
                    }
                }

                if (activeScreen == TwirllyScreen.HOME) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                    ) {
                        TwirllyHeroSection()
                        Spacer(Modifier.height(10.dp))

                        GlowingPromptBar(
                            text = text,
                            onTextChange = { text = it.take(500) },
                            busy = busy,
                            onSend = {
                                val p = text.trim()
                                if (p.isNotEmpty()) {
                                    text = ""
                                    send("chat", p)
                                }
                            }
                        )

                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ActionChipPill(
                                label = "Attach",
                                borderColor = Color(0x559BA6D8),
                                modifier = Modifier.weight(1f),
                                icon = { PaperclipIcon(Color(0xFFD0D8FF), Modifier.size(16.dp)) }
                            ) {
                                openTool("chat", "Attachment", "", "Describe the clip, script, or file you want help with and send it here!")
                            }
                            ActionChipPill(
                                label = "Image",
                                borderColor = Color(0x5500E5FF),
                                modifier = Modifier.weight(1f),
                                icon = { ImageIcon(Color(0xFFD0F7FF), Modifier.size(16.dp)) }
                            ) {
                                openTool("chat", "Image Concept", "Create a visual concept for ", "Tell me what image or thumbnail style you're imagining!")
                            }
                            ActionChipPill(
                                label = "Web Search",
                                borderColor = Color(0x66FF2D87),
                                modifier = Modifier.weight(1f),
                                icon = { GlobeIcon(Color(0xFFF5D8FF), Modifier.size(16.dp)) }
                            ) {
                                openTool("chat", "Trend Research", "What are trending ideas for ", "What topic or niche should we explore for fresh content?")
                            }
                        }

                        Spacer(Modifier.height(20.dp))

                        // AI Tools Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SparkleIcon(AI_PINK, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("AI Tools", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(
                                "See All >",
                                color = AI_CYAN,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable { activeScreen = TwirllyScreen.CHAT }
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        // AI Tools 2x3 Grid
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AiToolTile(
                                title = "AI Image\nGenerator",
                                borderColors = listOf(Color(0xFF4A6BFF), Color(0xFF8A2BE2)),
                                bgColors = listOf(Color(0xFF191D4D), Color(0xFF281252)),
                                modifier = Modifier.weight(1f),
                                icon = { ImageIcon(Color(0xFFC59BFF), Modifier.size(28.dp)) }
                            ) {
                                openTool("chat", "Image Prompt", "Give me 3 eye-catching thumbnail or image ideas for ", "What kind of image or thumbnail concept do you want to create?")
                            }
                            AiToolTile(
                                title = "AI Video\nGenerator",
                                borderColors = listOf(Color(0xFFFF2D87), Color(0xFF9C27B0)),
                                bgColors = listOf(Color(0xFF420D3A), Color(0xFF240B36)),
                                modifier = Modifier.weight(1f),
                                icon = { VideoPlayIcon(Color(0xFFFF7EB6), Modifier.size(28.dp)) }
                            ) {
                                openTool("ideas", "Video Script", "", "Tell me your video topic and I'll outline a hook, scenes, and pacing!")
                            }
                            AiToolTile(
                                title = "AI Story\nWriter",
                                borderColors = listOf(Color(0xFF00E5FF), Color(0xFF009688)),
                                bgColors = listOf(Color(0xFF0A324D), Color(0xFF082238)),
                                modifier = Modifier.weight(1f),
                                icon = { DocIcon(Color(0xFF2DF5D0), Modifier.size(28.dp)) }
                            ) {
                                openTool("chat", "Story Writer", "Write a short engaging story script about ", "What theme or character should your story feature?")
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AiToolTile(
                                title = "AI Translator",
                                borderColors = listOf(Color(0xFF00B0FF), Color(0xFF2962FF)),
                                bgColors = listOf(Color(0xFF0A2E66), Color(0xFF081A47)),
                                modifier = Modifier.weight(1f),
                                icon = { TranslateIcon(Color(0xFF42E2FF), Modifier.size(28.dp)) }
                            ) {
                                openTool("chat", "Translate", "Translate this into natural Swahili & French: ", "Paste any caption or script and tell me which language you want!")
                            }
                            AiToolTile(
                                title = "AI Smart\nSummary",
                                borderColors = listOf(Color(0xFFFF9800), Color(0xFFFF5722)),
                                bgColors = listOf(Color(0xFF4A2506), Color(0xFF2E1405)),
                                modifier = Modifier.weight(1f),
                                icon = { BrainIcon(Color(0xFFFFC107), Modifier.size(28.dp)) }
                            ) {
                                openTool("chat", "Summarize", "Summarize this in 3 short bullet points: ", "Paste your notes or script and I'll turn it into key takeaways!")
                            }
                            AiToolTile(
                                title = "AI Code\nHelper",
                                borderColors = listOf(Color(0xFF6C63FF), Color(0xFF3F51B5)),
                                bgColors = listOf(Color(0xFF26125C), Color(0xFF150B3D)),
                                modifier = Modifier.weight(1f),
                                icon = { CodeIcon(Color(0xFF5CE1E6), Modifier.size(28.dp)) }
                            ) {
                                openTool("chat", "Code Helper", "Help me write or debug: ", "Share your coding question or snippet and I'll help out!")
                            }
                        }

                        Spacer(Modifier.height(16.dp))

                        // Twirlly AI Pro Banner
                        ProUpgradeBanner {
                            statusBanner = "Twirlly AI Pro: Unlock longer prompts, faster replies, and unlimited creative ideas!"
                        }

                        Spacer(Modifier.height(18.dp))

                        // Quick Actions Header
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RocketIcon(Color(0xFFD5B8FF), Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Quick Actions", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuickActionTile(
                                label = "Get Ideas",
                                borderColor = Color(0xFFCC4DFF),
                                bgColors = listOf(Color(0xFF3B1254), Color(0xFF220A38)),
                                modifier = Modifier.weight(1f),
                                icon = { BulbIcon(Color(0xFFFF88E8), Modifier.size(22.dp)) }
                            ) {
                                val p = text.trim()
                                if (p.isNotEmpty()) {
                                    text = ""
                                    send("ideas", p)
                                } else {
                                    send("ideas", "Give me 5 fresh short-form video ideas that perform well right now")
                                }
                            }
                            QuickActionTile(
                                label = "Write Captions",
                                borderColor = Color(0xFF34D399),
                                bgColors = listOf(Color(0xFF0E3D2E), Color(0xFF08241C)),
                                modifier = Modifier.weight(1f),
                                icon = { PencilIcon(Color(0xFF6EE7B7), Modifier.size(22.dp)) }
                            ) {
                                val p = text.trim()
                                if (p.isNotEmpty()) {
                                    text = ""
                                    send("caption", p)
                                } else {
                                    activeScreen = TwirllyScreen.CHAT
                                    msgs.add(AiMsg(false, "Tell me what your video is about and I'll write scroll-stopping captions for you!"))
                                }
                            }
                            QuickActionTile(
                                label = "Create Content",
                                borderColor = Color(0xFF38BDF8),
                                bgColors = listOf(Color(0xFF0C345E), Color(0xFF081F3B)),
                                modifier = Modifier.weight(1f),
                                icon = { WandIcon(Color(0xFF67E8F9), Modifier.size(22.dp)) }
                            ) {
                                send("chat", "Give me a strong 3-second hook and short script outline for a viral post")
                            }
                            QuickActionTile(
                                label = "Analyze PDF",
                                borderColor = Color(0xFF818CF8),
                                bgColors = listOf(Color(0xFF231955), Color(0xFF150E36)),
                                modifier = Modifier.weight(1f),
                                icon = { PdfIcon(Color(0xFFC4B5FD), Modifier.size(22.dp)) }
                            ) {
                                openTool("chat", "Analyze Text", "Analyze and extract key points from: ", "Paste the text from your document or PDF and I'll analyze it for you!")
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                    }
                } else {
                    // Live Chat View connected directly to Ai.ask(...)
                    Column(Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("💡 Video ideas" to "ideas", "✍️ Captions" to "caption").forEach { (label, mode) ->
                                ChatQuickChip(label) {
                                    if (text.isNotBlank()) {
                                        val p = text; text = ""; send(mode, p)
                                    } else {
                                        msgs.add(
                                            AiMsg(
                                                false,
                                                if (mode == "ideas") "Tell me your topic, then tap Video ideas again."
                                                else "Tell me what your video is about, then tap Captions again."
                                            )
                                        )
                                    }
                                }
                            }
                            ChatQuickChip("🎣 A hook") {
                                send("chat", "Give me a strong hook for the first 3 seconds of a video")
                            }
                            ChatQuickChip("✂️ Editing tips") {
                                send("chat", "Give me 5 quick editing tips for short videos")
                            }
                        }

                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 14.dp),
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(vertical = 10.dp)
                        ) {
                            items(msgs) { m ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = 305.dp)
                                            .clip(
                                                RoundedCornerShape(
                                                    topStart = 18.dp,
                                                    topEnd = 18.dp,
                                                    bottomStart = if (m.mine) 18.dp else 4.dp,
                                                    bottomEnd = if (m.mine) 4.dp else 18.dp
                                                )
                                            )
                                            .background(
                                                if (m.mine) Brush.horizontalGradient(listOf(AI_PURPLE, AI_PINK))
                                                else Brush.horizontalGradient(listOf(Color(0x2BFFFFFF), Color(0x1D7B2FF7)))
                                            )
                                            .border(
                                                1.dp,
                                                if (m.mine) Color(0x55FFFFFF) else Color(0x3300E5FF),
                                                RoundedCornerShape(18.dp)
                                            )
                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                    ) {
                                        Text(m.text, color = Color.White, fontSize = 15.sp, lineHeight = 21.sp)
                                    }
                                }
                            }
                            if (busy) {
                                item {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                                        SparkleIcon(AI_CYAN, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Thinking...", color = Color(0xFFB8C4FF), fontSize = 13.sp)
                                    }
                                }
                            }
                        }

                        Box(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                            GlowingPromptBar(
                                text = text,
                                onTextChange = { text = it.take(500) },
                                busy = busy,
                                onSend = {
                                    val p = text.trim()
                                    if (p.isNotEmpty()) {
                                        text = ""
                                        send("chat", p)
                                    }
                                }
                            )
                        }

                        Text(
                            "AI can make mistakes. Suggestions only.",
                            color = Color(0xFF6F7BB5),
                            fontSize = 10.sp,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(bottom = 4.dp)
                        )
                    }
                }

                TwirllyBottomNav(
                    selected = if (activeScreen == TwirllyScreen.CHAT) "AI" else selectedNav,
                    onSelect = { tab ->
                        selectedNav = tab
                        when (tab) {
                            "Home" -> activeScreen = TwirllyScreen.HOME
                            "Explore" -> {
                                activeScreen = TwirllyScreen.HOME
                                statusBanner = "Explore all Twirlly AI Tools & Quick Actions below."
                            }
                            "AI" -> activeScreen = if (activeScreen == TwirllyScreen.CHAT) TwirllyScreen.HOME else TwirllyScreen.CHAT
                            "Library" -> {
                                activeScreen = TwirllyScreen.CHAT
                                statusBanner = "Your current Twirlly AI conversation is open."
                            }
                            "Profile" -> onClose()
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun TwirllyTopBar(
    isChat: Boolean,
    onBackToHub: () -> Unit,
    onPremiumClick: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isChat) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x22FFFFFF))
                    .border(1.dp, Color(0x4400E5FF), RoundedCornerShape(50))
                    .clickable(onClick = onBackToHub)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("← Hub", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(10.dp))
        } else {
            TwirllyLogoMark(Modifier.size(34.dp))
            Spacer(Modifier.width(10.dp))
        }

        Column(Modifier.weight(1f)) {
            Text(
                text = "Twirlly",
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                style = TextStyle(brush = Brush.horizontalGradient(listOf(AI_CYAN, Color(0xFFE07CFF))))
            )
            Text("Create. Edit. Share.", color = Color(0xFF9BA6D8), fontSize = 11.sp)
        }

        // Premium badge pill
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0x261E1938))
                .border(1.dp, AI_GOLD, RoundedCornerShape(50))
                .clickable(onClick = onPremiumClick)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CrownIcon(AI_GOLD, Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text("Premium", color = AI_GOLD, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.width(8.dp))

        // Avatar + Close
        Box(
            modifier = Modifier
                .size(36.dp)
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1D1642))
                    .border(1.5.dp, AI_BRAND, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("✕", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(Color(0xFF22C55E))
                    .border(1.5.dp, AI_BG_TOP, CircleShape)
            )
        }
    }
}

@Composable
private fun TwirllyHeroSection() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(width = 145.dp, height = 148.dp), contentAlignment = Alignment.Center) {
            TwirllyRobotMascot(Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append("Hello ") }
                    withStyle(SpanStyle(color = AI_CYAN, fontWeight = FontWeight.ExtraBold)) { append("Samuel! 👋") }
                },
                fontSize = 21.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color(0xFFE3E8FF))) { append("I'm your ") }
                    withStyle(SpanStyle(brush = Brush.horizontalGradient(listOf(AI_CYAN, AI_PINK)), fontWeight = FontWeight.Bold)) {
                        append("Twirlly ")
                    }
                    withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold)) { append("AI Assistant") }
                },
                fontSize = 14.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Ask. Create. Explore.",
                color = Color(0xFFD0D8FF),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun GlowingPromptBar(
    text: String,
    onTextChange: (String) -> Unit,
    busy: Boolean,
    onSend: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(Color(0xCC11102B))
            .border(1.5.dp, AI_BRAND, RoundedCornerShape(30.dp))
            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SparkleIcon(AI_CYAN, Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (text.isEmpty()) {
                Text("Ask me anything...", color = Color(0xFF9EA8D8), fontSize = 15.sp)
            }
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(AI_CYAN),
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (!busy) onSend() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(
                    if (busy) Brush.linearGradient(listOf(Color(0x557B2FF7), Color(0x55FF2D87)))
                    else Brush.linearGradient(listOf(AI_CYAN, AI_PURPLE, AI_PINK))
                )
                .clickable(enabled = !busy) { onSend() },
            contentAlignment = Alignment.Center
        ) {
            SendPlaneIcon(Color.White, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun ActionChipPill(
    label: String,
    borderColor: Color,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(50))
            .background(Color(0x99161433))
            .border(1.dp, borderColor, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        icon()
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AiToolTile(
    title: String,
    borderColors: List<Color>,
    bgColors: List<Color>,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .height(106.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(bgColors))
            .border(1.2.dp, Brush.linearGradient(borderColors), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        icon()
        Spacer(Modifier.height(10.dp))
        Text(
            text = title,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 14.sp,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

@Composable
private fun ProUpgradeBanner(onUpgrade: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(Color(0xFF0A2454), Color(0xFF3E1075), Color(0xFF831168))
                )
            )
            .border(1.2.dp, Brush.horizontalGradient(listOf(AI_CYAN, AI_PINK)), RoundedCornerShape(22.dp))
            .clickable(onClick = onUpgrade)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CrownIcon(AI_GOLD, Modifier.size(34.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.ExtraBold)) { append("Twirlly ") }
                    withStyle(SpanStyle(color = AI_GOLD, fontWeight = FontWeight.ExtraBold)) { append("AI Pro") }
                },
                fontSize = 16.sp
            )
            Text("Unlock more powerful features!", color = Color(0xFFDDE5FF), fontSize = 11.sp)
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(listOf(AI_CYAN, Color(0xFF38F9D7))))
                .clickable(onClick = onUpgrade)
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Text("Upgrade →", color = Color(0xFF071124), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    borderColor: Color,
    bgColors: List<Color>,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .height(74.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(bgColors))
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        icon()
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ChatQuickChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0x267B2FF7))
            .border(1.dp, Color(0x5500E5FF), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun TwirllyBottomNav(selected: String, onSelect: (String) -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xEE09081A))
            .border(0.5.dp, Color(0x337B2FF7))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavTabItem("Home", selected == "Home", { HomeIcon(it, Modifier.size(20.dp)) }) { onSelect("Home") }
            NavTabItem("Explore", selected == "Explore", { CompassIcon(it, Modifier.size(20.dp)) }) { onSelect("Explore") }

            // Center glowing AI sparkle button
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(AI_CYAN, AI_PURPLE, AI_PINK)))
                    .border(2.dp, Color(0xAAFFFFFF), CircleShape)
                    .clickable { onSelect("AI") },
                contentAlignment = Alignment.Center
            ) {
                SparkleIcon(Color.White, Modifier.size(24.dp))
            }

            NavTabItem("Library", selected == "Library", { VideoPlayIcon(it, Modifier.size(20.dp)) }) { onSelect("Library") }
            NavTabItem("Close", selected == "Profile", { ProfileIcon(it, Modifier.size(20.dp)) }) { onSelect("Profile") }
        }
    }
}

@Composable
private fun NavTabItem(
    label: String,
    active: Boolean,
    icon: @Composable (Color) -> Unit,
    onClick: () -> Unit
) {
    val tint = if (active) AI_CYAN else Color(0xFF9BA6D8)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        icon(tint)
        Spacer(Modifier.height(2.dp))
        Text(label, color = tint, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
    }
}

/* -------------------- Custom Vector Icons & Mascot (No extra icon library needed) -------------------- */

@Composable
private fun TwirllyLogoMark(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.16f, h * 0.18f)
            lineTo(w * 0.84f, h * 0.18f)
            lineTo(w * 0.84f, h * 0.34f)
            lineTo(w * 0.58f, h * 0.34f)
            lineTo(w * 0.48f, h * 0.86f)
            lineTo(w * 0.32f, h * 0.86f)
            lineTo(w * 0.42f, h * 0.34f)
            lineTo(w * 0.16f, h * 0.34f)
            close()
        }
        drawPath(path, brush = Brush.linearGradient(listOf(AI_CYAN, Color(0xFF5D5BFF), AI_PINK)))
    }
}

@Composable
private fun TwirllyRobotMascot(modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val infinite = rememberInfiniteTransition(label = "twirllyRobot")

    val floatProgress by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatProgress"
    )
    val crownFloat by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "crownFloat"
    )
    val blink by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 3800
                1f at 0
                1f at 3300
                0.12f at 3440
                1f at 3580
                1f at 3800
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "blink"
    )
    val glowPulse by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowPulse"
    )
    val armWave by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "armWave"
    )
    val tapBounce = remember { Animatable(0f) }

    Canvas(
        modifier = modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) {
            scope.launch {
                tapBounce.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium))
                tapBounce.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow))
            }
        }
    ) {
        val w = size.width
        val h = size.height
        val bodyOffsetY = (floatProgress * h * 0.025f) - (tapBounce.value * h * 0.075f)
        val bodyTilt = floatProgress * 2.2f
        val armAngle = (armWave * 7f) - (tapBounce.value * 20f)

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    AI_CYAN.copy(alpha = 0.28f * glowPulse),
                    AI_PURPLE.copy(alpha = 0.16f * glowPulse),
                    Color.Transparent
                ),
                center = Offset(w * 0.46f, h * 0.54f),
                radius = w * 0.48f
            )
        )

        val starScale = 0.6f + 0.4f * glowPulse
        drawCircle(
            color = AI_CYAN.copy(alpha = glowPulse),
            radius = w * 0.018f * starScale,
            center = Offset(w * 0.14f, h * 0.16f)
        )
        drawCircle(
            color = AI_PINK.copy(alpha = 1.15f - glowPulse * 0.5f),
            radius = w * 0.014f * starScale,
            center = Offset(w * 0.88f, h * 0.46f)
        )

        translate(top = bodyOffsetY) {
            translate(top = crownFloat * h * 0.022f) {
                rotate(degrees = crownFloat * 4f, pivot = Offset(w * 0.78f, h * 0.12f)) {
                    val crown = Path().apply {
                        moveTo(w * 0.62f, h * 0.16f)
                        lineTo(w * 0.66f, h * 0.05f)
                        lineTo(w * 0.75f, h * 0.11f)
                        lineTo(w * 0.83f, h * 0.03f)
                        lineTo(w * 0.88f, h * 0.14f)
                        lineTo(w * 0.94f, h * 0.07f)
                        lineTo(w * 0.89f, h * 0.21f)
                        close()
                    }
                    drawPath(
                        crown,
                        brush = Brush.linearGradient(listOf(AI_GOLD, AI_PINK)),
                        style = Stroke(width = 4f, join = StrokeJoin.Round)
                    )
                }
            }

            rotate(degrees = bodyTilt, pivot = Offset(w * 0.45f, h * 0.55f)) {
                rotate(degrees = armAngle, pivot = Offset(w * 0.66f, h * 0.75f)) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(Color(0xFFE5ECFF), Color(0xFF9FB4F5))),
                        topLeft = Offset(w * 0.66f, h * 0.69f),
                        size = Size(w * 0.22f, h * 0.14f),
                        cornerRadius = CornerRadius(18f, 18f)
                    )
                    drawRoundRect(
                        color = Color(0xFFE5ECFF),
                        topLeft = Offset(w * 0.79f, h * 0.59f),
                        size = Size(w * 0.07f, h * 0.12f),
                        cornerRadius = CornerRadius(10f, 10f)
                    )
                }

                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFFF5F8FF), Color(0xFFAEC0F5))),
                    topLeft = Offset(w * 0.25f, h * 0.69f),
                    size = Size(w * 0.40f, h * 0.27f),
                    cornerRadius = CornerRadius(26f, 26f)
                )

                val tPath = Path().apply {
                    moveTo(w * 0.38f, h * 0.77f)
                    lineTo(w * 0.52f, h * 0.77f)
                    moveTo(w * 0.45f, h * 0.77f)
                    lineTo(w * 0.45f, h * 0.90f)
                }
                drawPath(
                    tPath,
                    color = AI_CYAN.copy(alpha = 0.35f * glowPulse),
                    style = Stroke(width = 13f, cap = StrokeCap.Round)
                )
                drawPath(tPath, color = AI_CYAN, style = Stroke(width = 7f, cap = StrokeCap.Round))

                drawArc(
                    brush = Brush.horizontalGradient(listOf(AI_CYAN, AI_PURPLE, AI_PINK)),
                    startAngle = 190f,
                    sweepAngle = 160f,
                    useCenter = false,
                    topLeft = Offset(w * 0.13f, h * 0.14f),
                    size = Size(w * 0.64f, h * 0.56f),
                    style = Stroke(width = 10f, cap = StrokeCap.Round)
                )

                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(AI_PURPLE, AI_PINK)),
                    topLeft = Offset(w * 0.08f, h * 0.33f),
                    size = Size(w * 0.12f, h * 0.24f),
                    cornerRadius = CornerRadius(18f, 18f)
                )
                drawRoundRect(
                    color = AI_PINK.copy(alpha = glowPulse),
                    topLeft = Offset(w * 0.08f, h * 0.33f),
                    size = Size(w * 0.12f, h * 0.24f),
                    cornerRadius = CornerRadius(18f, 18f),
                    style = Stroke(width = 3f)
                )

                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(AI_CYAN, AI_PURPLE)),
                    topLeft = Offset(w * 0.70f, h * 0.33f),
                    size = Size(w * 0.12f, h * 0.24f),
                    cornerRadius = CornerRadius(18f, 18f)
                )
                drawRoundRect(
                    color = AI_CYAN.copy(alpha = glowPulse),
                    topLeft = Offset(w * 0.70f, h * 0.33f),
                    size = Size(w * 0.12f, h * 0.24f),
                    cornerRadius = CornerRadius(18f, 18f),
                    style = Stroke(width = 3f)
                )

                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFC8D6FF))),
                    topLeft = Offset(w * 0.17f, h * 0.21f),
                    size = Size(w * 0.56f, h * 0.46f),
                    cornerRadius = CornerRadius(48f, 48f)
                )

                drawRoundRect(
                    color = Color(0xFF0A0D29),
                    topLeft = Offset(w * 0.23f, h * 0.29f),
                    size = Size(w * 0.44f, h * 0.31f),
                    cornerRadius = CornerRadius(30f, 30f)
                )

                val eyeHeight = h * 0.09f * blink
                val eyeTop = h * 0.36f + (h * 0.045f * (1f - blink))
                drawArc(
                    color = AI_CYAN,
                    startAngle = 195f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(w * 0.29f, eyeTop),
                    size = Size(w * 0.11f, eyeHeight),
                    style = Stroke(width = 6f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = AI_CYAN,
                    startAngle = 195f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(w * 0.50f, eyeTop),
                    size = Size(w * 0.11f, eyeHeight),
                    style = Stroke(width = 6f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = AI_CYAN,
                    startAngle = 20f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(w * 0.38f, h * 0.46f),
                    size = Size(w * 0.14f, h * 0.08f),
                    style = Stroke(width = 5f, cap = StrokeCap.Round)
                )
            }
        }
    }
}

@Composable
private fun SparkleIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val path = Path().apply {
            moveTo(w * 0.5f, 0f)
            quadraticTo(w * 0.55f, h * 0.45f, w, h * 0.5f)
            quadraticTo(w * 0.55f, h * 0.55f, w * 0.5f, h)
            quadraticTo(w * 0.45f, h * 0.55f, 0f, h * 0.5f)
            quadraticTo(w * 0.45f, h * 0.45f, w * 0.5f, 0f)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
private fun SendPlaneIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * 0.1f, h * 0.48f)
            lineTo(w * 0.9f, h * 0.12f)
            lineTo(w * 0.64f, h * 0.9f)
            lineTo(w * 0.46f, h * 0.56f)
            close()
        }
        drawPath(p, color = color, style = Stroke(width = 3.5f, join = StrokeJoin.Round))
    }
}

@Composable
private fun CrownIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * 0.12f, h * 0.8f)
            lineTo(w * 0.08f, h * 0.3f)
            lineTo(w * 0.32f, h * 0.54f)
            lineTo(w * 0.5f, h * 0.2f)
            lineTo(w * 0.68f, h * 0.54f)
            lineTo(w * 0.92f, h * 0.3f)
            lineTo(w * 0.88f, h * 0.8f)
            close()
        }
        drawPath(p, color = color)
    }
}

@Composable
private fun PaperclipIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * 0.72f, h * 0.34f)
            lineTo(w * 0.36f, h * 0.70f)
            cubicTo(w * 0.22f, h * 0.84f, w * 0.08f, h * 0.70f, w * 0.22f, h * 0.56f)
            lineTo(w * 0.62f, h * 0.16f)
            cubicTo(w * 0.78f, 0f, w * 0.98f, h * 0.20f, w * 0.82f, h * 0.36f)
            lineTo(w * 0.44f, h * 0.74f)
        }
        drawPath(p, color = color, style = Stroke(width = 3f, cap = StrokeCap.Round))
    }
}

@Composable
private fun ImageIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRoundRect(color = color, topLeft = Offset(w * 0.1f, h * 0.16f), size = Size(w * 0.8f, h * 0.68f), cornerRadius = CornerRadius(8f, 8f), style = Stroke(width = 3.2f))
        drawCircle(color = color, radius = w * 0.08f, center = Offset(w * 0.32f, h * 0.36f))
        val m = Path().apply {
            moveTo(w * 0.16f, h * 0.76f)
            lineTo(w * 0.42f, h * 0.50f)
            lineTo(w * 0.58f, h * 0.64f)
            lineTo(w * 0.72f, h * 0.48f)
            lineTo(w * 0.84f, h * 0.76f)
        }
        drawPath(m, color = color, style = Stroke(width = 3f, join = StrokeJoin.Round))
    }
}

@Composable
private fun GlobeIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawCircle(color = color, radius = w * 0.40f, style = Stroke(width = 3f))
        drawOval(color = color, topLeft = Offset(w * 0.30f, h * 0.10f), size = Size(w * 0.40f, h * 0.80f), style = Stroke(width = 2.5f))
        drawLine(color = color, start = Offset(w * 0.10f, h * 0.5f), end = Offset(w * 0.90f, h * 0.5f), strokeWidth = 2.5f)
    }
}

@Composable
private fun VideoPlayIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRoundRect(color = color, topLeft = Offset(w * 0.1f, h * 0.18f), size = Size(w * 0.8f, h * 0.64f), cornerRadius = CornerRadius(8f, 8f), style = Stroke(width = 3.2f))
        val tri = Path().apply {
            moveTo(w * 0.42f, h * 0.34f)
            lineTo(w * 0.68f, h * 0.50f)
            lineTo(w * 0.42f, h * 0.66f)
            close()
        }
        drawPath(tri, color = color)
    }
}

@Composable
private fun DocIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRoundRect(color = color, topLeft = Offset(w * 0.2f, h * 0.12f), size = Size(w * 0.6f, h * 0.76f), cornerRadius = CornerRadius(8f, 8f), style = Stroke(width = 3.2f))
        drawLine(color, Offset(w * 0.32f, h * 0.34f), Offset(w * 0.68f, h * 0.34f), strokeWidth = 3f, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.32f, h * 0.50f), Offset(w * 0.68f, h * 0.50f), strokeWidth = 3f, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.32f, h * 0.66f), Offset(w * 0.54f, h * 0.66f), strokeWidth = 3f, cap = StrokeCap.Round)
    }
}

@Composable
private fun TranslateIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawLine(color, Offset(w * 0.15f, h * 0.26f), Offset(w * 0.52f, h * 0.26f), strokeWidth = 3.2f, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.33f, h * 0.14f), Offset(w * 0.33f, h * 0.26f), strokeWidth = 3.2f, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.44f, h * 0.26f), Offset(w * 0.22f, h * 0.60f), strokeWidth = 3f, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.24f, h * 0.38f), Offset(w * 0.46f, h * 0.60f), strokeWidth = 3f, cap = StrokeCap.Round)
        val a = Path().apply {
            moveTo(w * 0.54f, h * 0.84f)
            lineTo(w * 0.70f, h * 0.42f)
            lineTo(w * 0.86f, h * 0.84f)
            moveTo(w * 0.60f, h * 0.70f)
            lineTo(w * 0.80f, h * 0.70f)
        }
        drawPath(a, color = color, style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun BrainIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawCircle(color, radius = w * 0.22f, center = Offset(w * 0.34f, h * 0.44f), style = Stroke(3f))
        drawCircle(color, radius = w * 0.22f, center = Offset(w * 0.66f, h * 0.44f), style = Stroke(3f))
        drawCircle(color, radius = w * 0.18f, center = Offset(w * 0.38f, h * 0.64f), style = Stroke(3f))
        drawCircle(color, radius = w * 0.18f, center = Offset(w * 0.62f, h * 0.64f), style = Stroke(3f))
        drawLine(color, Offset(w * 0.50f, h * 0.24f), Offset(w * 0.50f, h * 0.80f), strokeWidth = 3f)
    }
}

@Composable
private fun CodeIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * 0.34f, h * 0.28f)
            lineTo(w * 0.12f, h * 0.50f)
            lineTo(w * 0.34f, h * 0.72f)
            moveTo(w * 0.66f, h * 0.28f)
            lineTo(w * 0.88f, h * 0.50f)
            lineTo(w * 0.66f, h * 0.72f)
            moveTo(w * 0.56f, h * 0.22f)
            lineTo(w * 0.44f, h * 0.78f)
        }
        drawPath(p, color = color, style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun RocketIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * 0.82f, h * 0.18f)
            quadraticTo(w * 0.42f, h * 0.22f, w * 0.26f, h * 0.58f)
            lineTo(w * 0.42f, h * 0.74f)
            quadraticTo(w * 0.78f, h * 0.58f, w * 0.82f, h * 0.18f)
            close()
        }
        drawPath(p, color = color, style = Stroke(width = 3f, join = StrokeJoin.Round))
        drawLine(color, Offset(w * 0.24f, h * 0.76f), Offset(w * 0.12f, h * 0.88f), strokeWidth = 3f, cap = StrokeCap.Round)
    }
}

@Composable
private fun BulbIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawCircle(color = color, radius = w * 0.26f, center = Offset(w * 0.5f, h * 0.40f))
        drawRect(color = color, topLeft = Offset(w * 0.38f, h * 0.68f), size = Size(w * 0.24f, h * 0.16f))
    }
}

@Composable
private fun PencilIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * 0.72f, h * 0.14f)
            lineTo(w * 0.86f, h * 0.28f)
            lineTo(w * 0.34f, h * 0.80f)
            lineTo(w * 0.16f, h * 0.84f)
            lineTo(w * 0.20f, h * 0.66f)
            close()
        }
        drawPath(p, color = color)
    }
}

@Composable
private fun WandIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawLine(color, Offset(w * 0.18f, h * 0.82f), Offset(w * 0.72f, h * 0.28f), strokeWidth = 4.5f, cap = StrokeCap.Round)
        drawCircle(color, radius = 3.5f, center = Offset(w * 0.78f, h * 0.20f))
        drawCircle(color, radius = 2.5f, center = Offset(w * 0.54f, h * 0.20f))
        drawCircle(color, radius = 2.5f, center = Offset(w * 0.82f, h * 0.44f))
    }
}

@Composable
private fun PdfIcon(color: Color, modifier: Modifier = Modifier) {
    DocIcon(color, modifier)
}

@Composable
private fun HomeIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w * 0.14f, h * 0.48f)
            lineTo(w * 0.50f, h * 0.14f)
            lineTo(w * 0.86f, h * 0.48f)
            lineTo(w * 0.86f, h * 0.86f)
            lineTo(w * 0.14f, h * 0.86f)
            close()
        }
        drawPath(p, color = color, style = Stroke(width = 3.2f, join = StrokeJoin.Round))
    }
}

@Composable
private fun CompassIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawCircle(color, radius = w * 0.38f, style = Stroke(3f))
        val needle = Path().apply {
            moveTo(w * 0.64f, h * 0.36f)
            lineTo(w * 0.52f, h * 0.56f)
            lineTo(w * 0.36f, h * 0.64f)
            lineTo(w * 0.48f, h * 0.44f)
            close()
        }
        drawPath(needle, color = color)
    }
}

@Composable
private fun ProfileIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawCircle(color, radius = w * 0.18f, center = Offset(w * 0.5f, h * 0.32f), style = Stroke(3f))
        drawArc(color, 180f, 180f, false, Offset(w * 0.2f, h * 0.56f), Size(w * 0.6f, h * 0.45f), style = Stroke(3f, cap = StrokeCap.Round))
    }
}
