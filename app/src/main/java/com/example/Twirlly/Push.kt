package com.example.twirlly

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.content.BroadcastReceiver
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import java.util.TimeZone

private const val SITE = "https://twirlly-75313.web.app"

/** Push notifications: this phone's address is saved to your account, and the server sends the notifications. */
object Push {
    const val CH_MESSAGES = "messages"
    const val CH_ACTIVITY = "activity"
    const val CH_REQUESTS = "requests"
    private fun db() = FirebaseFirestore.getInstance()
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("twirlly_push", Context.MODE_PRIVATE)

    fun channels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CH_MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH).apply { description = "Messages from friends" })
        nm.createNotificationChannel(NotificationChannel(CH_REQUESTS, "Message requests", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "People who want to message you" })
        nm.createNotificationChannel(NotificationChannel(CH_ACTIVITY, "Activity", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "New followers, comments and likes" })
    }

    fun hasPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun asked(ctx: Context) = prefs(ctx).getBoolean("asked", false)
    fun markAsked(ctx: Context) { prefs(ctx).edit().putBoolean("asked", true).apply() }

    fun registerToken(ctx: Context, token: String) {
        val uid = Cloud.uid() ?: return
        try {
            db().collection("pushTokens").document(token).set(
                mapOf("uid" to uid, "platform" to "android", "tz" to TimeZone.getDefault().rawOffset / 60000, "at" to FieldValue.serverTimestamp())
            )
            prefs(ctx).edit().putBoolean("registered", true).apply()
        } catch (_: Exception) {}
    }

    fun register(ctx: Context) {
        try {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { registerToken(ctx, it) }
            FirebaseMessaging.getInstance().subscribeToTopic("all")
        } catch (_: Exception) {}
    }

    /** After signing out, this phone must stop getting that account's notifications. */
    fun forgetDevice(ctx: Context) {
        if (!prefs(ctx).getBoolean("registered", false)) return
        prefs(ctx).edit().putBoolean("registered", false).apply()
        try { FirebaseMessaging.getInstance().deleteToken() } catch (_: Exception) {}
    }

    /** Shows the notification the server asked for. Messages show who wrote, with a Reply box right in the notification. */
    fun show(ctx: Context, title: String, body: String, payload: Map<String, String>) {
        if (!hasPermission(ctx)) return
        channels(ctx)
        val type = payload["type"] ?: "other"
        val channel = when (type) { "message", "group" -> CH_MESSAGES; "request" -> CH_REQUESTS; else -> CH_ACTIVITY }
        val link = when (type) {
            "comment", "like", "post" -> payload["postId"]?.let { "$SITE/v/$it" }
            "follow" -> payload["user"]?.let { "$SITE/u/$it" }
            else -> null
        }
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (link != null) { action = Intent.ACTION_VIEW; data = Uri.parse(link) }
        }
        val id = (payload["tag"] ?: (type + title)).hashCode()
        val pi = PendingIntent.getActivity(ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(ctx.applicationInfo.icon)
            .setContentTitle(title).setContentText(body)
            .setAutoCancel(true).setContentIntent(pi)
            .setCategory(if (type == "message") NotificationCompat.CATEGORY_MESSAGE else NotificationCompat.CATEGORY_SOCIAL)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(if (type == "message") NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
        val chatId = payload["chatId"]; val from = payload["from"]
        if (type == "message" && chatId != null && from != null) {
            val sender = Person.Builder().setName(title).build()
            b.setStyle(NotificationCompat.MessagingStyle(Person.Builder().setName("Me").build()).addMessage(body, System.currentTimeMillis(), sender))
            val ri = Intent(ctx, ReplyReceiver::class.java).putExtra("chatId", chatId).putExtra("from", from).putExtra("fromName", payload["fromName"] ?: "").putExtra("nid", id)
            val rpi = PendingIntent.getBroadcast(ctx, id, ri, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            b.addAction(NotificationCompat.Action.Builder(0, "Reply", rpi).addRemoteInput(RemoteInput.Builder("reply").setLabel("Reply").build()).setAllowGeneratedReplies(true).build())
        } else b.setStyle(NotificationCompat.BigTextStyle().bigText(body))
        try { NotificationManagerCompat.from(ctx).notify(id, b.build()) } catch (_: SecurityException) {}
    }

    fun lastPush(ctx: Context): Long = prefs(ctx).getLong("lastPush", 0L)
    fun markPush(ctx: Context) { prefs(ctx).edit().putLong("lastPush", System.currentTimeMillis()).apply() }

    /** Is this phone known to the server under your account? */
    suspend fun registered(): Boolean {
        val me = Cloud.uid() ?: return false
        return try {
            val t = FirebaseMessaging.getInstance().token.await()
            db().collection("pushTokens").document(t).get().await().getString("uid") == me
        } catch (e: Exception) { false }
    }

    fun test(ctx: Context) {
        show(ctx, "@friend", "This is a test notification. Reply here to try it.", mapOf("type" to "message", "chatId" to "test", "from" to "test", "fromName" to "friend", "tag" to "test"))
    }

    suspend fun loadPrefs(): Map<String, Any?> {
        val me = Cloud.uid() ?: return emptyMap()
        return try { db().collection("users").document(me).collection("notify").document("main").get().await().data ?: emptyMap() } catch (e: Exception) { emptyMap() }
    }

    fun savePref(key: String, value: Any) {
        val me = Cloud.uid() ?: return
        try {
            db().collection("users").document(me).collection("notify").document("main")
                .set(mapOf(key to value, "tz" to TimeZone.getDefault().rawOffset / 60000), SetOptions.merge())
        } catch (_: Exception) {}
    }
}

/** Sends what you typed in the notification as your reply. */
class ReplyReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence("reply")?.toString()?.trim() ?: return
        val from = intent.getStringExtra("from") ?: return
        val fromName = intent.getStringExtra("fromName") ?: ""
        val nid = intent.getIntExtra("nid", 0)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            var ok = false
            try {
                val me = Cloud.uid()
                if (me != null && text.isNotEmpty()) {
                    val myName = FirebaseFirestore.getInstance().collection("users").document(me).get().await().getString("username") ?: "me"
                    ok = CloudChat.send(from, fromName, myName, text)
                }
            } catch (_: Exception) {}
            try {
                val n = NotificationCompat.Builder(ctx, Push.CH_MESSAGES).setSmallIcon(ctx.applicationInfo.icon)
                    .setContentText(if (ok) "Reply sent" else "Could not send your reply").setTimeoutAfter(4000).setOnlyAlertOnce(true).build()
                NotificationManagerCompat.from(ctx).notify(nid, n)
            } catch (_: SecurityException) {}
            pending.finish()
        }
    }
}

