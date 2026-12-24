package com.tonix.termuxx

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager

/** Foreground service: keeps shells, local servers and package maintenance alive in the background. */
class SessionService : Service() {
    companion object {
        fun start(ctx: Context) {
            try { ctx.startForegroundService(Intent(ctx, SessionService::class.java)) } catch (_: Exception) {}
        }
    }

    private var wake: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            Holder.state?.let { Maintenance.run(it) }
            handler.postDelayed(this, 30 * 60 * 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "EXIT") {
            Holder.state?.sessions?.toList()?.forEach { it.close() }
            stopForeground(true)
            stopSelf()
            android.os.Process.killProcess(android.os.Process.myPid())
            return START_NOT_STICKY
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("sess", "Terminal sessions", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val exit = PendingIntent.getService(this, 2, Intent(this, SessionService::class.java).setAction("EXIT"), PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val n = Notification.Builder(this, "sess")
            .setContentTitle("TERMUX X")
            .setContentText("Terminal sessions and servers running")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(0, "Exit", exit).build())
            .build()
        startForeground(5, n)
        val keep = Holder.state?.settings?.keepAwake?.value ?: true
        if (keep && wake == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "termuxx:sessions").also { it.setReferenceCounted(false); it.acquire() }
        } else if (!keep) { releaseWake() }
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 3 * 60 * 1000L)
        Thread { Env.repair(this) }.start()
        return START_STICKY
    }

    private fun releaseWake() { try { wake?.release() } catch (_: Exception) {}; wake = null }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        releaseWake()
        super.onDestroy()
    }
}
