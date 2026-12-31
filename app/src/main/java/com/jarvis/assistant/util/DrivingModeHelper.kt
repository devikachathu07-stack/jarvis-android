package com.jarvis.assistant.util

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.PreferencesManager

object DrivingModeHelper {

    private val CAR_KEYWORDS = listOf(
        "car", "audio", "handsfree", "hands-free", "headunit", "stereo", "media",
        "multimedia", "pioneer", "kenwood", "alpine", "sony", "jbl", "clarion",
        "toyota", "honda", "nissan", "suzuki", "mazda", "kia", "hyundai", "mitsubishi",
        "ford", "bmw", "benz", "mercedes", "audi", "vw", "volkswagen", "subaru", "byd",
        "my car", "bt-", "car bt", "sync", "uconnect", "carplay"
    )

    fun hasBluetoothConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    fun activateDrivingMode(context: Context, prefs: PreferencesManager): String {
        prefs.drivingModeActive = true

        // 1. Raise media volume to 95%
        DeviceControlHelper.setVolumePercent(context, 95)

        // 2. Smart Bluetooth connect to paired car device
        val btSummary = connectToCarBluetooth(context, prefs.carBluetoothName)

        // 3. Open Google Maps
        val mapsOpened = openGoogleMaps(context)
        val mapsText = if (mapsOpened) "Google Maps opened." else "Google Maps not found."

        return "Driving mode enabled. Volume set to 95 percent, WhatsApp auto-read is on. $btSummary $mapsText"
    }

    fun deactivateDrivingMode(prefs: PreferencesManager): String {
        prefs.drivingModeActive = false
        return "Driving mode turned off. WhatsApp auto-read is now paused."
    }

    @SuppressLint("MissingPermission")
    private fun connectToCarBluetooth(context: Context, savedCarName: String): String {
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = btManager?.adapter ?: run {
            @Suppress("DEPRECATION")
            BluetoothAdapter.getDefaultAdapter()
        }

        if (adapter == null) {
            return "Bluetooth is not available on this device."
        }

        if (!hasBluetoothConnectPermission(context)) {
            DeviceControlHelper.openBluetoothSettings(context)
            return "Grant Bluetooth permission in Jarvis to auto-connect your car."
        }

        if (!adapter.isEnabled) {
            // Android 13+ requires user confirmation to turn Bluetooth on
            val enableIntent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = DeviceControlHelper.safeStartActivity(context, enableIntent)
            if (!launched) {
                DeviceControlHelper.openBluetoothSettings(context)
            }
            return "Please tap Allow to turn on Bluetooth for your car."
        }

        val bonded: Set<BluetoothDevice> = try {
            adapter.bondedDevices ?: emptySet()
        } catch (_: SecurityException) {
            DeviceControlHelper.openBluetoothSettings(context)
            return "Bluetooth permission needed to see paired devices."
        }

        val carDevice = findCarDevice(bonded, savedCarName)
        if (carDevice == null) {
            DeviceControlHelper.openBluetoothSettings(context)
            return "No paired car Bluetooth found. Pick your car in Bluetooth settings."
        }

        val deviceName = try {
            carDevice.name ?: "Car Bluetooth"
        } catch (_: SecurityException) {
            "Car Bluetooth"
        }

        val requested = tryConnectBluetoothProfiles(context, adapter, carDevice)
        return if (requested) {
            "Connecting to $deviceName."
        } else {
            DeviceControlHelper.openBluetoothSettings(context)
            "Opened Bluetooth settings to connect to $deviceName."
        }
    }

    @SuppressLint("MissingPermission")
    private fun findCarDevice(bonded: Set<BluetoothDevice>, savedName: String): BluetoothDevice? {
        if (bonded.isEmpty()) return null
        val target = savedName.trim().lowercase()

        // 1. Exact/substring match on user's saved Car Bluetooth Name
        if (target.isNotEmpty()) {
            bonded.firstOrNull { dev ->
                val n = dev.name?.lowercase().orEmpty()
                n == target || n.contains(target) || target.contains(n)
            }?.let { return it }
        }

        // 2. Smart auto-match on common car stereo keywords
        bonded.firstOrNull { dev ->
            val n = dev.name?.lowercase().orEmpty()
            CAR_KEYWORDS.any { kw -> n.contains(kw) }
        }?.let { return it }

        // 3. Fallback: if only 1 audio device paired, pick it
        return bonded.singleOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun tryConnectBluetoothProfiles(
        context: Context,
        adapter: BluetoothAdapter,
        device: BluetoothDevice
    ): Boolean {
        var invokedAny = false
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                try {
                    val connectMethod = proxy.javaClass.getMethod("connect", BluetoothDevice::class.java)
                    connectMethod.isAccessible = true
                    connectMethod.invoke(proxy, device)
                } catch (_: Exception) {
                    // Android 13+/OEM may block hidden connect API; fallback handled below
                } finally {
                    try {
                        adapter.closeProfileProxy(profile, proxy)
                    } catch (_: Exception) {
                    }
                }
            }

            override fun onServiceDisconnected(profile: Int) {}
        }

        try {
            if (adapter.getProfileProxy(context, listener, BluetoothProfile.A2DP)) {
                invokedAny = true
            }
            if (adapter.getProfileProxy(context, listener, BluetoothProfile.HEADSET)) {
                invokedAny = true
            }
        } catch (_: Exception) {
            invokedAny = false
        }
        return invokedAny
    }

    private fun openGoogleMaps(context: Context): Boolean {
        val pm = context.packageManager
        val launch = pm.getLaunchIntentForPackage("com.google.android.apps.maps")
        if (launch != null) {
            return DeviceControlHelper.safeStartActivity(context, launch)
        }
        val opened = DeviceControlHelper.openAppByQuery(context, "maps")
        return opened != null
    }
}
