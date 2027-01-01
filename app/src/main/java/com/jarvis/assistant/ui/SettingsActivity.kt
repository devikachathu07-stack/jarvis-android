package com.jarvis.assistant.ui

import android.content.Intent
import android.os.Bundle
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.jarvis.assistant.JarvisApp
import com.jarvis.assistant.databinding.ActivitySettingsBinding
import com.jarvis.assistant.service.FloatingBallService
import com.jarvis.assistant.util.DeviceControlHelper
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val prefs = JarvisApp.instance.prefs

        binding.toolbarSettings.setNavigationOnClickListener { finish() }

        // Ball size slider (44dp - 84dp)
        binding.seekSize.max = 40
        binding.seekSize.progress = prefs.ballSizeDp - 44
        binding.tvSizeValue.text = "${prefs.ballSizeDp} dp"
        binding.seekSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val dpVal = 44 + progress
                prefs.ballSizeDp = dpVal
                binding.tvSizeValue.text = "$dpVal dp"
                notifyServiceRefresh()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // Ball opacity slider (35% - 100%)
        binding.seekOpacity.max = 65
        binding.seekOpacity.progress = prefs.ballOpacityPercent - 35
        binding.tvOpacityValue.text = "${prefs.ballOpacityPercent}%"
        binding.seekOpacity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val pct = 35 + progress
                prefs.ballOpacityPercent = pct
                binding.tvOpacityValue.text = "$pct%"
                notifyServiceRefresh()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // Toggles
        binding.switchSnap.isChecked = prefs.snapToEdge
        binding.switchSnap.setOnCheckedChangeListener { _, checked ->
            prefs.snapToEdge = checked
        }

        binding.switchTts.isChecked = prefs.ttsEnabled
        binding.switchTts.setOnCheckedChangeListener { _, checked ->
            prefs.ttsEnabled = checked
        }

        binding.switchOffline.isChecked = prefs.preferOfflineSpeech
        binding.switchOffline.setOnCheckedChangeListener { _, checked ->
            prefs.preferOfflineSpeech = checked
        }

        binding.switchAlwaysListen.isChecked = prefs.alwaysListenEnabled
        binding.switchAlwaysListen.setOnCheckedChangeListener { _, checked ->
            prefs.alwaysListenEnabled = checked
            notifyServiceRefresh()
        }

        binding.switchMediaGuard.isChecked = prefs.mediaGuardEnabled
        binding.switchMediaGuard.setOnCheckedChangeListener { _, checked ->
            prefs.mediaGuardEnabled = checked
        }

        binding.switchAiBrain.isChecked = prefs.aiBrainEnabled
        binding.switchAiBrain.setOnCheckedChangeListener { _, checked ->
            prefs.aiBrainEnabled = checked
        }

        binding.etGeminiApiKey.setText(prefs.geminiApiKey)
        binding.etGeminiModel.setText(prefs.geminiModel)
        binding.btnSaveAiKey.setOnClickListener {
            val key = binding.etGeminiApiKey.text?.toString()?.trim().orEmpty()
            val model = binding.etGeminiModel.text?.toString()?.trim()
                .orEmpty()
                .ifEmpty { com.jarvis.assistant.util.GeminiAiClient.DEFAULT_MODEL }
            prefs.geminiApiKey = key
            prefs.geminiModel = model
            binding.etGeminiModel.setText(model)
            Toast.makeText(
                this,
                if (key.isEmpty()) "Gemini API key cleared." else "Saved key & model ($model)!",
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.btnTestAiKey.setOnClickListener {
            val key = binding.etGeminiApiKey.text?.toString()?.trim().orEmpty()
            val model = binding.etGeminiModel.text?.toString()?.trim()
                .orEmpty()
                .ifEmpty { com.jarvis.assistant.util.GeminiAiClient.DEFAULT_MODEL }
            if (key.isEmpty()) {
                binding.tvAiTestStatus.text = "Paste your Gemini API key first."
                return@setOnClickListener
            }
            prefs.geminiApiKey = key
            prefs.geminiModel = model
            binding.btnTestAiKey.isEnabled = false
            binding.tvAiTestStatus.text = "Testing $model..."
            lifecycleScope.launch {
                val res = com.jarvis.assistant.util.GeminiAiClient.testConnection(key, model)
                binding.btnTestAiKey.isEnabled = true
                res.onSuccess { reply ->
                    binding.tvAiTestStatus.setTextColor(getColor(com.jarvis.assistant.R.color.jarvis_green))
                    binding.tvAiTestStatus.text = "SUCCESS: $reply"
                }.onFailure { err ->
                    binding.tvAiTestStatus.setTextColor(getColor(com.jarvis.assistant.R.color.jarvis_amber))
                    binding.tvAiTestStatus.text = "ERROR: ${err.message}"
                }
            }
        }

        binding.etCarBluetoothName.setText(prefs.carBluetoothName)
        binding.btnSaveCarBt.setOnClickListener {
            val carName = binding.etCarBluetoothName.text?.toString()?.trim().orEmpty()
            prefs.carBluetoothName = carName
            Toast.makeText(
                this,
                if (carName.isEmpty()) "Car Bluetooth set to auto-detect." else "Saved car BT: $carName",
                Toast.LENGTH_SHORT
            ).show()
        }

        // HUD Ball Themes
        val applyTheme: (String) -> Unit = { theme ->
            prefs.ballTheme = theme
            notifyServiceRefresh()
            Toast.makeText(this, "Theme switched to ${theme.uppercase()}", Toast.LENGTH_SHORT).show()
        }
        binding.btnThemeCyan.setOnClickListener { applyTheme("cyan") }
        binding.btnThemeCrimson.setOnClickListener { applyTheme("crimson") }
        binding.btnThemeEmerald.setOnClickListener { applyTheme("emerald") }
        binding.btnThemeStealth.setOnClickListener { applyTheme("stealth") }

        binding.switchPowerRules.isChecked = prefs.ambientPowerRules
        binding.switchPowerRules.setOnCheckedChangeListener { _, checked ->
            prefs.ambientPowerRules = checked
        }

        binding.etEmergencyContact.setText(prefs.emergencyContact)
        binding.btnSaveSosContact.setOnClickListener {
            val num = binding.etEmergencyContact.text?.toString()?.trim().orEmpty()
            prefs.emergencyContact = num
            Toast.makeText(
                this,
                if (num.isEmpty()) "Emergency contact cleared." else "Saved SOS contact: $num",
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.btnSaveMacro.setOnClickListener {
            val name = binding.etMacroName.text?.toString()?.trim().orEmpty()
            val rawSteps = binding.etMacroSteps.text?.toString()?.trim().orEmpty()
            val steps = rawSteps.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            if (name.isEmpty() || steps.isEmpty()) {
                Toast.makeText(this, "Enter macro name and comma-separated steps.", Toast.LENGTH_SHORT).show()
            } else {
                com.jarvis.assistant.data.MacroRepository.saveMacro(this, name, steps)
                Toast.makeText(this, "Saved macro \"$name\" (${steps.size} steps)!", Toast.LENGTH_SHORT).show()
                binding.etMacroName.setText("")
                binding.etMacroSteps.setText("")
            }
        }

        // Jarvis v3.1.0 Iron Man Suite (Optional Extras)
        prefs.applyV31DefaultsIfNeeded()
        binding.switchResponsePopup.isChecked = prefs.responsePopupEnabled
        binding.switchResponsePopup.setOnCheckedChangeListener { _, checked ->
            prefs.responsePopupEnabled = checked
            notifyServiceRefresh()
        }

        binding.switchDynamicIsland.isChecked = prefs.dynamicIslandEnabled
        binding.switchDynamicIsland.setOnCheckedChangeListener { _, checked ->
            prefs.dynamicIslandEnabled = checked
            notifyServiceRefresh()
        }

        binding.switchAirGestures.isChecked = prefs.airGesturesEnabled
        binding.switchAirGestures.setOnCheckedChangeListener { _, checked ->
            prefs.airGesturesEnabled = checked
            notifyServiceRefresh()
        }

        binding.etPassphrase.setText(prefs.secretPassphrase)
        binding.btnSavePassphrase.setOnClickListener {
            val phrase = binding.etPassphrase.text?.toString()?.trim().orEmpty()
            prefs.secretPassphrase = phrase
            Toast.makeText(
                this,
                if (phrase.isEmpty()) "Passphrase lock disabled." else "Secret passphrase saved!",
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.etPcBridgeUrl.setText(prefs.pcBridgeUrl)
        binding.etPcBridgePin.setText(prefs.pcBridgePin)
        binding.btnSavePcBridge.setOnClickListener {
            prefs.pcBridgeUrl = binding.etPcBridgeUrl.text?.toString()?.trim().orEmpty()
            prefs.pcBridgePin = binding.etPcBridgePin.text?.toString()?.trim().orEmpty()
            Toast.makeText(this, "PC Remote Bridge settings saved!", Toast.LENGTH_SHORT).show()
        }
        binding.btnTestPcBridge.setOnClickListener {
            val url = binding.etPcBridgeUrl.text?.toString()?.trim().orEmpty()
            val pin = binding.etPcBridgePin.text?.toString()?.trim().orEmpty()
            prefs.pcBridgeUrl = url
            prefs.pcBridgePin = pin
            lifecycleScope.launch {
                val res = com.jarvis.assistant.util.PcBridgeClient.sendCommand(url, "ping", "", pin)
                val msg = res.getOrElse { it.message ?: "PC unreachable." }
                Toast.makeText(this@SettingsActivity, msg, Toast.LENGTH_LONG).show()
            }
        }

        binding.switchAutoSendWa.isChecked = prefs.autoSendWhatsApp
        binding.switchAutoSendWa.setOnCheckedChangeListener { _, checked ->
            prefs.autoSendWhatsApp = checked
        }

        binding.switchDoubleTap.isChecked = prefs.doubleTapVoice
        binding.switchDoubleTap.setOnCheckedChangeListener { _, checked ->
            prefs.doubleTapVoice = checked
        }

        binding.switchLongPress.isChecked = prefs.longPressVoice
        binding.switchLongPress.setOnCheckedChangeListener { _, checked ->
            prefs.longPressVoice = checked
        }

        binding.switchHaptic.isChecked = prefs.hapticFeedback
        binding.switchHaptic.setOnCheckedChangeListener { _, checked ->
            prefs.hapticFeedback = checked
        }

        binding.switchBoot.isChecked = prefs.autoStartOnBoot
        binding.switchBoot.setOnCheckedChangeListener { _, checked ->
            prefs.autoStartOnBoot = checked
        }

        // GitHub repo slug for APK updates
        binding.etGithubRepo.setText(prefs.githubRepo)
        binding.btnSaveRepo.setOnClickListener {
            val slug = binding.etGithubRepo.text?.toString()?.trim().orEmpty()
            if (slug.contains("/")) {
                prefs.githubRepo = slug
                Toast.makeText(this, "Saved GitHub repo: $slug", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Use format: owner/repo", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnDownloadOfflineVoice.setOnClickListener {
            DeviceControlHelper.openOfflineSpeechSettings(this)
        }
    }

    private fun notifyServiceRefresh() {
        FloatingBallService.instance?.let {
            startService(
                Intent(this, FloatingBallService::class.java).apply {
                    action = FloatingBallService.ACTION_REFRESH
                }
            )
        }
    }
}
