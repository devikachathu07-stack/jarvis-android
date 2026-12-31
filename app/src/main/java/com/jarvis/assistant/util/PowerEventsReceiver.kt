package com.jarvis.assistant.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.jarvis.assistant.JarvisApp
import com.jarvis.assistant.R

class PowerEventsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val prefs = JarvisApp.instance.prefs

        when (action) {
            Intent.ACTION_POWER_CONNECTED -> {
                if (prefs.ambientPowerRules) {
                    val (pct, _) = DeviceControlHelper.getBatteryInfo(context)
                    val msg = if (pct >= 0) {
                        "Charging started. Battery is at $pct percent."
                    } else {
                        "Charging started."
                    }
                    JarvisApp.instance.tts.speak(msg, flush = false)
                }
            }
            Intent.ACTION_POWER_DISCONNECTED -> {
                if (prefs.guardModeArmed || GuardModeManager.isArmed) {
                    GuardModeManager.onChargerUnplugged(context)
                } else if (prefs.ambientPowerRules) {
                    val (pct, _) = DeviceControlHelper.getBatteryInfo(context)
                    if (pct >= 0) {
                        JarvisApp.instance.tts.speak("Charger disconnected. Battery at $pct percent.", flush = false)
                    }
                }
            }
            Intent.ACTION_BATTERY_LOW -> {
                if (prefs.ambientPowerRules) {
                    DeviceControlHelper.adjustBrightness(context, -25)
                    JarvisApp.instance.tts.speak(
                        "Warning, battery is low. Lowering brightness to save power.",
                        flush = false
                    )
                }
            }
            ACTION_REMINDER -> {
                val text = intent.getStringExtra(EXTRA_REMINDER_TEXT) ?: "Jarvis reminder!"
                showReminderNotification(context, text)
                JarvisApp.instance.tts.speak("Reminder: $text", flush = true)
            }
        }
    }

    private fun showReminderNotification(context: Context, text: String) {
        try {
            val notif = NotificationCompat.Builder(context, JarvisApp.CHANNEL_BALL_SERVICE)
                .setSmallIcon(R.drawable.ic_jarvis_ball)
                .setContentTitle("Jarvis Reminder")
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context)
                .notify((System.currentTimeMillis() and 0x7FFF).toInt(), notif)
        } catch (_: Exception) {
        }
    }

    companion object {
        const val ACTION_REMINDER = "com.jarvis.assistant.action.REMINDER"
        const val EXTRA_REMINDER_TEXT = "reminder_text"

        fun scheduleReminder(context: Context, delayMs: Long, text: String): Boolean {
            return try {
                val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val intent = Intent(context, PowerEventsReceiver::class.java).apply {
                    action = ACTION_REMINDER
                    putExtra(EXTRA_REMINDER_TEXT, text)
                }
                val reqCode = (System.currentTimeMillis() and 0x7FFF).toInt()
                val pi = PendingIntent.getBroadcast(
                    context,
                    reqCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val triggerAt = System.currentTimeMillis() + delayMs
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
