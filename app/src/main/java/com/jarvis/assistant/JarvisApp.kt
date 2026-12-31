package com.jarvis.assistant

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.jarvis.assistant.data.PreferencesManager
import com.jarvis.assistant.voice.OfflineTtsManager

class JarvisApp : Application() {

    lateinit var prefs: PreferencesManager
        private set

    lateinit var tts: OfflineTtsManager
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = PreferencesManager(this)
        tts = OfflineTtsManager(this, prefs)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_BALL_SERVICE,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            manager?.createNotificationChannel(channel)
        }
    }

    override fun onTerminate() {
        tts.shutdown()
        super.onTerminate()
    }

    companion object {
        const val CHANNEL_BALL_SERVICE = "jarvis_service_channel"
        lateinit var instance: JarvisApp
            private set
    }
}
