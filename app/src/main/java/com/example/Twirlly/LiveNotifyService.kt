package com.example.twirlly

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/**
 * Keeps a single real-time Firestore listener alive in the background (no server / no Blaze plan needed).
 * Fires Push.show() in < 1 second whenever a new message arrives.
 */
class LiveNotifyService : Service() {

    private var reg: ListenerRegistration? = null
    private var ready = false

    companion object {
        private const val CH_BG = "live_sync"
        private const val BG_ID = 9001

        fun start(ctx: Context) {
            val intent = Intent(ctx, LiveNotifyService::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                ContextCompat.startForegroundService(ctx, intent)
            } else {
                ctx.startService(intent)
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, LiveNotifyService::class.java))
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(
                NotificationChannel(CH_BG, "Background connection", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Keeps Twirlly connected for instant message notifications"
                    setShowBadge(false)
                }
            )
        }
        val n = NotificationCompat.Builder(this, CH_BG)
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle("Twirlly")
            .setContentText("Connected for instant messages")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        startForeground(BG_ID, n)
        listen()
    }

    private fun listen() {
        val me = Cloud.uid() ?: return stopSelf()
        val prefs = getSharedPreferences("twirlly_sync", Context.MODE_PRIVATE)

        reg = FirebaseFirestore.getInstance()
            .collection("chats")
            .whereArrayContains("members", me)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                // Skip the initial snapshot so old messages don't pop up when the service starts
                if (!ready) {
                    ready = true
                    return@addSnapshotListener
                }
                val last = prefs.getLong("last", 0L)
                var newest = last

                for (change in snap.documentChanges) {
                    if (change.type != DocumentChange.Type.ADDED && change.type != DocumentChange.Type.MODIFIED) continue
                    val d = change.document
                    val at = d.getTimestamp("lastAt")?.toDate()?.time ?: continue
                    if (at <= last || d.getString("lastFrom") == me) continue

                    val readMap = d.get("readAt") as? Map<*, *>
                    val readAt = (readMap?.get(me) as? Timestamp)?.toDate()?.time ?: 0L
                    if (readAt >= at) continue

                    val status = d.getString("status") ?: "accepted"
                    if (status == "declined") continue

                    val members = d.get("members") as? List<*>
                    val other = members?.firstOrNull { it != me } as? String ?: continue
                    val namesMap = d.get("names") as? Map<*, *>
                    val name = (namesMap?.get(other) as? String)?.takeIf { it.isNotBlank() } ?: "someone"

                    val req = status == "request"
                    Push.show(
                        applicationContext,
                        if (req) "Message request" else "@$name",
                        d.getString("lastText") ?: "New message",
                        mapOf(
                            "type" to (if (req) "request" else "message"),
                            "chatId" to d.id,
                            "from" to other,
                            "fromName" to name,
                            "tag" to (if (req) "req_" + d.id else d.id)
                        )
                    )
                    if (at > newest) newest = at
                }
                if (newest > last) {
                    prefs.edit().putLong("last", newest).apply()
                }
            }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        reg?.remove()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
```
