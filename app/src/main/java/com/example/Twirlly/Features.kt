package com.example.twirlly

import android.content.Context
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

/**
 * Feature switches you control from the website (Admin > Feature switches), without an app update.
 * Each feature is "all" (everyone), "testers" (only the people you list) or "off".
 */
object Features {
    private val _flags = MutableStateFlow<Map<String, String>>(emptyMap())
    val flags: StateFlow<Map<String, String>> = _flags.asStateFlow()
    private var testers: Set<String> = emptySet()
    private var last = 0L
    private var loaded = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("twirlly_features", Context.MODE_PRIVATE)

    private fun apply(o: JSONObject) {
        val f = o.optJSONObject("flags")
        val map = HashMap<String, String>()
        f?.keys()?.forEach { k -> map[k] = f.optString(k, "all") }
        _flags.value = map
        val t = o.optJSONArray("testers") ?: JSONArray()
        testers = (0 until t.length()).map { t.getString(it) }.toSet()
    }

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        try { prefs(ctx).getString("doc", null)?.let { apply(JSONObject(it)) } } catch (_: Exception) {}
    }

    /** Asks the server for the current switches (at most every 5 minutes). */
    fun refresh(ctx: Context) {
        val now = System.currentTimeMillis()
        if (now - last < 300_000L) return
        last = now
        val app = ctx.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val d = FirebaseFirestore.getInstance().collection("config").document("features").get().await()
                val data = d.data ?: emptyMap<String, Any>()
                val o = JSONObject(data)
                prefs(app).edit().putString("doc", o.toString()).apply()
                apply(o)
            } catch (_: Exception) {}
        }
    }

    /** Is this feature on for this person? A feature that was never set is on for everyone. */
    fun on(flag: String, snapshot: Map<String, String> = _flags.value): Boolean = when (snapshot[flag] ?: (if (flag == "devprogram") "off" else "all")) {
        "off" -> false
        "testers" -> Cloud.uid()?.let { it in testers } == true
        else -> true
    }
}
