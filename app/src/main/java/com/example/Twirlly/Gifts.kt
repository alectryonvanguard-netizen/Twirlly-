package com.cipher.twirlly

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Gifts for creators, creator earnings and payout requests. Prices, shares and balances are all decided on the server. */
private val METHODS = listOf("paypal" to "PayPal", "wise" to "Wise", "bank" to "Bank transfer", "mobile_money" to "Mobile money", "mpesa" to "M-Pesa")

object Money {
    class Gift(val id: String, val emoji: String, val name: String, val coins: Int)
    // the prices here are only for display, the server has its own list
    val GIFTS = listOf(
        Gift("rose", "🌹", "Rose", 1), Gift("heart", "💖", "Heart", 5), Gift("fire", "🔥", "Fire", 10), Gift("cake", "🎂", "Cake", 30),
        Gift("crown", "👑", "Crown", 99), Gift("rocket", "🚀", "Rocket", 299), Gift("diamond", "💎", "Diamond", 500), Gift("universe", "🌌", "Universe", 1000)
    )
    class Received(val from: String, val gift: String, val diamonds: Double, val at: Long)
    class Payout(val id: String, val diamonds: Double, val usd: Double, val status: String, val note: String, val at: Long)

    private fun db() = FirebaseFirestore.getInstance()
    private fun fns() = FirebaseFunctions.getInstance("us-central1")

    fun listenCoins(onCoins: (Long) -> Unit): ListenerRegistration? {
        val me = Cloud.uid() ?: return null
        return db().collection("users").document(me).collection("wallet").document("main").addSnapshotListener { s, e -> if (e == null) onCoins(s?.getLong("coins") ?: 0L) }
    }

    fun listenDiamonds(onDiamonds: (Double, Double) -> Unit): ListenerRegistration? {
        val me = Cloud.uid() ?: return null
        return db().collection("users").document(me).collection("wallet").document("earnings").addSnapshotListener { s, e ->
            if (e == null) onDiamonds(s?.getDouble("diamonds") ?: 0.0, s?.getDouble("lifetime") ?: 0.0)
        }
    }

    fun listenReceived(on: (List<Received>) -> Unit): ListenerRegistration? {
        val me = Cloud.uid() ?: return null
        return db().collection("gifts").whereEqualTo("to", me).limit(60).addSnapshotListener { s, e ->
            if (e != null || s == null) return@addSnapshotListener
            on(s.documents.map { Received(it.getString("fromName") ?: "someone", it.getString("giftName") ?: "", it.getDouble("diamonds") ?: 0.0, it.getTimestamp("at")?.toDate()?.time ?: 0L) }.sortedByDescending { it.at })
        }
    }

    fun listenPayouts(on: (List<Payout>) -> Unit): ListenerRegistration? {
        val me = Cloud.uid() ?: return null
        return db().collection("payouts").whereEqualTo("uid", me).limit(30).addSnapshotListener { s, e ->
            if (e != null || s == null) return@addSnapshotListener
            on(s.documents.map { Payout(it.id, it.getDouble("diamonds") ?: 0.0, it.getDouble("usd") ?: 0.0, it.getString("status") ?: "pending", it.getString("note") ?: "", it.getTimestamp("at")?.toDate()?.time ?: 0L) }.sortedByDescending { it.at })
        }
    }

    /** Returns null when it worked, or a message to show. */
    suspend fun sendGift(postId: String, giftId: String): String? = try {
        fns().getHttpsCallable("sendGift").call(mapOf("postId" to postId, "giftId" to giftId)).await(); null
    } catch (e: Exception) { friendly(e, "Could not send the gift. Please try again.") }

    suspend fun requestPayout(method: String, details: Map<String, String>, diamonds: Double): String? = try {
        fns().getHttpsCallable("requestPayout").call(mapOf("method" to method, "details" to details, "diamonds" to diamonds)).await(); null
    } catch (e: Exception) { friendly(e, "Could not send your request. Please try again.") }

    private fun friendly(e: Exception, fallback: String): String =
        (e as? com.google.firebase.functions.FirebaseFunctionsException)?.takeIf { it.code != com.google.firebase.functions.FirebaseFunctionsException.Code.INTERNAL && it.code != com.google.firebase.functions.FirebaseFunctionsException.Code.UNAVAILABLE }?.message ?: fallback
}

/** The gift bar under a video. Tap a gift to send it to the creator. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GiftSheet(v: Video, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pid = v.cloudId
    var coins by remember { mutableLongStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf<Money.Gift?>(null) }
    DisposableEffect(Unit) { val r = Money.listenCoins { coins = it }; onDispose { r?.remove() } }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF14141C)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text("Send a gift to @" + v.user, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            Text("You have 🪙 $coins coins. The creator earns from every gift.", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Money.GIFTS.forEach { g ->
                    Column(
                        Modifier.width(76.dp).clip(RoundedCornerShape(16.dp)).background(if (coins >= g.coins) Color(0x22FFFFFF) else Color(0x11FFFFFF))
                            .clickable(enabled = !busy && pid != null) {
                                if (coins < g.coins) { Toast.makeText(ctx, "You need " + g.coins + " coins. You can get coins in the Shop.", Toast.LENGTH_LONG).show(); return@clickable }
                                busy = true
                                scope.launch {
                                    val err = Money.sendGift(pid!!, g.id)
                                    busy = false
                                    if (err == null) sent = g else Toast.makeText(ctx, err, Toast.LENGTH_LONG).show()
                                }
                            }.padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(g.emoji, fontSize = 30.sp)
                        Text(g.name, color = Color.White, fontSize = 11.sp)
                        Text("🪙 " + g.coins, color = Color(0xFFFFD740), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (pid == null) Text("This video is not online yet.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
    sent?.let { g ->
        // a big gift floats up the screen for a moment
        Dialog(onDismissRequest = { sent = null; onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = true)) {
            val p = remember { Animatable(0f) }
            LaunchedEffect(Unit) { p.animateTo(1f, tween(1800)); delay(150); sent = null; onDismiss() }
            Box(Modifier.fillMaxSize().clickable { sent = null; onDismiss() }, contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.offset(y = (-(p.value * 120)).dp).alpha(1f - p.value * p.value).scale(0.6f + p.value * 0.9f)) {
                    Text(g.emoji, fontSize = 110.sp)
                    Text("Sent to @" + v.user, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Your diamonds, the gifts you got, and payout requests. */
