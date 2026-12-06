package com.example.twirlly

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * The "Time for a break" and "Time to sleep" screen. The picture or video behind it can be changed
 * from the Twali admin page, without an app update.
 */
@Composable
fun BreakScreen(hours: Int, kind: String = "break", onReturn: () -> Unit) {
    val ctx = LocalContext.current
    val bed = kind == "bedtime"
    val sleepM by RemoteContent.sleep.collectAsState()
    val breakM by RemoteContent.brk.collectAsState()
    val media = if (bed) sleepM else breakM
    LaunchedEffect(Unit) { RemoteContent.load(ctx); RemoteContent.refresh(ctx) }
    BackHandler(enabled = true) { }
    var secs by remember { mutableIntStateOf(5) }
    LaunchedEffect(Unit) { while (secs > 0) { delay(1000); secs-- } }
    var breatheIn by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { while (true) { delay(4000); breatheIn = !breatheIn } }
    val pulse by rememberInfiniteTransition(label = "glow").animateFloat(0.85f, 1.1f, infiniteRepeatable(tween(3000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "g")
    val bg = if (bed) listOf(Color(0xFF0A0E2A), Color(0xFF1E1040), Color(0xFF0F2A44)) else listOf(Color(0xFF0E1B3F), Color(0xFF1B3B6E), Color(0xFF0F4C5C))

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(bg))) {
        if (media != null) RemoteBackground(media, Modifier.fillMaxSize(), scrim = 0.5f)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size((240 * pulse).dp).background(Brush.radialGradient(listOf(Color(0x664FACFE), Color.Transparent)), CircleShape))
                Box(
                    Modifier.size(150.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF4FACFE), Color(0xFF7B2FF7)))),
                    contentAlignment = Alignment.Center
                ) { Text(if (bed) "\uD83C\uDF19" else "\uD83D\uDCA7", fontSize = 64.sp) }
            }
            Text(if (bed) "Time to sleep" else "Time for a break", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Text(
                if (bed) "It is bedtime. Rest well, Twirlly will be here tomorrow."
                else if (hours <= 1) "You have been watching for 1 hour." else "You have been watching for $hours hours.",
                color = Color(0xFFC9C3E0), fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)
            )
            Text(if (breatheIn) "Breathe in..." else "and out.", color = Color(0xFF7FD6FF), fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp, bottom = 22.dp))
            if (bed) {
                TipRow("\uD83D\uDCF5", "Put the phone down", "Place it away from your bed.")
                TipRow("\uD83D\uDCA1", "Dim the lights", "A dark room helps you fall asleep.")
                TipRow("\uD83E\uDDD8", "Breathe slowly", "In for 4 seconds, out for 6.")
            } else {
                TipRow("\uD83D\uDCA7", "Drink some water", "Grab a glass. Your body will thank you.")
                TipRow("\uD83E\uDDD8", "Stretch yourself", "Stand up, roll your shoulders and loosen your neck.")
                TipRow("\uD83D\uDC40", "Rest your eyes", "Look at something far away for 20 seconds.")
            }
            Spacer(Modifier.height(24.dp))
            Box(
                Modifier.fillMaxWidth().height(70.dp).alpha(if (secs == 0) 1f else 0.45f).clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(Color(0xFFFF2D87), Color(0xFF7B2FF7))))
                    .clickable(enabled = secs == 0) { onReturn() },
                contentAlignment = Alignment.Center
            ) { Text("Return", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold) }
            Text(
                if (secs > 0) "You can return in $secs s" else "Welcome back!", color = Color(0xFFB4B4C8), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 14.dp)
            )
        }
    }
}

@Composable
private fun TipRow(icon: String, title: String, text: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 7.dp).clip(RoundedCornerShape(30.dp)).background(Color(0x40604A8A)).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(62.dp).clip(CircleShape).background(Color(0x33FFFFFF)), contentAlignment = Alignment.Center) { Text(icon, fontSize = 28.sp) }
        Column(Modifier.padding(start = 16.dp)) {
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text(text, color = Color(0xFFC9C3E0), fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
