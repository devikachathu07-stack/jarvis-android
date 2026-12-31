package com.jarvis.assistant.commands

enum class SwipeDirection {
    UP, DOWN, LEFT, RIGHT
}

enum class SystemAction {
    BACK,
    HOME,
    RECENTS,
    NOTIFICATIONS,
    QUICK_SETTINGS,
    LOCK_SCREEN,
    SCREENSHOT,
    POWER_DIALOG
}

enum class MediaAction {
    PLAY_PAUSE,
    PLAY,
    PAUSE,
    STOP,
    NEXT,
    PREVIOUS
}

sealed class VoiceCommand {
    // Calling
    data class Call(val target: String) : VoiceCommand()

    // WhatsApp
    object OpenWhatsApp : VoiceCommand()
    data class SendWhatsAppMessage(val recipient: String, val message: String) : VoiceCommand()
    data class ReadWhatsAppMessages(val senderFilter: String? = null, val latestOnly: Boolean = false) : VoiceCommand()
    object ClearWhatsAppMessages : VoiceCommand()

    // YouTube
    object OpenYouTube : VoiceCommand()
    data class SearchYouTube(val query: String) : VoiceCommand()
    data class PlayVisibleYouTubeVideo(val index: Int? = null, val keyword: String? = null) : VoiceCommand()

    // Screen automation
    data class Swipe(val direction: SwipeDirection) : VoiceCommand()
    data class ClickText(val text: String) : VoiceCommand()
    data class TypeText(val text: String) : VoiceCommand()

    // Time, Date, Alarms, Timers
    object TellTime : VoiceCommand()
    object TellDate : VoiceCommand()
    object TellTimeAndDate : VoiceCommand()
    data class SetAlarm(val hour24: Int, val minute: Int, val label: String? = null) : VoiceCommand()
    data class SetTimer(val seconds: Int, val label: String? = null) : VoiceCommand()
    object OpenAlarms : VoiceCommand()

    // System Navigation & Actions
    data class PerformSystem(val action: SystemAction) : VoiceCommand()

    // Hardware & Device Controls
    data class SetFlashlight(val enable: Boolean?) : VoiceCommand() // null = toggle
    object VolumeUp : VoiceCommand()
    object VolumeDown : VoiceCommand()
    data class SetVolumePercent(val percent: Int) : VoiceCommand()
    data class SetMute(val mute: Boolean?) : VoiceCommand() // null = toggle
    object BrightnessUp : VoiceCommand()
    object BrightnessDown : VoiceCommand()
    data class SetBrightnessPercent(val percent: Int) : VoiceCommand()
    object OpenWifi : VoiceCommand()
    object OpenBluetooth : VoiceCommand()
    object OpenSettings : VoiceCommand()
    object BatteryStatus : VoiceCommand()

    // Media
    data class Media(val action: MediaAction) : VoiceCommand()

    // App Launch
    data class OpenApp(val appName: String) : VoiceCommand()

    // Control Ball
    object ClosePanel : VoiceCommand()
    object HideBall : VoiceCommand()
    object GoSleep : VoiceCommand()
    object WakeUp : VoiceCommand()
    object DrivingModeOn : VoiceCommand()
    object DrivingModeOff : VoiceCommand()
    object EmergencySos : VoiceCommand()
    object StopSos : VoiceCommand()
    object GuardModeOn : VoiceCommand()
    object GuardModeOff : VoiceCommand()
    object ClapFinderOn : VoiceCommand()
    object ClapFinderOff : VoiceCommand()
    object ReadScreen : VoiceCommand()
    object CopyPhoneFromScreen : VoiceCommand()
    object NoteFromScreen : VoiceCommand()
    data class TakePhoto(val selfie: Boolean = false) : VoiceCommand()
    data class ReplyWhatsApp(val senderFilter: String?, val message: String) : VoiceCommand()
    data class AutoScrollStart(val speed: String = "normal") : VoiceCommand()
    object AutoScrollStop : VoiceCommand()
    data class AddNote(val text: String) : VoiceCommand()
    object ReadNotes : VoiceCommand()
    object DeleteLastNote : VoiceCommand()
    object ClearNotes : VoiceCommand()
    data class SetReminder(val minutes: Int, val text: String) : VoiceCommand()
    data class Calculate(val resultText: String) : VoiceCommand()
    data class RunMacro(val name: String) : VoiceCommand()
    object MorningBriefing : VoiceCommand()
    data class SetTheme(val theme: String) : VoiceCommand()
    // v3.0.0 Iron Man Edition
    data class VisionScan(val prompt: String) : VoiceCommand()
    data class RunAgent(val goal: String) : VoiceCommand()
    data class TranslateText(val text: String) : VoiceCommand()
    object TranslatorModeOn : VoiceCommand()
    object TranslatorModeOff : VoiceCommand()
    object SpeedometerOn : VoiceCommand()
    object SpeedometerOff : VoiceCommand()
    object DynamicIslandToggle : VoiceCommand()
    data class SaveMemory(val key: String, val value: String) : VoiceCommand()
    data class RecallMemory(val query: String) : VoiceCommand()
    object ListMemories : VoiceCommand()
    object ClearMemories : VoiceCommand()
    data class PcCommand(val action: String, val arg: String = "") : VoiceCommand()
    object Identity : VoiceCommand()
    object Help : VoiceCommand()

    // Unknown
    data class Unknown(val rawText: String) : VoiceCommand()
}

data class CommandResult(
    val success: Boolean,
    val message: String,
    val speak: Boolean = true,
    val closePanel: Boolean = false
)
