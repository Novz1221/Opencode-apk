package com.novz1221.opencodeapk

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.novz1221.opencodeapk.Prefs.notificationsEnabled
import com.novz1221.opencodeapk.Prefs.serverPassword

/** Restarts the task-completion monitor after device reboot when enabled. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (context.notificationsEnabled && context.serverPassword.isNotBlank()) {
            androidx.core.content.ContextCompat.startForegroundService(
                context,
                Intent(context, TaskMonitorService::class.java)
            )
        }
    }
}
