package com.jarvis.assistant.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.PreferencesManager

object EmergencySosHelper {

    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    var isSosActive: Boolean = false
        private set

    private var morseRunnable: Runnable? = null
    private var morseStep = 0
    private var ringtone: Ringtone? = null

    // Morse code pattern for SOS (... --- ...): pairs of (torchOn, durationMs)
    private val sosPattern = listOf(
        true to 180L, false to 180L,
        true to 180L, false to 180L,
        true to 180L, false to 420L,
        true to 520L, false to 180L,
        true to 520L, false to 180L,
        true to 520L, false to 420L,
        true to 180L, false to 180L,
        true to 180L, false to 180L,
        true to 180L, false to 900L
    )

    fun triggerSos(context: Context, prefs: PreferencesManager): String {
        val appCtx = context.applicationContext
        isSosActive = true

        startMorseFlashlight(appCtx)
        startAlarmSiren(appCtx)

        val contact = prefs.emergencyContact.trim()
        val location = getBestOfflineLocation(appCtx)
        val locText = if (location != null) {
            "https://maps.google.com/?q=${location.latitude},${location.longitude}"
        } else {
            "GPS location unavailable"
        }

        if (contact.isNotEmpty()) {
            val smsSent = sendOfflineSms(
                appCtx,
                contact,
                "EMERGENCY SOS from Jarvis! I need help. My location: $locText"
            )
            return if (smsSent) {
                "Emergency SOS activated. Offline SMS sent with location to $contact. Say stop SOS to cancel."
            } else {
                "Emergency SOS alarm and light activated. Grant SMS permission to text $contact."
            }
        }
        return "Emergency SOS alarm and flashlight activated. Add an emergency contact in Settings to send SMS."
    }

    fun stopSos(context: Context): String {
        isSosActive = false
        morseRunnable?.let { handler.removeCallbacks(it) }
        morseRunnable = null
        DeviceControlHelper.setFlashlight(context.applicationContext, false)
        stopAlarmSiren()
        return "Emergency SOS stopped."
    }

    private fun startMorseFlashlight(context: Context) {
        morseRunnable?.let { handler.removeCallbacks(it) }
        morseStep = 0
        val runnable = object : Runnable {
            override fun run() {
                if (!isSosActive) {
                    DeviceControlHelper.setFlashlight(context, false)
                    return
                }
                val (on, dur) = sosPattern[morseStep % sosPattern.size]
                DeviceControlHelper.setFlashlight(context, on)
                morseStep++
                handler.postDelayed(this, dur)
            }
        }
        morseRunnable = runnable
        handler.post(runnable)
    }

    fun startAlarmSiren(context: Context) {
        try {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxAlarm = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            audio.setStreamVolume(AudioManager.STREAM_ALARM, maxAlarm, 0)

            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone?.stop()
            ringtone = RingtoneManager.getRingtone(context, uri)?.also { r ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    r.isLooping = true
                }
                r.play()
            }
        } catch (_: Exception) {
        }
    }

    fun stopAlarmSiren() {
        try {
            ringtone?.stop()
        } catch (_: Exception) {
        } finally {
            ringtone = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun getBestOfflineLocation(context: Context): Location? {
        val fineOk = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseOk = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!fineOk && !coarseOk) return null

        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val providers = lm.getProviders(true)
            var best: Location? = null
            for (p in providers) {
                val loc = lm.getLastKnownLocation(p) ?: continue
                if (best == null || loc.accuracy < best.accuracy) {
                    best = loc
                }
            }
            best
        } catch (_: Exception) {
            null
        }
    }

    private fun sendOfflineSms(context: Context, number: String, message: String): Boolean {
        val smsOk = ContextCompat.checkSelfPermission(
            context, Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED
        if (!smsOk) return false

        return try {
            val sms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            val parts = sms.divideMessage(message)
            sms.sendMultipartTextMessage(number, null, parts, null, null)
            true
        } catch (_: Exception) {
            false
        }
    }
}
