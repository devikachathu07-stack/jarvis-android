package com.jarvis.assistant.util

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent
import com.jarvis.assistant.service.VoiceControlAccessibilityService
import com.jarvis.assistant.service.WhatsAppNotificationListener

object DeviceControlHelper {

    @Volatile
    private var flashlightOn = false

    fun isFlashlightOn(): Boolean = flashlightOn

    fun setFlashlight(context: Context, enable: Boolean): Boolean {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            cm.setTorchMode(cameraId, enable)
            flashlightOn = enable
            true
        } catch (_: Exception) {
            false
        }
    }

    fun toggleFlashlight(context: Context): Boolean {
        val target = !flashlightOn
        return if (setFlashlight(context, target)) target else flashlightOn
    }

    fun adjustVolume(context: Context, direction: Int, steps: Int = 2): Int {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        repeat(steps.coerceAtLeast(1)) {
            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                direction,
                AudioManager.FLAG_SHOW_UI
            )
        }
        val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return (current * 100) / max
    }

    fun setVolumePercent(context: Context, percent: Int): Int {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val clamped = percent.coerceIn(0, 100)
        val target = ((max * clamped) / 100.0).toInt().coerceIn(0, max)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
        return clamped
    }

    fun toggleMute(context: Context): Boolean {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        return if (current > 0) {
            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_MUTE,
                AudioManager.FLAG_SHOW_UI
            )
            true
        } else {
            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_UNMUTE,
                AudioManager.FLAG_SHOW_UI
            )
            false
        }
    }

    fun setMute(context: Context, mute: Boolean) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val flag = if (mute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, flag, AudioManager.FLAG_SHOW_UI)
    }

    fun adjustBrightness(context: Context, deltaPercent: Int): Int? {
        if (!Settings.System.canWrite(context)) return null
        return try {
            val cr = context.contentResolver
            Settings.System.putInt(
                cr,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            val current = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
            val delta = (255 * deltaPercent) / 100
            val next = (current + delta).coerceIn(10, 255)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, next)
            (next * 100) / 255
        } catch (_: Exception) {
            null
        }
    }

    fun setBrightnessPercent(context: Context, percent: Int): Int? {
        if (!Settings.System.canWrite(context)) return null
        return try {
            val cr = context.contentResolver
            Settings.System.putInt(
                cr,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            val clamped = percent.coerceIn(5, 100)
            val raw = ((255 * clamped) / 100.0).toInt().coerceIn(10, 255)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, raw)
            clamped
        } catch (_: Exception) {
            null
        }
    }

    fun sendMediaKey(context: Context, keyCode: Int) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    fun getBatteryInfo(context: Context): Pair<Int, Boolean> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return Pair(percent, charging)
    }

    fun openWifiPanel(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        safeStartActivity(context, intent)
    }

    fun openBluetoothSettings(context: Context) {
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        safeStartActivity(context, intent)
    }

    fun openAppByQuery(context: Context, appQuery: String): String? {
        val pm = context.packageManager
        val normalized = appQuery.trim().lowercase()

        // Fast-path known packages
        val directPkg = when (normalized) {
            "whatsapp", "whats app", "wa" -> findInstalledPackage(
                pm, listOf("com.whatsapp", "com.whatsapp.w4b")
            )
            "youtube", "you tube", "yt" -> findInstalledPackage(
                pm, listOf("com.google.android.youtube")
            )
            "youtube music", "yt music" -> findInstalledPackage(
                pm, listOf("com.google.android.apps.youtube.music")
            )
            else -> null
        }
        if (directPkg != null) {
            val launch = pm.getLaunchIntentForPackage(directPkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                safeStartActivity(context, launch)
                return when (directPkg) {
                    "com.whatsapp" -> "WhatsApp"
                    "com.whatsapp.w4b" -> "WhatsApp Business"
                    "com.google.android.youtube" -> "YouTube"
                    else -> appQuery
                }
            }
        }

        // Dynamic scan across all launchable apps
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        var bestLabel: String? = null
        var bestPkg: String? = null
        var bestScore = -1

        for (info in apps) {
            val label = info.loadLabel(pm).toString()
            val lower = label.lowercase()
            val score = when {
                lower == normalized -> 100
                lower.startsWith(normalized) -> 80
                lower.contains(normalized) -> 60
                normalized.contains(lower) && lower.length >= 3 -> 45
                else -> -1
            }
            if (score > bestScore) {
                bestScore = score
                bestLabel = label
                bestPkg = info.activityInfo.packageName
                if (score == 100) break
            }
        }

        return if (bestPkg != null) {
            val launch = pm.getLaunchIntentForPackage(bestPkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                safeStartActivity(context, launch)
                bestLabel
            } else null
        } else null
    }

    private fun findInstalledPackage(pm: PackageManager, candidates: List<String>): String? {
        return candidates.firstOrNull { pkg ->
            try {
                pm.getLaunchIntentForPackage(pkg) != null
            } catch (_: Exception) {
                false
            }
        }
    }

    fun safeStartActivity(context: Context, intent: Intent): Boolean {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        if (VoiceControlAccessibilityService.instance != null) return true
        val expected = "${context.packageName}/${VoiceControlAccessibilityService::class.java.name}"
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        if (WhatsAppNotificationListener.isConnected) return true
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        return flat.contains(context.packageName, ignoreCase = true)
    }

    fun openOfflineSpeechSettings(context: Context) {
        val candidates = listOf(
            Intent().setClassName(
                "com.google.android.googlequicksearchbox",
                "com.google.android.voicesearch.greco3.languagepack.InstallActivity"
            ),
            Intent("com.android.settings.TTS_SETTINGS"),
            Intent(Settings.ACTION_INPUT_METHOD_SETTINGS),
            Intent(Settings.ACTION_LOCALE_SETTINGS)
        )
        for (intent in candidates) {
            if (safeStartActivity(context, intent)) return
        }
    }
}
