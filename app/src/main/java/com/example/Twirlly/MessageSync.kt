package com.example.twirlly

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

/**
 * A safety net for notifications. Even if a push does not arrive, the phone checks for new messages
 * every 15 minutes and shows them in the notification bar.
 */
object MessageSync {
    fun start(ctx: Context) {
        val p = ctx.getSharedPreferences("twirlly_sync", Context.MODE_PRIVATE)
        if (!p.contains("last")) p.edit().putLong("last", System.currentTimeMillis()).apply()
        val req = PeriodicWorkRequestBuilder<MessageSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(ctx.applicationContext).enqueueUniquePeriodicWork("twirlly_msgsync", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun stop(ctx: Context) {
        try { WorkManager.getInstance(ctx.applicationContext).cancelUniqueWork("twirlly_msgsync") } catch (_: Exception) {}
    }
}

class MessageSyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val me = Cloud.uid() ?: return Result.success()
        val ctx = applicationContext
        if (!Push.hasPermission(ctx)) return Result.success()
        val prefs = ctx.getSharedPreferences("twirlly_sync", Context.MODE_PRIVATE)
        val last = prefs.getLong("last", System.currentTimeMillis())
        return try {
            val snap = FirebaseFirestore.getInstance().collection("chats").whereArrayContains("members", me).get().await()
            var newest = last
            for (d in snap.documents) {
                val at = d.getTimestamp("lastAt")?.toDate()?.time ?: continue
                if (at <= last || d.getString("lastFrom") == me) continue
                val readAt = ((d.get("readAt") as? Map<*, *>)?.get(me) as? Timestamp)?.toDate()?.time ?: 0L
                if (readAt >= at) continue
                val status = d.getString("status") ?: "accepted"
                if (status == "declined") continue
                val other = (d.get("members") as? List<*>)?.firstOrNull { it != me } as? String ?: continue
                val name = ((d.get("names") as? Map<*, *>)?.get(other) as? String) ?: "someone"
                val req = status == "request"
                Push.show(ctx, if (req) "Message request" else "@$name", d.getString("lastText") ?: "New message",
                    mapOf("type" to (if (req) "request" else "message"), "chatId" to d.id, "from" to other, "fromName" to name, "tag" to (if (req) "req_" + d.id else d.id)))
                if (at > newest) newest = at
            }
            if (newest > last) prefs.edit().putLong("last", newest).apply()
            Result.success()
        } catch (e: Exception) { Result.retry() }
    }
}
