package com.jarvis.assistant.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.jarvis.assistant.JarvisApp
import com.jarvis.assistant.R
import com.jarvis.assistant.commands.CommandExecutor
import com.jarvis.assistant.commands.CommandProcessor
import com.jarvis.assistant.data.NotificationRepository
import com.jarvis.assistant.databinding.ActivityMainBinding
import com.jarvis.assistant.service.FloatingBallService
import com.jarvis.assistant.util.DeviceControlHelper
import com.jarvis.assistant.util.UpdateChecker
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var executor: CommandExecutor

    private val runtimePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        updateStatusCards()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        executor = CommandExecutor(
            context = this,
            prefs = JarvisApp.instance.prefs,
            onHideBall = {
                FloatingBallService.instance?.enterHiddenStandby(announce = false)
                binding.root.postDelayed({ updateStatusCards() }, 200L)
            },
            onGoSleep = {
                FloatingBallService.instance?.enterSleepMode(announce = false)
                binding.root.postDelayed({ updateStatusCards() }, 200L)
            },
            onWakeUp = {
                if (FloatingBallService.instance != null) {
                    FloatingBallService.instance?.wakeUpFromAnyState(announce = false)
                } else if (Settings.canDrawOverlays(this)) {
                    startBallService()
                }
                binding.root.postDelayed({ updateStatusCards() }, 250L)
            }
        )

        setupClickListeners()
        updateStatusCards()
    }

    override fun onResume() {
        super.onResume()
        updateStatusCards()
    }

    private fun setupClickListeners() {
        binding.btnToggleBall.setOnClickListener {
            if (FloatingBallService.instance != null) {
                stopBallService()
            } else {
                startBallService()
            }
        }

        binding.btnTestMic.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Grant Overlay permission first.", Toast.LENGTH_SHORT).show()
                openOverlaySettings()
                return@setOnClickListener
            }
            if (FloatingBallService.instance == null) {
                startBallService()
            }
            val listenIntent = Intent(this, FloatingBallService::class.java).apply {
                action = FloatingBallService.ACTION_LISTEN
            }
            ContextCompat.startForegroundService(this, listenIntent)
        }

        binding.btnRunTextCmd.setOnClickListener {
            val raw = binding.etCommandInput.text?.toString()?.trim().orEmpty()
            if (raw.isEmpty()) {
                Toast.makeText(this, "Enter a command to test.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val cmd = CommandProcessor.parse(raw)
            if (cmd is com.jarvis.assistant.commands.VoiceCommand.Unknown &&
                JarvisApp.instance.prefs.aiBrainEnabled &&
                JarvisApp.instance.prefs.geminiApiKey.isNotBlank()
            ) {
                binding.tvCommandOutput.text = "You: \"$raw\"\nJarvis: Thinking..."
                lifecycleScope.launch {
                    val res = com.jarvis.assistant.util.GeminiAiClient.ask(
                        JarvisApp.instance.prefs.geminiApiKey,
                        raw,
                        JarvisApp.instance.prefs.geminiModel
                    )
                    val reply = res.getOrElse { it.message ?: "AI error." }
                    JarvisApp.instance.prefs.lastCommand = raw
                    JarvisApp.instance.prefs.lastResponse = reply
                    binding.tvCommandOutput.text = "You: \"$raw\"\nJarvis: $reply"
                    JarvisApp.instance.tts.speak(reply)
                }
                return@setOnClickListener
            }
            val result = executor.execute(cmd)
            JarvisApp.instance.prefs.lastCommand = raw
            JarvisApp.instance.prefs.lastResponse = result.message
            binding.tvCommandOutput.text = "You: \"$raw\"\nJarvis: ${result.message}"
            if (result.speak) {
                JarvisApp.instance.tts.speak(result.message)
            }
        }

        // Permission Cards
        binding.rowOverlay.setOnClickListener { openOverlaySettings() }
        binding.rowAccessibility.setOnClickListener {
            DeviceControlHelper.safeStartActivity(
                this,
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            )
        }
        binding.rowNotifications.setOnClickListener {
            DeviceControlHelper.safeStartActivity(
                this,
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            )
        }
        binding.rowWriteSettings.setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:$packageName")
            )
            DeviceControlHelper.safeStartActivity(this, intent)
        }
        binding.rowRuntimePerms.setOnClickListener { requestRuntimePermissions() }

        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.btnCommands.setOnClickListener {
            startActivity(Intent(this, CommandsActivity::class.java))
        }
        binding.btnOfflineLang.setOnClickListener {
            DeviceControlHelper.openOfflineSpeechSettings(this)
        }
        binding.btnCheckUpdate.setOnClickListener {
            checkForGitHubUpdate()
        }
    }

    private fun startBallService() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Enable Display Over Other Apps first.", Toast.LENGTH_LONG).show()
            openOverlaySettings()
            return
        }
        val intent = Intent(this, FloatingBallService::class.java)
        ContextCompat.startForegroundService(this, intent)
        binding.root.postDelayed({ updateStatusCards() }, 300L)
    }

    private fun stopBallService() {
        val intent = Intent(this, FloatingBallService::class.java).apply {
            action = FloatingBallService.ACTION_STOP
        }
        startService(intent)
        binding.root.postDelayed({ updateStatusCards() }, 300L)
    }

    private fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        DeviceControlHelper.safeStartActivity(this, intent)
    }

    private fun requestRuntimePermissions() {
        val list = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.SEND_SMS,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        runtimePermissionLauncher.launch(list.toTypedArray())
    }

    private fun hasAllRuntimePermissions(): Boolean {
        val mic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val contacts = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        val call = ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        val sms = ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED
        val loc = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        val bt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        return mic && contacts && call && sms && loc && notif && bt
    }

    private fun updateStatusCards() {
        val service = FloatingBallService.instance
        val running = service != null
        binding.btnToggleBall.text = if (running) "STOP JARVIS" else "START JARVIS"
        val (statusText, statusColor) = when {
            !running -> "OFFLINE READY  •  Jarvis Stopped" to R.color.jarvis_cyan
            service?.currentMode == FloatingBallService.AssistantMode.SLEEPING ->
                "SLEEPING  •  Tap Bubble or Say \"Wake Up\"" to R.color.jarvis_amber
            service?.currentMode == FloatingBallService.AssistantMode.HIDDEN_STANDBY ->
                "STANDBY  •  Ball Hidden, Say \"Wake Up\"" to R.color.jarvis_cyan
            else ->
                "LISTENING  •  Say \"Go Sleep\" to Pause" to R.color.jarvis_green
        }
        binding.tvServiceStatus.text = statusText
        binding.tvServiceStatus.setTextColor(ContextCompat.getColor(this, statusColor))

        val overlayOk = Settings.canDrawOverlays(this)
        val accessOk = DeviceControlHelper.isAccessibilityEnabled(this)
        val notifOk = DeviceControlHelper.isNotificationListenerEnabled(this)
        val writeOk = Settings.System.canWrite(this)
        val runtimeOk = hasAllRuntimePermissions()

        setBadge(binding.tvOverlayStatus, overlayOk)
        setBadge(binding.tvAccessibilityStatus, accessOk)
        setBadge(binding.tvNotificationsStatus, notifOk)
        setBadge(binding.tvWriteSettingsStatus, writeOk)
        setBadge(binding.tvRuntimeStatus, runtimeOk)

        val msgCount = NotificationRepository.getCount()
        binding.tvWaCount.text = "Cached WhatsApp messages: $msgCount"
        binding.tvVersion.text = "Jarvis v${packageManager.getPackageInfo(packageName, 0).versionName}"

        val lastCmd = JarvisApp.instance.prefs.lastCommand
        val lastRes = JarvisApp.instance.prefs.lastResponse
        if (lastCmd.isNotBlank() || lastRes.isNotBlank()) {
            binding.tvCommandOutput.text = "Last: \"$lastCmd\"\nJarvis: $lastRes"
        }
    }

    private fun setBadge(view: android.widget.TextView, ok: Boolean) {
        view.text = if (ok) "GRANTED" else "ENABLE"
        view.setTextColor(
            ContextCompat.getColor(this, if (ok) R.color.jarvis_green else R.color.jarvis_amber)
        )
    }

    private fun checkForGitHubUpdate() {
        val repo = JarvisApp.instance.prefs.githubRepo
        binding.btnCheckUpdate.isEnabled = false
        binding.btnCheckUpdate.text = "Checking..."
        lifecycleScope.launch {
            val result = UpdateChecker.fetchLatestRelease(repo)
            binding.btnCheckUpdate.isEnabled = true
            binding.btnCheckUpdate.text = "CHECK GITHUB UPDATES"
            result.onSuccess { rel ->
                val apkUrl = rel.apkDownloadUrl
                if (apkUrl != null) {
                    val fileName = "Jarvis-${rel.tagName}.apk"
                    binding.tvCommandOutput.text =
                        "GitHub Release: ${rel.tagName}\n${rel.title}\nDownloading $fileName..."
                    com.jarvis.assistant.util.InAppUpdater.downloadAndInstall(
                        this@MainActivity, apkUrl, fileName
                    )
                } else {
                    Toast.makeText(
                        this@MainActivity,
                        "Latest release: ${rel.tagName} (${rel.title})",
                        Toast.LENGTH_LONG
                    ).show()
                    binding.tvCommandOutput.text =
                        "GitHub Release: ${rel.tagName}\n${rel.title}\nOpening release page..."
                    DeviceControlHelper.safeStartActivity(
                        this@MainActivity,
                        Intent(Intent.ACTION_VIEW, Uri.parse(rel.htmlUrl))
                    )
                }
            }.onFailure { err ->
                Toast.makeText(
                    this@MainActivity,
                    err.message ?: "Update check failed.",
                    Toast.LENGTH_LONG
                ).show()
                binding.tvCommandOutput.text = "Update check: ${err.message}"
            }
        }
    }
}
