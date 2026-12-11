package de.turqtunnel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log

class WatchService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("turq", Context.MODE_PRIVATE) }
    private var lastTargetSeen = 0L
    private var lastCommand: Boolean? = null
    private val tick = object : Runnable {
        override fun run() {
            try {
                evaluate()
            } catch (e: Exception) {
                Log.e("TurqTunnel", "Foreground-app check failed", e)
            }
            handler.postDelayed(this, 1500L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(7, notification())
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    private fun evaluate() {
        if (!prefs.getBoolean("enabled", false)) {
            stopSelf()
            return
        }
        val packages = prefs.getStringSet("packages", emptySet()) ?: emptySet()
        if (packages.isEmpty()) return
        val now = System.currentTimeMillis()
        val manager = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
        val events = manager.queryEvents(now - 15_000L, now)
        val event = UsageEvents.Event()
        var foreground: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                (Build.VERSION.SDK_INT >= 29 && event.eventType == UsageEvents.Event.ACTIVITY_RESUMED)) {
                foreground = event.packageName
            }
        }
        if (foreground in packages) lastTargetSeen = now

        val graceMs = (prefs.getInt("grace", 15).coerceIn(0, 3600)) * 1000L
        val shouldBeUp = lastTargetSeen > 0L && now - lastTargetSeen <= graceMs + 3000L
        if (lastCommand != shouldBeUp) {
            setTunnel(shouldBeUp)
            lastCommand = shouldBeUp
        }
    }

    private fun setTunnel(up: Boolean) {
        val tunnelName = prefs.getString("tunnel", "")?.trim().orEmpty()
        if (tunnelName.isEmpty()) return
        val action = if (up) "com.wireguard.android.action.SET_TUNNEL_UP"
                     else "com.wireguard.android.action.SET_TUNNEL_DOWN"
        val intent = Intent(action).apply {
            setPackage("com.wireguard.android")
            putExtra("tunnel", tunnelName)
        }
        try {
            sendBroadcast(intent)
        } catch (e: SecurityException) {
            Log.e("TurqTunnel", "WireGuard permission missing or remote control disabled", e)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("turq_watch", "TurqTunnel-Automatik", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "turq_watch")
                      else @Suppress("DEPRECATION") Notification.Builder(this)
        return builder.setContentTitle("TurqTunnel ist aktiv")
            .setContentText("Überwacht ausgewählte Apps für WireGuard.")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
