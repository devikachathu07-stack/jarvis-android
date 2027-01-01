package com.jarvis.assistant.commands

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.NotificationRepository
import com.jarvis.assistant.data.PreferencesManager
import com.jarvis.assistant.service.VoiceControlAccessibilityService
import com.jarvis.assistant.util.ContactHelper
import com.jarvis.assistant.util.DeviceControlHelper
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class CommandExecutor(
    private val context: Context,
    private val prefs: PreferencesManager,
    private val onHideBall: (() -> Unit)? = null,
    private val onClosePanel: (() -> Unit)? = null,
    private val onGoSleep: (() -> Unit)? = null,
    private val onWakeUp: (() -> Unit)? = null,
    private val onClapFinderChange: ((Boolean) -> Unit)? = null,
    private val onThemeChanged: ((String) -> Unit)? = null,
    private val onVisionScan: ((String) -> Unit)? = null,
    private val onRunAgent: ((String) -> Unit)? = null,
    private val onTranslate: ((String) -> Unit)? = null,
    private val onTranslatorModeChange: ((Boolean) -> Unit)? = null,
    private val onSpeedometerChange: ((Boolean) -> Unit)? = null,
    private val onToggleIsland: (() -> Unit)? = null,
    private val onPcCommand: ((String, String) -> Unit)? = null
) {

    fun execute(command: VoiceCommand): CommandResult {
        return when (command) {
            is VoiceCommand.Call -> handleCall(command.target)
            VoiceCommand.OpenWhatsApp -> handleOpenWhatsApp()
            is VoiceCommand.SendWhatsAppMessage -> handleSendWhatsApp(command.recipient, command.message)
            is VoiceCommand.ReadWhatsAppMessages -> handleReadWhatsApp(command.senderFilter, command.latestOnly)
            VoiceCommand.ClearWhatsAppMessages -> {
                NotificationRepository.clear()
                CommandResult(true, "WhatsApp message buffer cleared.")
            }

            VoiceCommand.OpenYouTube -> handleOpenYouTube()
            is VoiceCommand.SearchYouTube -> handleSearchYouTube(command.query)
            is VoiceCommand.PlayVisibleYouTubeVideo -> handlePlayVisibleYouTubeVideo(command)

            is VoiceCommand.Swipe -> handleSwipe(command.direction)
            is VoiceCommand.ClickText -> handleClickText(command.text)
            is VoiceCommand.TypeText -> handleTypeText(command.text)

            VoiceCommand.TellTime -> {
                val time = SimpleDateFormat("h:mm a", Locale.US).format(Date())
                CommandResult(true, "It is $time.")
            }
            VoiceCommand.TellDate -> {
                val date = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US).format(Date())
                CommandResult(true, "Today is $date.")
            }
            VoiceCommand.TellTimeAndDate -> {
                val time = SimpleDateFormat("h:mm a", Locale.US).format(Date())
                val date = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US).format(Date())
                CommandResult(true, "It is $time on $date.")
            }
            is VoiceCommand.SetAlarm -> handleSetAlarm(command.hour24, command.minute, command.label)
            is VoiceCommand.SetTimer -> handleSetTimer(command.seconds, command.label)
            VoiceCommand.OpenAlarms -> {
                val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS)
                val ok = DeviceControlHelper.safeStartActivity(context, intent)
                CommandResult(ok, if (ok) "Opening alarms." else "Could not open clock app.", closePanel = ok)
            }

            is VoiceCommand.PerformSystem -> handleSystemAction(command.action)

            is VoiceCommand.SetFlashlight -> handleFlashlight(command.enable)
            VoiceCommand.VolumeUp -> {
                val pct = DeviceControlHelper.adjustVolume(context, AudioManager.ADJUST_RAISE, 2)
                CommandResult(true, "Volume $pct percent.")
            }
            VoiceCommand.VolumeDown -> {
                val pct = DeviceControlHelper.adjustVolume(context, AudioManager.ADJUST_LOWER, 2)
                CommandResult(true, "Volume $pct percent.")
            }
            is VoiceCommand.SetVolumePercent -> {
                val pct = DeviceControlHelper.setVolumePercent(context, command.percent)
                CommandResult(true, "Volume set to $pct percent.")
            }
            is VoiceCommand.SetMute -> {
                val muted = if (command.mute == null) {
                    DeviceControlHelper.toggleMute(context)
                } else {
                    DeviceControlHelper.setMute(context, command.mute)
                    command.mute
                }
                CommandResult(true, if (muted) "Volume muted." else "Volume unmuted.")
            }
            VoiceCommand.BrightnessUp -> {
                val pct = DeviceControlHelper.adjustBrightness(context, 15)
                if (pct != null) CommandResult(true, "Brightness $pct percent.")
                else CommandResult(false, "Allow Modify System Settings to change brightness.")
            }
            VoiceCommand.BrightnessDown -> {
                val pct = DeviceControlHelper.adjustBrightness(context, -15)
                if (pct != null) CommandResult(true, "Brightness $pct percent.")
                else CommandResult(false, "Allow Modify System Settings to change brightness.")
            }
            is VoiceCommand.SetBrightnessPercent -> {
                val pct = DeviceControlHelper.setBrightnessPercent(context, command.percent)
                if (pct != null) CommandResult(true, "Brightness set to $pct percent.")
                else CommandResult(false, "Allow Modify System Settings to change brightness.")
            }
            VoiceCommand.OpenWifi -> {
                DeviceControlHelper.openWifiPanel(context)
                CommandResult(true, "Opening Wi-Fi settings.", closePanel = true)
            }
            VoiceCommand.OpenBluetooth -> {
                DeviceControlHelper.openBluetoothSettings(context)
                CommandResult(true, "Opening Bluetooth settings.", closePanel = true)
            }
            VoiceCommand.OpenSettings -> {
                DeviceControlHelper.safeStartActivity(context, Intent(Settings.ACTION_SETTINGS))
                CommandResult(true, "Opening Settings.", closePanel = true)
            }
            VoiceCommand.BatteryStatus -> {
                val (level, charging) = DeviceControlHelper.getBatteryInfo(context)
                if (level >= 0) {
                    val state = if (charging) "and charging" else ""
                    CommandResult(true, "Battery is at $level percent $state.".trim())
                } else {
                    CommandResult(false, "Could not read battery status.")
                }
            }

            is VoiceCommand.Media -> {
                val key = when (command.action) {
                    MediaAction.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    MediaAction.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
                    MediaAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
                    MediaAction.STOP -> KeyEvent.KEYCODE_MEDIA_STOP
                    MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
                    MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                }
                DeviceControlHelper.sendMediaKey(context, key)
                val label = when (command.action) {
                    MediaAction.PLAY_PAUSE -> "Toggling playback."
                    MediaAction.PLAY -> "Resuming playback."
                    MediaAction.PAUSE -> "Video paused."
                    MediaAction.STOP -> "Video stopped."
                    MediaAction.NEXT -> "Skipping to next."
                    MediaAction.PREVIOUS -> "Going to previous."
                }
                // Keep playback commands silent when pausing/resuming so TTS never talks over videos
                CommandResult(true, label, speak = false)
            }

            is VoiceCommand.OpenApp -> {
                val opened = DeviceControlHelper.openAppByQuery(context, command.appName)
                if (opened != null) {
                    CommandResult(true, "Opening $opened.", closePanel = true)
                } else {
                    CommandResult(false, "Could not find an app named ${command.appName}.")
                }
            }

            VoiceCommand.ClosePanel -> {
                onClosePanel?.invoke()
                CommandResult(true, "Panel closed.", speak = false, closePanel = true)
            }
            VoiceCommand.HideBall -> {
                onHideBall?.invoke()
                CommandResult(true, "Control ball hidden. Say wake up anytime to bring me back.", closePanel = true)
            }
            VoiceCommand.GoSleep -> {
                onGoSleep?.invoke()
                CommandResult(true, "Going to sleep. Tap the bubble or say wake up when you need me.", closePanel = true)
            }
            VoiceCommand.WakeUp -> {
                onWakeUp?.invoke()
                CommandResult(true, "I am awake and listening.")
            }
            VoiceCommand.DrivingModeOn -> {
                val msg = com.jarvis.assistant.util.DrivingModeHelper.activateDrivingMode(context, prefs)
                CommandResult(true, msg, closePanel = true)
            }
            VoiceCommand.DrivingModeOff -> {
                val msg = com.jarvis.assistant.util.DrivingModeHelper.deactivateDrivingMode(prefs)
                CommandResult(true, msg)
            }
            VoiceCommand.EmergencySos -> {
                val msg = com.jarvis.assistant.util.EmergencySosHelper.triggerSos(context, prefs)
                CommandResult(true, msg, closePanel = true)
            }
            VoiceCommand.StopSos -> {
                val msg = com.jarvis.assistant.util.EmergencySosHelper.stopSos(context)
                CommandResult(true, msg)
            }
            VoiceCommand.GuardModeOn -> {
                val msg = com.jarvis.assistant.util.GuardModeManager.arm(context)
                CommandResult(true, msg, closePanel = true)
            }
            VoiceCommand.GuardModeOff -> {
                val msg = com.jarvis.assistant.util.GuardModeManager.disarm(context)
                CommandResult(true, msg)
            }
            VoiceCommand.ClapFinderOn -> {
                onClapFinderChange?.invoke(true)
                val msg = com.jarvis.assistant.util.ClapFinderManager.start(context) {
                    onClapFinderChange?.invoke(false)
                }
                CommandResult(true, msg, closePanel = true)
            }
            VoiceCommand.ClapFinderOff -> {
                val msg = com.jarvis.assistant.util.ClapFinderManager.stop()
                onClapFinderChange?.invoke(false)
                CommandResult(true, msg)
            }
            VoiceCommand.ReadScreen -> handleReadScreen()
            VoiceCommand.CopyPhoneFromScreen -> handleCopyPhoneFromScreen()
            VoiceCommand.NoteFromScreen -> handleNoteFromScreen()
            is VoiceCommand.TakePhoto -> handleTakePhoto(command.selfie)
            is VoiceCommand.ReplyWhatsApp -> {
                val (ok, msg) = NotificationRepository.sendQuickReply(context, command.senderFilter, command.message)
                CommandResult(ok, msg)
            }
            is VoiceCommand.AutoScrollStart -> {
                onClosePanel?.invoke()
                val msg = com.jarvis.assistant.util.AutoScrollManager.start(command.speed)
                CommandResult(true, msg, closePanel = true)
            }
            VoiceCommand.AutoScrollStop -> {
                val msg = com.jarvis.assistant.util.AutoScrollManager.stop()
                CommandResult(true, msg)
            }
            is VoiceCommand.AddNote -> {
                com.jarvis.assistant.data.NotesRepository.addNote(context, command.text)
                CommandResult(true, "Saved note: ${command.text}")
            }
            VoiceCommand.ReadNotes -> {
                val notes = com.jarvis.assistant.data.NotesRepository.getNotes(context).take(5)
                if (notes.isEmpty()) {
                    CommandResult(true, "You have no saved notes.")
                } else {
                    val spoken = buildString {
                        append("You have ${notes.size} recent notes. ")
                        notes.forEachIndexed { idx, n -> append("Note ${idx + 1}: ${n.text}. ") }
                    }.trim()
                    CommandResult(true, spoken)
                }
            }
            VoiceCommand.DeleteLastNote -> {
                val removed = com.jarvis.assistant.data.NotesRepository.deleteLastNote(context)
                if (removed != null) CommandResult(true, "Deleted note: ${removed.text}")
                else CommandResult(true, "No notes to delete.")
            }
            VoiceCommand.ClearNotes -> {
                com.jarvis.assistant.data.NotesRepository.clearAll(context)
                CommandResult(true, "All notes cleared.")
            }
            is VoiceCommand.SetReminder -> {
                val ok = com.jarvis.assistant.util.PowerEventsReceiver.scheduleReminder(
                    context, command.minutes * 60_000L, command.text
                )
                val unit = if (command.minutes == 1) "minute" else "minutes"
                if (ok) CommandResult(true, "Okay, I will remind you in ${command.minutes} $unit to ${command.text}.")
                else CommandResult(false, "Could not schedule reminder.")
            }
            is VoiceCommand.Calculate -> CommandResult(true, command.resultText)
            is VoiceCommand.RunMacro -> handleRunMacro(command.name)
            VoiceCommand.MorningBriefing -> handleMorningBriefing()
            is VoiceCommand.SetTheme -> {
                prefs.ballTheme = command.theme
                onThemeChanged?.invoke(command.theme)
                CommandResult(true, "Switched Jarvis theme to ${command.theme}.")
            }
            is VoiceCommand.VisionScan -> {
                onClosePanel?.invoke()
                onVisionScan?.invoke(command.prompt)
                CommandResult(true, "Scanning screen with Jarvis Vision...", speak = false, closePanel = true)
            }
            is VoiceCommand.RunAgent -> {
                onClosePanel?.invoke()
                onRunAgent?.invoke(command.goal)
                CommandResult(true, "Agent started for: ${command.goal}", speak = false, closePanel = true)
            }
            is VoiceCommand.TranslateText -> {
                onTranslate?.invoke(command.text)
                CommandResult(true, "Translating...", speak = false)
            }
            VoiceCommand.TranslatorModeOn -> {
                onTranslatorModeChange?.invoke(true)
                CommandResult(true, "Live Sinhala and English translator mode enabled.")
            }
            VoiceCommand.TranslatorModeOff -> {
                onTranslatorModeChange?.invoke(false)
                CommandResult(true, "Translator mode turned off.")
            }
            VoiceCommand.SpeedometerOn -> {
                onSpeedometerChange?.invoke(true)
                CommandResult(true, "Floating GPS speedometer HUD enabled.")
            }
            VoiceCommand.SpeedometerOff -> {
                onSpeedometerChange?.invoke(false)
                CommandResult(true, "Speedometer HUD hidden.")
            }
            VoiceCommand.DynamicIslandToggle -> {
                prefs.dynamicIslandEnabled = !prefs.dynamicIslandEnabled
                onToggleIsland?.invoke()
                CommandResult(true, if (prefs.dynamicIslandEnabled) "Dynamic Island enabled." else "Dynamic Island hidden.")
            }
            is VoiceCommand.SaveMemory -> {
                com.jarvis.assistant.data.MemoryVaultRepository.saveMemory(context, command.key, command.value)
                CommandResult(true, "Saved to encrypted memory vault.")
            }
            is VoiceCommand.RecallMemory -> {
                val hits = com.jarvis.assistant.data.MemoryVaultRepository.recall(context, command.query)
                if (hits.isEmpty()) {
                    CommandResult(true, "I don't have a saved memory about ${command.query}.")
                } else {
                    CommandResult(true, "From your memory vault: ${hits.first().value}.")
                }
            }
            VoiceCommand.ListMemories -> {
                val all = com.jarvis.assistant.data.MemoryVaultRepository.getAllMemories(context).take(5)
                if (all.isEmpty()) {
                    CommandResult(true, "Your encrypted memory vault is empty.")
                } else {
                    CommandResult(true, "Saved memories: " + all.joinToString(". ") { it.value })
                }
            }
            VoiceCommand.ClearMemories -> {
                com.jarvis.assistant.data.MemoryVaultRepository.clearAll(context)
                CommandResult(true, "Encrypted memory vault cleared.")
            }
            is VoiceCommand.PcCommand -> {
                onPcCommand?.invoke(command.action, command.arg)
                CommandResult(true, "Sending ${command.action} command to your PC...", speak = false)
            }
            VoiceCommand.Identity -> CommandResult(
                true,
                "I am Jarvis, your offline voice assistant and full control ball."
            )
            VoiceCommand.Help -> CommandResult(
                true,
                "Try saying: Call Mom, Open WhatsApp, Send WhatsApp message to John saying hi, Read WhatsApp messages, Open YouTube, Play first video, Swipe left, Scroll down, What time is it, Set alarm for 7 AM, or Flashlight on."
            )
            is VoiceCommand.Unknown -> CommandResult(
                false,
                "I didn't recognize: ${command.rawText}"
            )
        }
    }

    private fun handleCall(target: String): CommandResult {
        val match = ContactHelper.findContact(context, target)
        val number = match?.phoneNumber
            ?: target.replace(Regex("[^+\\d]"), "").takeIf { it.length >= 3 }

        if (number == null) {
            return if (!ContactHelper.hasContactsPermission(context)) {
                CommandResult(false, "Grant Contacts permission to call $target by name.")
            } else {
                CommandResult(false, "Could not find a contact named $target.")
            }
        }

        val canCallDirectly = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val action = if (canCallDirectly) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:$number"))
        val ok = DeviceControlHelper.safeStartActivity(context, intent)
        val display = match?.name ?: number
        return if (ok) {
            val verb = if (canCallDirectly) "Calling" else "Dialing"
            CommandResult(true, "$verb $display.", closePanel = true)
        } else {
            CommandResult(false, "Unable to place a call to $display.")
        }
    }

    private fun handleOpenWhatsApp(): CommandResult {
        val opened = DeviceControlHelper.openAppByQuery(context, "whatsapp")
        return if (opened != null) {
            CommandResult(true, "Opening $opened.", closePanel = true)
        } else {
            CommandResult(false, "WhatsApp is not installed on this device.")
        }
    }

    private fun handleSendWhatsApp(recipient: String, message: String): CommandResult {
        val encodedMsg = URLEncoder.encode(message, "UTF-8")
        val match = ContactHelper.findContact(context, recipient)

        if (match != null) {
            val waNum = ContactHelper.formatForWhatsApp(match.phoneNumber)
            val uri = Uri.parse("https://api.whatsapp.com/send?phone=$waNum&text=$encodedMsg")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.whatsapp")
            }
            var started = DeviceControlHelper.safeStartActivity(context, intent)
            if (!started) {
                // Try WhatsApp Business or generic handler
                val fallback = Intent(Intent.ACTION_VIEW, uri)
                started = DeviceControlHelper.safeStartActivity(context, fallback)
            }
            if (started) {
                if (prefs.autoSendWhatsApp) {
                    VoiceControlAccessibilityService.instance?.scheduleWhatsAppAutoSend()
                }
                return CommandResult(
                    true,
                    "Preparing WhatsApp message to ${match.name}: $message",
                    closePanel = true
                )
            }
        }

        // Fallback: open WhatsApp share picker with prefilled text
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
            setPackage("com.whatsapp")
        }
        val ok = DeviceControlHelper.safeStartActivity(context, shareIntent)
        return if (ok) {
            CommandResult(
                true,
                if (match == null) "Couldn't find $recipient in contacts. Pick contact in WhatsApp to send: $message"
                else "Opening WhatsApp with your message.",
                closePanel = true
            )
        } else {
            CommandResult(false, "WhatsApp is not installed on this device.")
        }
    }

    private fun handleReadWhatsApp(senderFilter: String?, latestOnly: Boolean): CommandResult {
        if (!DeviceControlHelper.isNotificationListenerEnabled(context)) {
            return CommandResult(
                false,
                "Please enable Notification Access in Jarvis to read WhatsApp messages."
            )
        }

        val list = if (!senderFilter.isNullOrBlank()) {
            NotificationRepository.getMessagesFrom(senderFilter, if (latestOnly) 1 else 3)
        } else {
            NotificationRepository.getRecentMessages(if (latestOnly) 1 else 3)
        }

        if (list.isEmpty()) {
            return if (!senderFilter.isNullOrBlank()) {
                CommandResult(true, "No recent WhatsApp messages from $senderFilter.")
            } else {
                CommandResult(true, "No recent WhatsApp messages to read.")
            }
        }

        val speech = if (list.size == 1) {
            val m = list.first()
            "WhatsApp message from ${m.sender}: ${m.text}"
        } else {
            buildString {
                append("You have ${list.size} recent WhatsApp messages. ")
                list.forEachIndexed { idx, m ->
                    append("Message ${idx + 1} from ${m.sender}: ${m.text}. ")
                }
            }.trim()
        }

        return CommandResult(true, speech)
    }

    private fun handleOpenYouTube(): CommandResult {
        val opened = DeviceControlHelper.openAppByQuery(context, "youtube")
        return if (opened != null) {
            CommandResult(true, "Opening YouTube.", closePanel = true)
        } else {
            CommandResult(false, "YouTube is not installed on this device.")
        }
    }

    private fun handleSearchYouTube(query: String): CommandResult {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val ytIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.youtube.com/results?search_query=$encoded")
        ).apply {
            setPackage("com.google.android.youtube")
        }
        val ok = DeviceControlHelper.safeStartActivity(context, ytIntent) ||
            DeviceControlHelper.safeStartActivity(
                context,
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded"))
            )
        return if (ok) {
            CommandResult(true, "Searching YouTube for $query.", closePanel = true)
        } else {
            CommandResult(false, "Could not open YouTube search.")
        }
    }

    private fun handlePlayVisibleYouTubeVideo(cmd: VoiceCommand.PlayVisibleYouTubeVideo): CommandResult {
        val service = VoiceControlAccessibilityService.instance
            ?: return CommandResult(
                false,
                "Please enable Jarvis Accessibility Service to play videos on screen."
            )
        onClosePanel?.invoke()
        val clickedTitle = service.playVisibleYouTubeVideo(cmd.index, cmd.keyword)
        return if (clickedTitle != null) {
            val shortTitle = clickedTitle.take(60)
            // Keep silent so Jarvis doesn't talk over the newly launched video
            CommandResult(true, "Playing $shortTitle", speak = false, closePanel = true)
        } else if (cmd.keyword.isNullOrBlank()) {
            // If a video player is already open and paused, resume playback cleanly
            DeviceControlHelper.sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY)
            CommandResult(true, "Resuming video.", speak = false, closePanel = true)
        } else {
            CommandResult(false, "Could not find a matching YouTube video on the current screen.")
        }
    }

    private fun handleSwipe(direction: SwipeDirection): CommandResult {
        val service = VoiceControlAccessibilityService.instance
            ?: return CommandResult(
                false,
                "Please enable Jarvis Accessibility Service to swipe the screen."
            )
        onClosePanel?.invoke()
        val ok = service.performSwipe(direction)
        val label = when (direction) {
            SwipeDirection.UP -> "Scrolling up."
            SwipeDirection.DOWN -> "Scrolling down."
            SwipeDirection.LEFT -> "Swiping left."
            SwipeDirection.RIGHT -> "Swiping right."
        }
        // Keep swipe silent so users can chain scroll down / scroll up back-to-back instantaneously!
        return CommandResult(ok, if (ok) label else "Swipe failed.", speak = !ok, closePanel = false)
    }

    private fun handleClickText(label: String): CommandResult {
        val service = VoiceControlAccessibilityService.instance
            ?: return CommandResult(false, "Enable Accessibility Service to click items on screen.")
        onClosePanel?.invoke()
        val ok = service.clickNodeByText(label)
        return if (ok) {
            CommandResult(true, "Tapped $label.", closePanel = true)
        } else {
            CommandResult(false, "Could not find $label on the screen.")
        }
    }

    private fun handleTypeText(content: String): CommandResult {
        val service = VoiceControlAccessibilityService.instance
            ?: return CommandResult(false, "Enable Accessibility Service to type text.")
        val ok = service.typeIntoFocusedField(content)
        return if (ok) {
            CommandResult(true, "Typed: $content")
        } else {
            CommandResult(false, "No editable text box found on screen.")
        }
    }

    private fun handleSetAlarm(hour24: Int, minute: Int, label: String?): CommandResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour24)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label ?: "Jarvis Alarm")
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
        val ok = DeviceControlHelper.safeStartActivity(context, intent)
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour24)
            set(Calendar.MINUTE, minute)
        }
        val formatted = SimpleDateFormat("h:mm a", Locale.US).format(cal.time)
        return if (ok) {
            CommandResult(true, "Alarm set for $formatted.")
        } else {
            CommandResult(false, "No clock app available to set an alarm.")
        }
    }

    private fun handleSetTimer(seconds: Int, label: String?): CommandResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label ?: "Jarvis Timer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
        val ok = DeviceControlHelper.safeStartActivity(context, intent)
        val readable = when {
            seconds >= 3600 -> "${seconds / 3600} hour" + if (seconds >= 7200) "s" else ""
            seconds >= 60 -> "${seconds / 60} minute" + if (seconds >= 120) "s" else ""
            else -> "$seconds seconds"
        }
        return if (ok) {
            CommandResult(true, "Timer set for $readable.")
        } else {
            CommandResult(false, "Could not start a timer.")
        }
    }

    private fun handleSystemAction(action: SystemAction): CommandResult {
        val service = VoiceControlAccessibilityService.instance
            ?: return CommandResult(
                false,
                "Please enable Jarvis Accessibility Service for system controls."
            )
        onClosePanel?.invoke()
        val ok = service.performGlobal(action)
        val label = when (action) {
            SystemAction.BACK -> "Back."
            SystemAction.HOME -> "Home."
            SystemAction.RECENTS -> "Recent apps."
            SystemAction.NOTIFICATIONS -> "Notifications."
            SystemAction.QUICK_SETTINGS -> "Quick settings."
            SystemAction.LOCK_SCREEN -> "Screen locked."
            SystemAction.SCREENSHOT -> "Screenshot taken."
            SystemAction.POWER_DIALOG -> "Power menu."
        }
        return CommandResult(ok, if (ok) label else "Action not supported on this Android version.", speak = action != SystemAction.LOCK_SCREEN, closePanel = true)
    }

    private fun handleFlashlight(enable: Boolean?): CommandResult {
        val state = if (enable == null) {
            DeviceControlHelper.toggleFlashlight(context)
        } else {
            val ok = DeviceControlHelper.setFlashlight(context, enable)
            if (!ok) return CommandResult(false, "Flashlight is not available on this device.")
            enable
        }
        return CommandResult(true, if (state) "Flashlight turned on." else "Flashlight turned off.")
    }

    private fun handleReadScreen(): CommandResult {
        val service = VoiceControlAccessibilityService.instance
            ?: return CommandResult(false, "Enable Accessibility Service to read the screen.")
        onClosePanel?.invoke()
        val text = service.extractVisibleScreenText(900)
        return if (text.isNotBlank()) {
            CommandResult(true, text, closePanel = true)
        } else {
            CommandResult(false, "No readable text found on this screen.")
        }
    }

    private fun handleCopyPhoneFromScreen(): CommandResult {
        val service = VoiceControlAccessibilityService.instance
            ?: return CommandResult(false, "Enable Accessibility Service to read the screen.")
        val text = service.extractVisibleScreenText(2500)
        val match = Regex("(\\+?\\d[\\d\\s\\-]{7,14}\\d)").find(text)
            ?: return CommandResult(false, "No phone number found on this screen.")
        val cleanNum = match.value.trim()
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Phone Number", cleanNum))
        return CommandResult(true, "Copied phone number $cleanNum to clipboard.")
    }

    private fun handleNoteFromScreen(): CommandResult {
        val service = VoiceControlAccessibilityService.instance
            ?: return CommandResult(false, "Enable Accessibility Service to save screen text.")
        val text = service.extractVisibleScreenText(600)
        return if (text.isNotBlank()) {
            com.jarvis.assistant.data.NotesRepository.addNote(context, text)
            CommandResult(true, "Saved visible screen text as a note.")
        } else {
            CommandResult(false, "No text found on screen to save.")
        }
    }

    private fun handleTakePhoto(selfie: Boolean): CommandResult {
        val intent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            if (selfie) {
                putExtra("android.intent.extras.CAMERA_FACING", 1)
                putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
                putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
            }
        }
        val ok = DeviceControlHelper.safeStartActivity(context, intent)
        if (!ok) return CommandResult(false, "Could not open camera app.")

        val h = android.os.Handler(android.os.Looper.getMainLooper())
        h.postDelayed({
            com.jarvis.assistant.JarvisApp.instance.tts.speak("Three, two, one, cheese!", flush = true)
        }, 1200L)
        h.postDelayed({
            VoiceControlAccessibilityService.instance?.clickCameraShutter()
        }, 3800L)

        return CommandResult(
            true,
            if (selfie) "Opening selfie camera. Taking photo in 3 seconds." else "Opening camera. Taking photo in 3 seconds.",
            speak = true,
            closePanel = true
        )
    }

    private fun handleRunMacro(name: String): CommandResult {
        val macro = com.jarvis.assistant.data.MacroRepository.findMacro(context, name)
            ?: return CommandResult(false, "No macro named $name. Add macros in Jarvis Settings.")
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        macro.steps.forEachIndexed { idx, stepText ->
            h.postDelayed({
                val stepCmd = CommandProcessor.parse(stepText)
                if (stepCmd !is VoiceCommand.RunMacro) {
                    execute(stepCmd)
                }
            }, idx * 900L)
        }
        return CommandResult(true, "Running macro ${macro.name} with ${macro.steps.size} steps.", closePanel = true)
    }

    private fun handleMorningBriefing(): CommandResult {
        val time = SimpleDateFormat("h:mm a", Locale.US).format(Date())
        val date = SimpleDateFormat("EEEE, MMMM d", Locale.US).format(Date())
        val (pct, charging) = DeviceControlHelper.getBatteryInfo(context)
        val waCount = NotificationRepository.getCount()
        val notesCount = com.jarvis.assistant.data.NotesRepository.getNotes(context).size
        val batteryText = if (pct >= 0) {
            "Battery is at $pct percent" + if (charging) " and charging." else "."
        } else ""
        val waText = if (waCount > 0) "You have $waCount cached WhatsApp messages." else "No unread WhatsApp messages."
        val notesText = if (notesCount > 0) "You have $notesCount saved notes." else "You have no saved notes."
        return CommandResult(true, "Good day! It is $time on $date. $batteryText $waText $notesText")
    }
}
