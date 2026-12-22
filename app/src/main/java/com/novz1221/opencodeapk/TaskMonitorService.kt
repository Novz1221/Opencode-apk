package com.novz1221.opencodeapk

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder

/** Polls /api/session/active and notifies when a running session finishes. */
class TaskMonitorService : Service() {
    private val thread = HandlerThread("OpenCodeMonitor")
    private lateinit var handler: Handler
    private var previousActive: Set<String> = emptySet()
    private var running = false

    override fun onCreate() {
        super.onCreate()
        thread.start()
        handler = Handler(thread.looper)
        Notifications.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(Notifications.ID_MONITOR, Notifications.monitorNotification(this))
        running = true
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            OpenCodeApi.async({ OpenCodeApi.activeSessions(this@TaskMonitorService) }) { result ->
                result.onSuccess { current ->
                    val finished = previousActive - current
                    previousActive = current
                    finished.forEach { id ->
                        val title = OpenCodeApi.sessionTitle(this@TaskMonitorService, id)
                        val text = if (title.isNullOrBlank()) "Sebuah sesi selesai dikerjakan" else "Selesai: $title"
                        Notifications.notifyDone(this@TaskMonitorService, "OpenCode selesai ✅", text)
                    }
                }.onFailure {
                    // Server down / password rotated: reset baseline to avoid false alerts.
                    previousActive = emptySet()
                }
                if (running) handler.postDelayed(this, POLL_MS)
            }
        }
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(tick)
        thread.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val POLL_MS = 3000L
    }
}
