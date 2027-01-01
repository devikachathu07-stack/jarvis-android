package com.jarvis.assistant.data

import android.content.Context
import android.content.SharedPreferences

class PreferencesManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var ballSizeDp: Int
        get() = prefs.getInt(KEY_BALL_SIZE, 58)
        set(value) = prefs.edit().putInt(KEY_BALL_SIZE, value.coerceIn(44, 84)).apply()

    var ballOpacityPercent: Int
        get() = prefs.getInt(KEY_BALL_OPACITY, 92)
        set(value) = prefs.edit().putInt(KEY_BALL_OPACITY, value.coerceIn(35, 100)).apply()

    var snapToEdge: Boolean
        get() = prefs.getBoolean(KEY_SNAP_TO_EDGE, true)
        set(value) = prefs.edit().putBoolean(KEY_SNAP_TO_EDGE, value).apply()

    var ttsEnabled: Boolean
        get() = prefs.getBoolean(KEY_TTS_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_TTS_ENABLED, value).apply()

    var autoSendWhatsApp: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SEND_WA, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_SEND_WA, value).apply()

    var autoStartOnBoot: Boolean
        get() = prefs.getBoolean(KEY_AUTO_START_BOOT, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_START_BOOT, value).apply()

    var preferOfflineSpeech: Boolean
        get() = prefs.getBoolean(KEY_PREFER_OFFLINE, true)
        set(value) = prefs.edit().putBoolean(KEY_PREFER_OFFLINE, value).apply()

    var alwaysListenEnabled: Boolean
        get() = prefs.getBoolean(KEY_ALWAYS_LISTEN, true)
        set(value) = prefs.edit().putBoolean(KEY_ALWAYS_LISTEN, value).apply()

    var mediaGuardEnabled: Boolean
        get() = prefs.getBoolean(KEY_MEDIA_GUARD, true)
        set(value) = prefs.edit().putBoolean(KEY_MEDIA_GUARD, value).apply()

    var aiBrainEnabled: Boolean
        get() = prefs.getBoolean(KEY_AI_BRAIN_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_AI_BRAIN_ENABLED, value).apply()

    var geminiApiKey: String
        get() = prefs.getString(KEY_GEMINI_API_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_GEMINI_API_KEY, value.trim()).apply()

    var geminiModel: String
        get() = prefs.getString(KEY_GEMINI_MODEL, com.jarvis.assistant.util.GeminiAiClient.DEFAULT_MODEL)
            ?: com.jarvis.assistant.util.GeminiAiClient.DEFAULT_MODEL
        set(value) = prefs.edit().putString(
            KEY_GEMINI_MODEL,
            value.trim().ifEmpty { com.jarvis.assistant.util.GeminiAiClient.DEFAULT_MODEL }
        ).apply()

    var carBluetoothName: String
        get() = prefs.getString(KEY_CAR_BT_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CAR_BT_NAME, value.trim()).apply()

    var drivingModeActive: Boolean
        get() = prefs.getBoolean(KEY_DRIVING_MODE_ACTIVE, false)
        set(value) = prefs.edit().putBoolean(KEY_DRIVING_MODE_ACTIVE, value).apply()

    var emergencyContact: String
        get() = prefs.getString(KEY_EMERGENCY_CONTACT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_EMERGENCY_CONTACT, value.trim()).apply()

    var ballTheme: String
        get() = prefs.getString(KEY_BALL_THEME, "cyan") ?: "cyan"
        set(value) = prefs.edit().putString(KEY_BALL_THEME, value.lowercase()).apply()

    var ambientPowerRules: Boolean
        get() = prefs.getBoolean(KEY_AMBIENT_POWER_RULES, true)
        set(value) = prefs.edit().putBoolean(KEY_AMBIENT_POWER_RULES, value).apply()

    var guardModeArmed: Boolean
        get() = prefs.getBoolean(KEY_GUARD_MODE_ARMED, false)
        set(value) = prefs.edit().putBoolean(KEY_GUARD_MODE_ARMED, value).apply()

    var airGesturesEnabled: Boolean
        get() = prefs.getBoolean(KEY_AIR_GESTURES, false)
        set(value) = prefs.edit().putBoolean(KEY_AIR_GESTURES, value).apply()

    var dynamicIslandEnabled: Boolean
        get() = prefs.getBoolean(KEY_DYNAMIC_ISLAND, false)
        set(value) = prefs.edit().putBoolean(KEY_DYNAMIC_ISLAND, value).apply()

    var responsePopupEnabled: Boolean
        get() = prefs.getBoolean(KEY_RESPONSE_POPUP, false)
        set(value) = prefs.edit().putBoolean(KEY_RESPONSE_POPUP, value).apply()

    fun applyV31DefaultsIfNeeded() {
        if (!prefs.getBoolean(KEY_V31_CLEAN_DEFAULTS, false)) {
            prefs.edit()
                .putBoolean(KEY_DYNAMIC_ISLAND, false)
                .putBoolean(KEY_RESPONSE_POPUP, false)
                .putBoolean(KEY_V31_CLEAN_DEFAULTS, true)
                .apply()
        }
    }

    var secretPassphrase: String
        get() = prefs.getString(KEY_SECRET_PASSPHRASE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SECRET_PASSPHRASE, value.trim().lowercase()).apply()

    var pcBridgeUrl: String
        get() = prefs.getString(KEY_PC_BRIDGE_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PC_BRIDGE_URL, value.trim()).apply()

    var pcBridgePin: String
        get() = prefs.getString(KEY_PC_BRIDGE_PIN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PC_BRIDGE_PIN, value.trim()).apply()

    var ballX: Int
        get() = prefs.getInt(KEY_BALL_X, -1)
        set(value) = prefs.edit().putInt(KEY_BALL_X, value).apply()

    var ballY: Int
        get() = prefs.getInt(KEY_BALL_Y, 360)
        set(value) = prefs.edit().putInt(KEY_BALL_Y, value).apply()

    var ballRunning: Boolean
        get() = prefs.getBoolean(KEY_BALL_RUNNING, false)
        set(value) = prefs.edit().putBoolean(KEY_BALL_RUNNING, value).apply()

    var longPressVoice: Boolean
        get() = prefs.getBoolean(KEY_LONG_PRESS_VOICE, true)
        set(value) = prefs.edit().putBoolean(KEY_LONG_PRESS_VOICE, value).apply()

    var doubleTapVoice: Boolean
        get() = prefs.getBoolean(KEY_DOUBLE_TAP_VOICE, true)
        set(value) = prefs.edit().putBoolean(KEY_DOUBLE_TAP_VOICE, value).apply()

    var hapticFeedback: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true)
        set(value) = prefs.edit().putBoolean(KEY_HAPTIC_FEEDBACK, value).apply()

    var lastCommand: String
        get() = prefs.getString(KEY_LAST_COMMAND, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_COMMAND, value).apply()

    var lastResponse: String
        get() = prefs.getString(KEY_LAST_RESPONSE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_RESPONSE, value).apply()

    var githubRepo: String
        get() = prefs.getString(KEY_GITHUB_REPO, DEFAULT_GITHUB_REPO) ?: DEFAULT_GITHUB_REPO
        set(value) = prefs.edit().putString(KEY_GITHUB_REPO, value.trim()).apply()

    companion object {
        const val PREFS_NAME = "jarvis_prefs"
        const val DEFAULT_GITHUB_REPO = "devikachathu07-stack/jarvis-android"
        private const val KEY_BALL_SIZE = "ball_size_dp"
        private const val KEY_BALL_OPACITY = "ball_opacity_percent"
        private const val KEY_SNAP_TO_EDGE = "snap_to_edge"
        private const val KEY_TTS_ENABLED = "tts_enabled"
        private const val KEY_AUTO_SEND_WA = "auto_send_wa"
        private const val KEY_AUTO_START_BOOT = "auto_start_boot"
        private const val KEY_PREFER_OFFLINE = "prefer_offline"
        private const val KEY_ALWAYS_LISTEN = "always_listen"
        private const val KEY_MEDIA_GUARD = "media_guard_enabled"
        private const val KEY_AI_BRAIN_ENABLED = "ai_brain_enabled"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_CAR_BT_NAME = "car_bt_name"
        private const val KEY_DRIVING_MODE_ACTIVE = "driving_mode_active"
        private const val KEY_EMERGENCY_CONTACT = "emergency_contact"
        private const val KEY_BALL_THEME = "ball_theme"
        private const val KEY_AMBIENT_POWER_RULES = "ambient_power_rules"
        private const val KEY_GUARD_MODE_ARMED = "guard_mode_armed"
        private const val KEY_AIR_GESTURES = "air_gestures_enabled"
        private const val KEY_DYNAMIC_ISLAND = "dynamic_island_enabled"
        private const val KEY_RESPONSE_POPUP = "response_popup_enabled"
        private const val KEY_V31_CLEAN_DEFAULTS = "v31_clean_defaults_applied"
        private const val KEY_SECRET_PASSPHRASE = "secret_passphrase"
        private const val KEY_PC_BRIDGE_URL = "pc_bridge_url"
        private const val KEY_PC_BRIDGE_PIN = "pc_bridge_pin"
        private const val KEY_BALL_X = "ball_x"
        private const val KEY_BALL_Y = "ball_y"
        private const val KEY_BALL_RUNNING = "ball_running"
        private const val KEY_LONG_PRESS_VOICE = "long_press_voice"
        private const val KEY_DOUBLE_TAP_VOICE = "double_tap_voice"
        private const val KEY_HAPTIC_FEEDBACK = "haptic_feedback"
        private const val KEY_LAST_COMMAND = "last_command"
        private const val KEY_LAST_RESPONSE = "last_response"
        private const val KEY_GITHUB_REPO = "github_repo"
    }
}
