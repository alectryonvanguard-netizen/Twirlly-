package com.example.twirlly

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

/** An ad you made on the Twali admin page (Ads). */
class Ad(
    val id: String, val advertiser: String, val title: String, val text: String, val cta: String, val link: String,
    val type: String, val url: String, val weight: Int
)

/** One page of the feed: a real post, or a sponsored page between posts. */
sealed class FeedItem {
    class Post(val v: Video) : FeedItem()
    class Sponsored(val ad: Ad) : FeedItem()
}

/**
 * Ads between posts, set from the website. Nothing to install: change an ad on the admin page and it appears
 * in the app. Only counts (views and taps) are kept, nothing about the person.
 */
object AdRepo {
    private val _ads = MutableStateFlow<List<Ad>>(emptyList())
    private val _every = MutableStateFlow(15)
    private val _on = MutableStateFlow(true)
    val ads: StateFlow<List<Ad>> = _ads.asStateFlow()
    val every: StateFlow<Int> = _every.asStateFlow()
    val enabled: StateFlow<Boolean> = _on.asStateFlow()
    private var last = 0L
    private var loaded = false
    private val seen = HashSet<String>()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("twirlly_ads", Context.MODE_PRIVATE)

    private fun fromJson(a: JSONArray): List<Ad> = (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        Ad(o.getString("id"), o.optString("advertiser"), o.optString("title"), o.optString("text"), o.optString("cta"), o.optString("link"), o.optString("type", "image"), o.getString("url"), o.optInt("weight", 1))
    }

    /** What was saved last time, so the first feed does not wait for the internet. */
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val o = JSONObject(prefs(ctx).getString("doc", null) ?: return)
            _every.value = o.optInt("every", 15).coerceAtLeast(3); _on.value = o.optBoolean("on", true)
            _ads.value = fromJson(o.getJSONArray("ads"))
        } catch (_: Exception) {}
    }

    /** Asks the server for the current ads (at most every 10 minutes). */
    fun refresh(ctx: Context) {
        val now = System.currentTimeMillis()
        if (now - last < 600_000L) return
        last = now
        val app = ctx.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = FirebaseFirestore.getInstance()
                val cfg = db.collection("config").document("ads").get().await()
                val every = (cfg.getLong("every") ?: 15L).toInt().coerceAtLeast(3)
                val on = cfg.getBoolean("enabled") != false
                val arr = JSONArray()
                for (d in db.collection("ads").whereEqualTo("active", true).get().await().documents) {
                    val url = d.getString("url") ?: continue
                    if (!url.startsWith("https://")) continue
                    val start = d.getLong("start") ?: 0L; val end = d.getLong("end") ?: 0L
                    if ((start > 0 && start > now) || (end > 0 && end < now)) continue
                    arr.put(JSONObject().put("id", d.id).put("advertiser", d.getString("advertiser") ?: "").put("title", d.getString("title") ?: "")
                        .put("text", d.getString("text") ?: "").put("cta", d.getString("cta") ?: "").put("link", d.getString("link") ?: "")
                        .put("type", d.getString("type") ?: "image").put("url", url).put("weight", (d.getLong("weight") ?: 1L).toInt()))
                }
                prefs(app).edit().putString("doc", JSONObject().put("every", every).put("on", on).put("ads", arr).toString()).apply()
                _every.value = every; _on.value = on; _ads.value = fromJson(arr)
            } catch (_: Exception) {}
        }
    }

    private fun count(id: String, field: String) {
        if (Cloud.uid() == null) return
        try { FirebaseFirestore.getInstance().collection("ads").document(id).update(field, FieldValue.increment(1)) } catch (_: Exception) {}
    }
    /** Counted once per ad each time the app is opened. */
    fun impression(id: String) { if (seen.add(id)) count(id, "impressions") }
    fun click(id: String) = count(id, "clicks")
}

/** Puts an ad after every [every] posts. Pass enabled = false for kids mode: children never see ads. */
fun withAds(list: List<Video>, ads: List<Ad>, every: Int, enabled: Boolean): List<FeedItem> {
    val posts = list.map { FeedItem.Post(it) as FeedItem }
    if (!enabled || ads.isEmpty() || every < 3) return posts
    val order = ads.flatMap { a -> List(a.weight.coerceIn(1, 5)) { a } }
    val out = ArrayList<FeedItem>()
    var k = 0
    for ((i, p) in posts.withIndex()) {
        out.add(p)
        if ((i + 1) % every == 0 && i < posts.size - 1) { out.add(FeedItem.Sponsored(order[k % order.size])); k++ }
    }
    return out
}

/** A full-screen sponsored page. You swipe past it like any other video. */
@Composable
fun AdPage(ad: Ad, active: Boolean) {
    val ctx = LocalContext.current
    LaunchedEffect(active) { if (active) AdRepo.impression(ad.id) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        RemoteBackground(RemoteMedia(ad.id, ad.type, ad.url, "", "", ""), Modifier.fillMaxSize(), scrim = 0f)
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(260.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))))
        Column(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 28.dp)) {
            Text("Sponsored", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 10.dp, vertical = 3.dp))
            if (ad.advertiser.isNotBlank()) Text(ad.advertiser, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(top = 8.dp))
            if (ad.title.isNotBlank()) Text(ad.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (ad.text.isNotBlank()) Text(ad.text, color = Color(0xFFE0E0E8), fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
            if (ad.link.startsWith("https://")) Button(
                onClick = { AdRepo.click(ad.id); try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ad.link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} },
                modifier = Modifier.padding(top = 10.dp)
            ) { Text(ad.cta.ifBlank { "Learn more" }) }
        }
    }
}
