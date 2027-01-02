package com.cipher.twirlly

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

/** Returns null when the request was sent, or a message to show when it failed. */
interface VerificationProvider {
    suspend fun submit(requestJson: String): String?
}

object LocalVerification : VerificationProvider {
    override suspend fun submit(requestJson: String): String? = "Verification needs an internet connection."
}

/** Sends the request to the Twirlly team through Firebase. The badge itself can only be given by the team. */
object FirebaseVerification : VerificationProvider {
    override suspend fun submit(requestJson: String): String? {
        val uid = Cloud.uid() ?: return "Sign in first."
        return try {
            val o = JSONObject(requestJson)
            FirebaseFirestore.getInstance().collection("verifications").document(uid).set(
                hashMapOf(
                    "uid" to uid, "username" to o.optString("username"), "name" to o.optString("business").take(60), "category" to o.optString("category"),
                    "link" to o.optString("link").take(120), "reason" to o.optString("reason").take(500), "status" to "pending", "at" to FieldValue.serverTimestamp()
                )
            ).await()
            null
        } catch (e: Exception) { "We could not send your request. Please check your internet and try again." }
    }
}

object Verification {
    var provider: VerificationProvider = FirebaseVerification
}

/** Keeps the local profile's verified badge in sync with the signed-in user's cloud profile. */
@Composable
fun VerifiedSync(vm: AppViewModel) {
    val uid = Cloud.uid()
    DisposableEffect(uid) {
        val reg = if (uid == null) null else FirebaseFirestore.getInstance()
            .collection("users")
            .document(uid)
            .addSnapshotListener { snapshot, error ->
                if (error == null) {
                    vm.setVerifiedFromCloud(snapshot?.getBoolean("verified") == true)
                }
            }
        onDispose { reg?.remove() }
    }
}

/** Request a verified badge, and see what the team decided. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VerificationDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val profile by vm.profile.collectAsState()
    val scope = rememberCoroutineScope()
    val categories = listOf("Business", "Creator", "Brand", "Public figure")
    var business by remember { mutableStateOf("") }
    var category by remember { mutableIntStateOf(0) }
    var link by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }      // "", pending, approved, rejected
    var note by remember { mutableStateOf("") }
    var checked by remember { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    // never stay on "Loading...": after 6 seconds show the form anyway
    LaunchedEffect(Unit) { delay(6000); checked = true }
    DisposableEffect(Unit) {
        val uid = Cloud.uid()
        val reg = if (uid == null) null else FirebaseFirestore.getInstance().collection("verifications").document(uid).addSnapshotListener { s, e ->
            if (e != null) { offline = true; checked = true }
            else { offline = false; status = s?.getString("status") ?: ""; note = s?.getString("note") ?: ""; checked = true }
        }
        if (uid == null) checked = true
        onDispose { reg?.remove() }
    }
    val verified = profile.verified || status == "approved"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Verified badge") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    verified -> Text("Your account is verified. ✔", fontWeight = FontWeight.Bold)
                    status == "pending" -> {
                        Text("Request sent", fontWeight = FontWeight.Bold)
                        Text("The Twirlly team is reviewing it. When it is approved, your badge shows on your profile. Only the team can give the badge.", color = Color.Gray, fontSize = 13.sp)
                    }
                    !checked -> Text("Loading...", color = Color.Gray)
                    else -> {
                        if (status == "rejected") {
                            Text("Your last request was not approved.", fontWeight = FontWeight.Bold, color = Color(0xFFFFB74D))
                            if (note.isNotBlank()) Text(note, color = Color.Gray, fontSize = 13.sp)
                            Spacer(Modifier.height(8.dp))
                        }
                        if (offline) Text("We could not check your request right now. Please check your internet and try again.", color = Color(0xFFFFB74D), fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
                        Text("Running a business or a known brand? Tell us about it. A badge shows people your account is real.", fontSize = 13.sp, color = Color.Gray)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(business, { business = it.take(60) }, label = { Text("Business or brand name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            categories.forEachIndexed { i, n -> FilterChip(selected = category == i, onClick = { category = i }, label = { Text(n) }) }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(link, { link = it.take(120) }, label = { Text("Website or social link") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(reason, { reason = it.take(500) }, label = { Text("Why should you be verified?") }, modifier = Modifier.fillMaxWidth())
                        error?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
                    }
                }
            }
        },
        confirmButton = {
            if (!verified && status != "pending" && checked) TextButton(enabled = !busy, onClick = {
                if (business.isBlank()) { error = "Write the business or brand name."; return@TextButton }
                busy = true; error = null
                scope.launch {
                    val json = JSONObject().put("username", profile.name).put("business", business.trim()).put("category", categories[category]).put("link", link.trim()).put("reason", reason.trim()).toString()
                    error = Verification.provider.submit(json)
                    busy = false
                }
            }) { Text(if (busy) "Sending..." else "Send request") }
            else TextButton(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = { if (!verified && status != "pending" && checked) TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
