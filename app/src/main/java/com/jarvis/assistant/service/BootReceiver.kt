package com.jarvis.assistant.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.PreferencesManager

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED
        ) {
            val prefs = PreferencesManager(context)
            if (prefs.autoStartOnBoot && Settings.canDrawOverlays(context)) {
                val serviceIntent = Intent(context, FloatingBallService::class.java)
                ContextCompat.startForegroundService(context, serviceIntent)
            }
        }
    }
}
