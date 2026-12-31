package com.example.twirlly

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * "Remix this edit": copies the edit of a post (clips, text, sounds, effects) into a new draft in your editor.
 * The pictures and videos are not copied, they stay linked to the original, so the creator is always credited.
 * After you post the remix, it is linked to the original post by itself and the creator can approve it.
 */
object RemixBridge {
    /** MainActivity watches this and opens the editor with it. Without that, the draft waits in Profile > Drafts. */
    val draft = MutableStateFlow<String?>(null)
    fun clear() { draft.value = null }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("twirlly_remix", Context.MODE_PRIVATE)

    fun start(ctx: Context, vm: AppViewModel, v: Video, origPid: String, origUid: String, mode: String): Boolean {
        val raw = v.project ?: return false
        return try {
            val p = projectFromJson(raw)
            val json = p.toJson()
            vm.saveDraft(json, "Remix of @" + v.user)
            val urls = JSONArray(p.clips.map { it.path }.filter { it.startsWith("http") })
            val existing = JSONArray(vm.videos.value.mapNotNull { it.cloudId })
            prefs(ctx).edit().putString("pending", JSONObject().put("pid", origPid).put("uid", origUid).put("user", v.user).put("mode", mode).put("urls", urls).put("existing", existing).put("at", System.currentTimeMillis()).toString()).apply()
            draft.value = json
            true
        } catch (e: Exception) { false }
    }

    fun pending(ctx: Context): JSONObject? = try { prefs(ctx).getString("pending", null)?.let { JSONObject(it) } } catch (_: Exception) { null }
    fun clearPending(ctx: Context) { prefs(ctx).edit().remove("pending").apply() }
}

/** Links your new post to the original as soon as it is published. Put RemixHost(vm) once on the home screen. */
@Composable
fun RemixHost(vm: AppViewModel) {
    val ctx = LocalContext.current
    val videos by vm.videos.collectAsState()
    val profile by vm.profile.collectAsState()
    LaunchedEffect(videos) {
        val o = RemixBridge.pending(ctx) ?: return@LaunchedEffect
        if (System.currentTimeMillis() - o.optLong("at") > 3L * 86_400_000L) { RemixBridge.clearPending(ctx); return@LaunchedEffect }
        val existing = o.optJSONArray("existing")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
        val urls = o.optJSONArray("urls")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        if (urls.isEmpty()) { RemixBridge.clearPending(ctx); return@LaunchedEffect }
        val hit = videos.firstOrNull { v -> v.local && v.cloudId != null && v.cloudId !in existing && v.project != null && urls.any { u -> v.project!!.contains(u) } } ?: return@LaunchedEffect
        val ok = Interact.linkRemix(o.getString("pid"), o.getString("uid"), o.getString("user"), hit.cloudId!!, profile.name, o.optString("mode", "approval"))
        RemixBridge.clearPending(ctx)
        if (ok) Toast.makeText(ctx, "Your video is linked as a remix of @" + o.optString("user"), Toast.LENGTH_LONG).show()
    }
}