@Composable
fun CreatorEarningsDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var diamonds by remember { mutableDoubleStateOf(0.0) }
    var lifetime by remember { mutableDoubleStateOf(0.0) }
    var received by remember { mutableStateOf<List<Money.Received>>(emptyList()) }
    var payouts by remember { mutableStateOf<List<Money.Payout>>(emptyList()) }
    var method by remember { mutableStateOf("paypal") }
    val d = remember { mutableStateMapOf<String, String>() }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val rate = 0.01        // 1 diamond = $0.01, the server uses the value in config/money
    val minimum = 1000.0
    DisposableEffect(Unit) {
        val a = Money.listenDiamonds { d, l -> diamonds = d; lifetime = l }
        val b = Money.listenReceived { received = it }
        val c = Money.listenPayouts { payouts = it }
        onDispose { a?.remove(); b?.remove(); c?.remove() }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Earnings", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("Close") }
                }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xFF2A0F55)).padding(20.dp)) {
                    Text("Your diamonds", color = Color(0xFFB8C4FF), fontSize = 13.sp)
                    Text("💎 " + "%.1f".format(diamonds), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)
                    Text("About $" + "%.2f".format(diamonds * rate) + "  ·  all time 💎 " + "%.1f".format(lifetime), color = Color(0xFFB8C4FF), fontSize = 13.sp)
                    LinearProgressIndicator(progress = { (diamonds / minimum).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                    Text(if (diamonds >= minimum) "You can ask for a payout" else "Payouts start at 💎 " + minimum.toInt() + " (about $" + "%.0f".format(minimum * rate) + ")", color = Color(0xFFB8C4FF), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                }
                Text("Viewers send you gifts on your videos. You earn diamonds from every gift. Payouts go to PayPal, Wise, your bank, M-Pesa or mobile money, and the team checks each one, usually within 1 to 5 days.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(vertical = 10.dp))

                Text("Get paid, anywhere in the world", fontWeight = FontWeight.Bold)
                Text("Choose how you want to receive your money.", color = Color.Gray, fontSize = 12.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    METHODS.forEach { (k, n) -> FilterChip(selected = method == k, onClick = { method = k; msg = "" }, label = { Text(n) }) }
                }
                when (method) {
                    "mpesa" -> OutlinedTextField(d["phone"] ?: "", { d["phone"] = it.take(14) }, label = { Text("M-Pesa number, for example 0712345678") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    "mobile_money" -> {
                        OutlinedTextField(d["provider"] ?: "", { d["provider"] = it.take(30) }, label = { Text("Provider (MTN, Airtel, Orange...)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(d["country"] ?: "", { d["country"] = it.take(2).uppercase() }, label = { Text("Country (2 letters, for example GH)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                        OutlinedTextField(d["phone"] ?: "", { d["phone"] = it.take(16) }, label = { Text("Phone with country code, +233...") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                    "paypal" -> OutlinedTextField(d["email"] ?: "", { d["email"] = it.take(80) }, label = { Text("PayPal email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    "wise" -> OutlinedTextField(d["email"] ?: "", { d["email"] = it.take(80) }, label = { Text("Wise email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    else -> {
                        OutlinedTextField(d["holder"] ?: "", { d["holder"] = it.take(60) }, label = { Text("Account holder name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(d["bank"] ?: "", { d["bank"] = it.take(60) }, label = { Text("Bank name") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                        OutlinedTextField(d["country"] ?: "", { d["country"] = it.take(2).uppercase() }, label = { Text("Country (2 letters)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                        OutlinedTextField(d["account"] ?: "", { d["account"] = it.take(40) }, label = { Text("Account number or IBAN") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                        OutlinedTextField(d["swift"] ?: "", { d["swift"] = it.take(11).uppercase() }, label = { Text("SWIFT / BIC (if your bank asks)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                }
                Button(enabled = !busy && diamonds >= minimum && d.values.any { it.isNotBlank() }, onClick = {
                    busy = true; msg = ""
                    scope.launch {
                        val err = Money.requestPayout(method, d.toMap(), diamonds)
                        busy = false
                        msg = err ?: "Request sent. We will pay you soon."
                    }
                }, modifier = Modifier.padding(top = 8.dp)) { Text(if (busy) "Sending..." else "Ask for payout of all diamonds") }
                if (msg.isNotBlank()) Text(msg, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))

                if (payouts.isNotEmpty()) {
                    Text("Payouts", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp))
                    payouts.forEach { p ->
                        Text("$" + "%.2f".format(p.usd) + "  ·  💎 " + "%.0f".format(p.diamonds) + "  ·  " + (when (p.status) { "paid" -> "paid ✔"; "rejected" -> "not approved"; else -> "waiting" }) + (if (p.note.isNotBlank()) "  ·  " + p.note else ""), fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                Text("Gifts you got", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp))
                if (received.isEmpty()) Text("No gifts yet. Post videos people love.", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                received.take(30).forEach { r -> Text("🎁 @" + r.from + " sent a " + r.gift + "  ·  +💎 " + "%.1f".format(r.diamonds), fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp)) }
            }
        }
    }
}