/** Receives pushes from the server (also when the app is closed) and gives a new address to the account when it changes. */
class TwirllyMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) { Push.registerToken(applicationContext, token) }

    override fun onMessageReceived(message: RemoteMessage) {
        val d = message.data
        Push.markPush(applicationContext)
        Push.show(applicationContext, d["title"] ?: "Twirlly", d["body"] ?: "", d)
    }
}

/** Put PushHost() once inside your main screen. It asks for permission once and keeps this phone registered. */
@Composable
fun PushHost() {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) Push.register(ctx) }
    LaunchedEffect(Unit) {
        Push.channels(ctx)
        var last: String? = "?"
        while (true) {
            val uid = Cloud.uid()
            if (uid != last) {
                last = uid
                if (uid != null) MessageSync.start(ctx) else MessageSync.stop(ctx)
                if (uid == null) Push.forgetDevice(ctx)
                else if (Push.hasPermission(ctx)) Push.register(ctx)
                else if (Build.VERSION.SDK_INT >= 33 && !Push.asked(ctx)) { Push.markAsked(ctx); launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
            delay(4000)
        }
    }
}

@Composable
private fun SwitchRow(label: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onChange, enabled = enabled)
    }
}

/** What you get notified about, quiet hours, who can message you, and the people you blocked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationSettingsDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var p by remember { mutableStateOf<Map<String, Any?>>(emptyMap()) }
    var dm by remember { mutableStateOf("everyone") }
    val blocked by Safety.blocked.collectAsState()
    LaunchedEffect(Unit) { p = Push.loadPrefs(); dm = Safety.dmWho() }
    fun flag(k: String, def: Boolean) = (p[k] as? Boolean) ?: def
    fun num(k: String, def: Int) = (p[k] as? Number)?.toInt() ?: def
    fun set(k: String, v: Any) { p = p + (k to v); Push.savePref(k, v) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Notifications and safety", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Done") }
                }
                if (!Push.hasPermission(ctx)) {
                    Text("Notifications are off for Twirlly on this phone.", color = Color(0xFFFFB74D), modifier = Modifier.padding(top = 8.dp))
                    Button(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) { Text("Open phone settings") }
                }
                Text("Language", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                var lang by remember { mutableStateOf(AppLang.get(ctx)) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLang.LANGS.forEach { (k, n) -> FilterChip(selected = lang == k, onClick = { lang = k; AppLang.set(ctx, k) }, label = { Text(n) }) }
                }
                Text("Tap Translate under a comment or hold a message to read it in your language. The menus of the app are being translated one screen at a time.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                Text("Notify me about", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                SwitchRow("Messages", flag("messages", true)) { set("messages", it) }
                SwitchRow("Message requests", flag("requests", true)) { set("requests", it) }
                SwitchRow("New followers", flag("follows", true)) { set("follows", it) }
                SwitchRow("Comments on my videos", flag("comments", true)) { set("comments", it) }
                SwitchRow("Likes (first, then 10, 100 and more)", flag("likes", true)) { set("likes", it) }
                SwitchRow("New videos from people I follow", flag("posts", true)) { set("posts", it) }
                SwitchRow("News and updates about my account", flag("news", true)) { set("news", it) }
                SwitchRow("Show message text in notifications", flag("preview", true)) { set("preview", it) }

                var reg by remember { mutableStateOf<Boolean?>(null) }
                var recheck by remember { mutableIntStateOf(0) }
                LaunchedEffect(recheck) { reg = Push.registered() }
                val lastMs = Push.lastPush(ctx)
                Text("Having trouble with notifications?", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                Text("Allowed on this phone: " + (if (Push.hasPermission(ctx)) "yes" else "no"), fontSize = 13.sp)
                Text("This phone is connected to your account: " + (when (reg) { true -> "yes"; false -> "not yet"; null -> "checking..." }), fontSize = 13.sp)
                Text("Last notification received: " + (if (lastMs == 0L) "never" else android.text.format.DateUtils.getRelativeTimeSpanString(lastMs).toString()), fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    OutlinedButton(onClick = { Push.test(ctx) }) { Text("Show a test") }
                    OutlinedButton(onClick = { Push.register(ctx); recheck++ }) { Text("Connect this phone") }
                }
                OutlinedButton(onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }, modifier = Modifier.padding(top = 4.dp)) { Text("Allow in the background (battery)") }
                Text("Tip: in the phone settings for Twirlly, set Battery to Unrestricted so notifications arrive when the app is closed.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))

                Text("Quiet hours", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                SwitchRow("No notifications at night", flag("quietOn", false)) { set("quietOn", it) }
                if (flag("quietOn", false)) {
                    Text("From " + num("quietStart", 23) + ":00", fontSize = 13.sp)
                    Slider(value = num("quietStart", 23).toFloat(), onValueChange = { set("quietStart", it.toInt()) }, valueRange = 0f..23f, steps = 22)
                    Text("Until " + num("quietEnd", 7) + ":00", fontSize = 13.sp)
                    Slider(value = num("quietEnd", 7).toFloat(), onValueChange = { set("quietEnd", it.toInt()) }, valueRange = 0f..23f, steps = 22)
                }

                Text("Who can message me", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("everyone" to "Everyone", "following" to "People I follow", "nobody" to "Nobody").forEach { (k, n) ->
                        FilterChip(selected = dm == k, onClick = { dm = k; Safety.setDmWho(k) }, label = { Text(n) })
                    }
                }
                Text("Strangers' first messages go to Message requests. Blocked people cannot message you.", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))

                Text("Blocked accounts", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                if (blocked.isEmpty()) Text("You have not blocked anyone.", color = Color.Gray, fontSize = 13.sp)
                blocked.forEach { b ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("@" + b.name, Modifier.weight(1f))
                        TextButton(onClick = { Safety.unblock(b.uid) }) { Text("Unblock") }
                    }
                }
            }
        }
    }
}
