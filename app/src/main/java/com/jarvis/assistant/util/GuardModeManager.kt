package com.jarvis.assistant.util

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import com.jarvis.assistant.JarvisApp
import kotlin.math.sqrt

object GuardModeManager : SensorEventListener {

    private var sensorManager: SensorManager? = null
    private var appContext: Context? = null
    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    var isArmed: Boolean = false
        private set

    @Volatile
    var isAlarmTriggered: Boolean = false
        private set

    private var armedAtMs = 0L
    private var baselineMagnitude = 9.81f
    private var strobeOn = false

    private val strobeRunnable = object : Runnable {
        override fun run() {
            val ctx = appContext ?: return
            if (!isAlarmTriggered) {
                DeviceControlHelper.setFlashlight(ctx, false)
                return
            }
            strobeOn = !strobeOn
            DeviceControlHelper.setFlashlight(ctx, strobeOn)
            handler.postDelayed(this, 220L)
        }
    }

    fun arm(context: Context): String {
        val ctx = context.applicationContext
        appContext = ctx
        isArmed = true
        isAlarmTriggered = false
        armedAtMs = System.currentTimeMillis()
        JarvisApp.instance.prefs.guardModeArmed = true

        sensorManager = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accel = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accel != null) {
            sensorManager?.registerListener(this, accel, SensorManager.SENSOR_DELAY_NORMAL)
        }
        return "Guard mode armed in 4 seconds. I will alarm if the phone is moved or unplugged."
    }

    fun disarm(context: Context): String {
        val ctx = context.applicationContext
        isArmed = false
        isAlarmTriggered = false
        JarvisApp.instance.prefs.guardModeArmed = false
        handler.removeCallbacks(strobeRunnable)
        DeviceControlHelper.setFlashlight(ctx, false)
        EmergencySosHelper.stopAlarmSiren()
        try {
            sensorManager?.unregisterListener(this)
        } catch (_: Exception) {
        }
        return "Guard mode disarmed."
    }

    fun onChargerUnplugged(context: Context) {
        if (!isArmed && !JarvisApp.instance.prefs.guardModeArmed) return
        if (System.currentTimeMillis() - armedAtMs < 4_000L) return
        appContext = context.applicationContext
        triggerAlarm("Warning! Charger unplugged. Put the phone down!")
    }

    private fun triggerAlarm(warningSpeech: String) {
        if (isAlarmTriggered) return
        val ctx = appContext ?: return
        isAlarmTriggered = true
        EmergencySosHelper.startAlarmSiren(ctx)
        handler.post(strobeRunnable)
        JarvisApp.instance.tts.speak(warningSpeech, flush = true)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || !isArmed || isAlarmTriggered) return
        // Give user 4 seconds to place phone down calmly
        if (System.currentTimeMillis() - armedAtMs < 4_000L) {
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]
            baselineMagnitude = sqrt(x * x + y * y + z * z)
            return
        }
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val mag = sqrt(x * x + y * y + z * z)
        val delta = kotlin.math.abs(mag - baselineMagnitude)
        if (delta > 3.2f) {
            triggerAlarm("Warning! Unauthorized movement detected. Put the phone down!")
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
