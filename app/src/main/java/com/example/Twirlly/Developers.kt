package com.example.twirlly

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private suspend fun callFn(name: String, data: Map<String, Any>): Map<*, *>? = try {
    FirebaseFunctions.getInstance("us-central1").getHttpsCallable(name).call(data).await().data as? Map<*, *>
} catch (e: Exception) { null }

/**
 * The developer program, step by step. Every step is checked by the server (rules and functions), so changing the app
 * does not skip anything: 1) verified badge, 2) application approved by the team, 3) each website proven with a file,
 * 4) each mini app reviewed by the team before it shows to anyone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeveloperScreen(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val db = remember { FirebaseFirestore.getInstance() }
    val me = Cloud.uid()
    var appStatus by remember { mutableStateOf<String?>(null) }
    var devStatus by remember { mutableStateOf<String?>(null) }
    var domains by remember { mutableStateOf<List<String>>(emptyList()) }
    var subs by remember { mutableStateOf<List<Triple<String, String, String>>>(emptyList()) }
    var name by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var about by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var token by remember { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf("") }
    var sHost by remember { mutableStateOf("") }
    var sName by remember { mutableStateOf("") }
    var sDesc by remember { mutableStateOf("") }
    var sEmoji by remember { mutableStateOf("🧩") }
    var sUrl by remember { mutableStateOf("https://") }
    var sCat by remember { mutableStateOf("Tools") }
    DisposableEffect(me) {
        if (me == null) return@DisposableEffect onDispose { }
        val regs = listOf(
            db.collection("devApplications").document(me).addSnapshotListener { s, e -> if (e == null) appStatus = s?.getString("status") },
            db.collection("developers").document(me).addSnapshotListener { s, e -> if (e == null) devStatus = s?.getString("status") },
            db.collection("verifiedDomains").whereEqualTo("uid", me).addSnapshotListener { s, e -> if (e == null && s != null) domains = s.documents.mapNotNull { it.getString("host") } },
            db.collection("miniappSubmissions").whereEqualTo("devUid", me).addSnapshotListener { s, e ->
                if (e == null && s != null) subs = s.documents.map { Triple(it.getString("name") ?: "", it.getString("status") ?: "pending", it.getString("note") ?: "") }
            }
        )
        onDispose { regs.forEach { it.remove() } }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Developers", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("Close") }
                }
                Text("Build a mini app for Twirlly. Every step is checked by the Twirlly team and servers.", color = Color.Gray, fontSize = 13.sp)
                if (me == null) { Text("Sign in first.", modifier = Modifier.padding(top = 16.dp)); return@Column }
                if (devStatus != "approved") {
                    Text("Step 1: Apply", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
                    when (appStatus) {
                        "pending" -> Text("Your application is being reviewed. We will tell you when it is decided.", color = Color(0xFFFFB74D))
                        "rejected" -> { Text("Your application was not approved this time.", color = Color(0xFFFF6B6B)) }
                    }
                    if (appStatus == null || appStatus == "rejected") {
                        Text("You need a verified badge first.", color = Color.Gray, fontSize = 12.sp)
                        OutlinedTextField(name, { name = it.take(60) }, label = { Text("Your name or studio") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(contact, { contact = it.take(80) }, label = { Text("Email or phone to reach you") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                        OutlinedTextField(about, { about = it.take(400) }, label = { Text("What will you build?") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                        Button(enabled = name.isNotBlank() && contact.isNotBlank(), onClick = {
                            scope.launch {
                                msg = try {
                                    val ref = db.collection("devApplications").document(me)
                                    val d = hashMapOf<String, Any>("uid" to me, "name" to name.trim(), "contact" to contact.trim(), "about" to about.trim(), "status" to "pending", "at" to FieldValue.serverTimestamp())
                                    if (appStatus == "rejected") ref.set(d).await() else ref.set(d).await()
                                    "Sent."
                                } catch (e: Exception) { "Only accounts with a verified badge can apply." }
                            }
                        }, modifier = Modifier.padding(top = 8.dp)) { Text("Send application") }
                    }
                    if (msg.isNotBlank()) Text(msg, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                } else {
                    Text("Step 2: Prove your website", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
                    Text("Mini apps can only come from websites you control.", color = Color.Gray, fontSize = 12.sp)
                    domains.forEach { Text("✔  $it", color = Color(0xFF69F0AE), modifier = Modifier.padding(top = 4.dp)) }
                    OutlinedTextField(host, { host = it.trim().lowercase().take(60) }, label = { Text("Website, for example games.example.com") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    OutlinedButton(enabled = host.contains("."), onClick = {
                        scope.launch { val r = callFn("startDomainCheck", mapOf("host" to host)); token = r?.get("token") as? String; msg = if (token == null) "Could not start. Check the website name." else "" }
                    }) { Text("Get my code") }
                    token?.let { t ->
                        Text("Create a text file at:", fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                        Text("https://$host/.well-known/twirlly-verify.txt", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("with exactly this inside:", fontSize = 13.sp)
                        Text(t, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Button(onClick = {
                            scope.launch { val r = callFn("checkDomain", mapOf("host" to host)); msg = if (r?.get("ok") == true) "Verified." else "We could not find the file yet. Check the address and the text."; if (r?.get("ok") == true) token = null }
                        }, modifier = Modifier.padding(top = 6.dp)) { Text("Check now") }
                    }
                    if (msg.isNotBlank()) Text(msg, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))

                    if (domains.isNotEmpty()) {
                        Text("Step 3: Send a mini app", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 20.dp))
                        Text("The team reviews every mini app before anyone can see it.", color = Color.Gray, fontSize = 12.sp)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            domains.forEach { d -> FilterChip(selected = sHost == d, onClick = { sHost = d; sUrl = "https://$d/" }, label = { Text(d) }) }
                        }
                        Row(Modifier.padding(top = 6.dp)) {
                            OutlinedTextField(sEmoji, { sEmoji = it.take(4) }, label = { Text("Icon") }, singleLine = true, modifier = Modifier.width(80.dp))
                            OutlinedTextField(sName, { sName = it.take(30) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.weight(1f).padding(start = 6.dp))
                        }
                        OutlinedTextField(sDesc, { sDesc = it.take(100) }, label = { Text("Short description") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                        OutlinedTextField(sUrl, { sUrl = it.take(200) }, label = { Text("Link to open") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Tools", "Games", "Learn", "Shop", "Fun", "Other").forEach { c -> FilterChip(selected = sCat == c, onClick = { sCat = c }, label = { Text(c) }) }
                        }
                        Button(enabled = sHost.isNotBlank() && sName.isNotBlank() && sUrl.startsWith("https://$sHost"), onClick = {
                            scope.launch {
                                msg = try {
                                    db.collection("miniappSubmissions").add(hashMapOf<String, Any>(
                                        "devUid" to me, "name" to sName.trim(), "desc" to sDesc.trim(), "emoji" to sEmoji.ifBlank { "🧩" }, "url" to sUrl.trim(), "host" to sHost,
                                        "category" to sCat, "status" to "pending", "at" to FieldValue.serverTimestamp()
                                    )).await()
                                    sName = ""; sDesc = ""
                                    "Sent for review."
                                } catch (e: Exception) { "Could not send. The link must be on a website you verified." }
                            }
                        }, modifier = Modifier.padding(top = 8.dp)) { Text("Send for review") }
                    }
                    if (subs.isNotEmpty()) {
                        Text("Your mini apps", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 20.dp))
                        subs.forEach { (n, s, note) ->
                            Text(n + "  ·  " + (when (s) { "approved" -> "live ✔"; "rejected" -> "not approved"; else -> "in review" }) + (if (note.isNotBlank()) "  ·  $note" else ""), fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
    }
}
