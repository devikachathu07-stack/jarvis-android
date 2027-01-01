package com.jarvis.assistant.commands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandProcessorTest {

    @Test
    fun testCallCommands() {
        assertEquals(VoiceCommand.Call("mom"), CommandProcessor.parse("Call Mom"))
        assertEquals(VoiceCommand.Call("john"), CommandProcessor.parse("make a call to john"))
        assertEquals(VoiceCommand.Call("0771234567"), CommandProcessor.parse("phone 0771234567"))
    }

    @Test
    fun testWhatsAppCommands() {
        assertEquals(VoiceCommand.OpenWhatsApp, CommandProcessor.parse("open WhatsApp"))
        assertEquals(
            VoiceCommand.SendWhatsAppMessage("john", "hello how are you"),
            CommandProcessor.parse("send whatsapp message to john saying hello how are you")
        )
        assertEquals(
            VoiceCommand.SendWhatsAppMessage("mom", "i am coming"),
            CommandProcessor.parse("message mom on whatsapp i am coming")
        )
        assertEquals(
            VoiceCommand.ReadWhatsAppMessages(null, false),
            CommandProcessor.parse("read whatsapp messages")
        )
        assertEquals(
            VoiceCommand.ReadWhatsAppMessages("john", false),
            CommandProcessor.parse("read message from john")
        )
        assertEquals(
            VoiceCommand.ReadWhatsAppMessages(null, true),
            CommandProcessor.parse("read last message")
        )
    }

    @Test
    fun testYouTubeCommands() {
        assertEquals(VoiceCommand.OpenYouTube, CommandProcessor.parse("open YouTube"))
        assertEquals(
            VoiceCommand.SearchYouTube("funny cats"),
            CommandProcessor.parse("search youtube for funny cats")
        )
        assertEquals(
            VoiceCommand.PlayVisibleYouTubeVideo(index = 1),
            CommandProcessor.parse("play first video")
        )
        assertEquals(
            VoiceCommand.PlayVisibleYouTubeVideo(index = 2),
            CommandProcessor.parse("play second video")
        )
        assertEquals(
            VoiceCommand.PlayVisibleYouTubeVideo(index = 3),
            CommandProcessor.parse("play video 3")
        )
        assertEquals(
            VoiceCommand.PlayVisibleYouTubeVideo(keyword = "cricket"),
            CommandProcessor.parse("play cricket video")
        )
    }

    @Test
    fun testFourWayNavigationCommands() {
        assertEquals(VoiceCommand.Swipe(SwipeDirection.LEFT), CommandProcessor.parse("swipe left"))
        assertEquals(VoiceCommand.Swipe(SwipeDirection.LEFT), CommandProcessor.parse("move home screen left"))
        assertEquals(VoiceCommand.Swipe(SwipeDirection.RIGHT), CommandProcessor.parse("swipe right"))
        assertEquals(VoiceCommand.Swipe(SwipeDirection.RIGHT), CommandProcessor.parse("previous page"))
        assertEquals(VoiceCommand.Swipe(SwipeDirection.DOWN), CommandProcessor.parse("scroll down"))
        assertEquals(VoiceCommand.Swipe(SwipeDirection.UP), CommandProcessor.parse("scroll up"))
    }

    @Test
    fun testTimeDateAlarmCommands() {
        assertEquals(VoiceCommand.TellTime, CommandProcessor.parse("what time is it"))
        assertEquals(VoiceCommand.TellDate, CommandProcessor.parse("what is the date"))
        assertEquals(VoiceCommand.TellTimeAndDate, CommandProcessor.parse("time and date"))
        assertEquals(
            VoiceCommand.SetAlarm(7, 0, "Jarvis Alarm"),
            CommandProcessor.parse("set alarm for 7 am")
        )
        assertEquals(
            VoiceCommand.SetAlarm(18, 30, "Jarvis Alarm"),
            CommandProcessor.parse("set an alarm for 6:30 pm")
        )
        assertEquals(
            VoiceCommand.SetTimer(300, "Jarvis Timer"),
            CommandProcessor.parse("set timer for 5 minutes")
        )
    }

    @Test
    fun testSystemAndDeviceControls() {
        assertEquals(VoiceCommand.PerformSystem(SystemAction.BACK), CommandProcessor.parse("go back"))
        assertEquals(VoiceCommand.PerformSystem(SystemAction.HOME), CommandProcessor.parse("home"))
        assertEquals(VoiceCommand.PerformSystem(SystemAction.LOCK_SCREEN), CommandProcessor.parse("lock screen"))
        assertEquals(VoiceCommand.PerformSystem(SystemAction.SCREENSHOT), CommandProcessor.parse("take screenshot"))
        assertEquals(VoiceCommand.SetFlashlight(true), CommandProcessor.parse("flashlight on"))
        assertEquals(VoiceCommand.SetFlashlight(false), CommandProcessor.parse("turn off torch"))
        assertEquals(VoiceCommand.SetVolumePercent(50), CommandProcessor.parse("set volume to 50"))
        assertEquals(VoiceCommand.SetBrightnessPercent(80), CommandProcessor.parse("brightness 80 percent"))
        assertTrue(CommandProcessor.parse("who are you") is VoiceCommand.Identity)
        assertEquals(VoiceCommand.OpenApp("camera"), CommandProcessor.parse("open camera"))
    }

    @Test
    fun testSleepAndWakeCommands() {
        assertEquals(VoiceCommand.GoSleep, CommandProcessor.parse("go sleep"))
        assertEquals(VoiceCommand.GoSleep, CommandProcessor.parse("go to sleep"))
        assertEquals(VoiceCommand.GoSleep, CommandProcessor.parse("sleep mode"))
        assertEquals(VoiceCommand.GoSleep, CommandProcessor.parse("pause listening"))
        assertEquals(VoiceCommand.WakeUp, CommandProcessor.parse("wake up"))
        assertEquals(VoiceCommand.WakeUp, CommandProcessor.parse("hey jarvis wake up"))
        assertEquals(VoiceCommand.WakeUp, CommandProcessor.parse("show ball"))
        assertEquals(VoiceCommand.Media(MediaAction.PAUSE), CommandProcessor.parse("pause"))
    }

    @Test
    fun testMediaAndDrivingCommands() {
        assertEquals(VoiceCommand.Media(MediaAction.PAUSE), CommandProcessor.parse("stop video"))
        assertEquals(VoiceCommand.Media(MediaAction.PAUSE), CommandProcessor.parse("pause video"))
        assertEquals(VoiceCommand.Media(MediaAction.PAUSE), CommandProcessor.parse("post video"))
        assertEquals(VoiceCommand.Media(MediaAction.PLAY), CommandProcessor.parse("resume video"))
        assertEquals(VoiceCommand.Call("mom"), CommandProcessor.parse("hey jarvis call mom"))
        assertEquals(VoiceCommand.DrivingModeOn, CommandProcessor.parse("driving mode"))
        assertEquals(VoiceCommand.DrivingModeOn, CommandProcessor.parse("start driving mode"))
        assertEquals(VoiceCommand.DrivingModeOff, CommandProcessor.parse("exit driving mode"))
    }

    @Test
    fun testV2OfflinePowerCommands() {
        assertEquals(VoiceCommand.EmergencySos, CommandProcessor.parse("emergency sos"))
        assertEquals(VoiceCommand.StopSos, CommandProcessor.parse("stop sos"))
        assertEquals(VoiceCommand.GuardModeOn, CommandProcessor.parse("guard mode"))
        assertEquals(VoiceCommand.GuardModeOff, CommandProcessor.parse("stop guard mode"))
        assertEquals(VoiceCommand.ClapFinderOn, CommandProcessor.parse("clap finder"))
        assertEquals(VoiceCommand.ReadScreen, CommandProcessor.parse("read this screen"))
        assertEquals(VoiceCommand.CopyPhoneFromScreen, CommandProcessor.parse("copy phone number from screen"))
        assertEquals(VoiceCommand.NoteFromScreen, CommandProcessor.parse("take note of this screen"))
        assertEquals(VoiceCommand.TakePhoto(selfie = true), CommandProcessor.parse("take a selfie"))
        assertEquals(VoiceCommand.TakePhoto(selfie = false), CommandProcessor.parse("take photo"))
        assertEquals(VoiceCommand.ReplyWhatsApp("john", "on my way"), CommandProcessor.parse("reply to john saying on my way"))
        assertEquals(VoiceCommand.ReplyWhatsApp(null, "okay thanks"), CommandProcessor.parse("reply okay thanks"))
        assertEquals(VoiceCommand.AutoScrollStart("slow"), CommandProcessor.parse("auto scroll slow"))
        assertEquals(VoiceCommand.AutoScrollStop, CommandProcessor.parse("stop scrolling"))
        assertEquals(VoiceCommand.AddNote("buy milk"), CommandProcessor.parse("remember to buy milk"))
        assertEquals(VoiceCommand.ReadNotes, CommandProcessor.parse("read my notes"))
        assertEquals(VoiceCommand.SetReminder(15, "check the stove"), CommandProcessor.parse("remind me in 15 minutes to check the stove"))
        assertEquals(VoiceCommand.MorningBriefing, CommandProcessor.parse("morning briefing"))
        assertEquals(VoiceCommand.RunMacro("night"), CommandProcessor.parse("run macro night"))
        assertEquals(VoiceCommand.SetTheme("crimson"), CommandProcessor.parse("change theme to iron man"))
        assertTrue(CommandProcessor.parse("15 percent of 8000") is VoiceCommand.Calculate)
        assertTrue(CommandProcessor.parse("5 miles to km") is VoiceCommand.Calculate)
        assertTrue(CommandProcessor.parse("125 times 8") is VoiceCommand.Calculate)
    }

    @Test
    fun testV3IronManCommands() {
        assertTrue(CommandProcessor.parse("what is on this screen") is VoiceCommand.VisionScan)
        assertTrue(CommandProcessor.parse("solve this") is VoiceCommand.VisionScan)
        assertTrue(CommandProcessor.parse("translate this screen") is VoiceCommand.VisionScan)
        assertEquals(VoiceCommand.RunAgent("open settings and turn on wifi"), CommandProcessor.parse("agent open settings and turn on wifi"))
        assertEquals(VoiceCommand.TranslatorModeOn, CommandProcessor.parse("translator mode"))
        assertEquals(VoiceCommand.TranslatorModeOff, CommandProcessor.parse("stop translator"))
        assertEquals(VoiceCommand.TranslateText("good morning"), CommandProcessor.parse("translate good morning"))
        assertEquals(VoiceCommand.SpeedometerOn, CommandProcessor.parse("show speedometer"))
        assertEquals(VoiceCommand.SpeedometerOff, CommandProcessor.parse("hide speedometer"))
        assertEquals(VoiceCommand.DynamicIslandToggle, CommandProcessor.parse("dynamic island"))
        assertTrue(CommandProcessor.parse("remember that my bike insurance is March 2027") is VoiceCommand.SaveMemory)
        assertTrue(CommandProcessor.parse("what is my wifi password") is VoiceCommand.RecallMemory)
        assertEquals(VoiceCommand.ListMemories, CommandProcessor.parse("list memories"))
        assertEquals(VoiceCommand.PcCommand("lock"), CommandProcessor.parse("lock my laptop"))
        assertEquals(VoiceCommand.PcCommand("pause"), CommandProcessor.parse("pause video on pc"))
        assertEquals(VoiceCommand.PcCommand("open_app", "chrome"), CommandProcessor.parse("open chrome on pc"))
    }

    @Test
    fun testV31YouTubeAndScrollFixes() {
        assertEquals(VoiceCommand.Swipe(SwipeDirection.DOWN), CommandProcessor.parse("scroll down"))
        assertEquals(VoiceCommand.Swipe(SwipeDirection.DOWN), CommandProcessor.parse("scroll down please"))
        assertEquals(VoiceCommand.Swipe(SwipeDirection.DOWN), CommandProcessor.parse("scall down"))
        assertEquals(VoiceCommand.Swipe(SwipeDirection.DOWN), CommandProcessor.parse("youtube scroll down"))
        assertEquals(VoiceCommand.Swipe(SwipeDirection.UP), CommandProcessor.parse("scroll up"))
        assertEquals(VoiceCommand.Swipe(SwipeDirection.UP), CommandProcessor.parse("scall up"))
        assertEquals(VoiceCommand.Swipe(SwipeDirection.UP), CommandProcessor.parse("scroll up a bit"))
        assertEquals(VoiceCommand.VolumeDown, CommandProcessor.parse("volume down"))
        assertEquals(VoiceCommand.BrightnessDown, CommandProcessor.parse("brightness down"))
        assertEquals(VoiceCommand.PlayVisibleYouTubeVideo(index = 1), CommandProcessor.parse("play video"))
        assertEquals(VoiceCommand.PlayVisibleYouTubeVideo(index = 1), CommandProcessor.parse("play a video"))
        assertEquals(VoiceCommand.PlayVisibleYouTubeVideo(index = 1), CommandProcessor.parse("play that video"))
        assertEquals(VoiceCommand.PlayVisibleYouTubeVideo(index = 1), CommandProcessor.parse("play video on screen"))
        assertEquals(VoiceCommand.PlayVisibleYouTubeVideo(index = 1), CommandProcessor.parse("play first one"))
        assertEquals(VoiceCommand.PlayVisibleYouTubeVideo(index = 2), CommandProcessor.parse("play second video"))
        assertEquals(VoiceCommand.PlayVisibleYouTubeVideo(index = 3), CommandProcessor.parse("play number 3"))
        assertEquals(VoiceCommand.PlayVisibleYouTubeVideo(keyword = "cricket"), CommandProcessor.parse("play cricket video"))
        assertEquals(VoiceCommand.Media(MediaAction.PAUSE), CommandProcessor.parse("stop video"))
    }
}
