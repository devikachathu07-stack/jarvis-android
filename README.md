# Jarvis — Offline Voice Assistant & Full Control Ball (Android)

**Jarvis** is an English offline Android voice assistant combined with a floating **Full Control Ball** overlay. Control your phone hands-free or with one tap, and ship repeated updates directly from GitHub Releases as downloadable APKs.

## Features

- **Floating Control Ball & Quick Panel**
  - Draggable Arc-reactor style floating bubble with edge snapping, customizable size & opacity, haptic feedback
  - Tap for a full dark Quick Control Panel; tap a sleeping bubble to wake Jarvis immediately
  - System navigation: Back, Home, Recents, Notifications, Quick Settings, Lock Screen, Screenshot, Power Menu
  - 4-Way Screen Swipe pad (Up / Down / Left / Right)
  - Device toggles: Flashlight, Volume +/-, Mute, Brightness +/-, Wi-Fi panel, Bluetooth settings
- **Always-On Offline English Voice Engine + Media Guard (v1.2.0)**
  - Automatically listens continuously as soon as Jarvis is started — **no long-press required**
  - Uses Android's `SpeechRecognizer` with `EXTRA_PREFER_OFFLINE` + echo-free offline English `TextToSpeech`
  - **Smart Media Guard**: detects active YouTube/video playback (`AudioManager.isMusicActive`), silently ignores random video dialogue so videos are never interrupted, and still instantly handles **`"stop video"`**, **`"pause video"`**, **`"resume video"`**, **`"next video"`**, volume, sleep/wake, or any **`"Jarvis ..."`** command
  - **Hybrid AI Brain (0 MB extra RAM)**: optional online Gemini API key stored locally on your phone only for answering general questions smoothly even on **4GB RAM** phones
  - **Driving Mode**: say **`"driving mode"`** to raise media volume to 95%, enable hands-free WhatsApp incoming message auto-read, connect to your paired car Bluetooth (auto-detected or configured in Settings), and open Google Maps
  - Say **`"go sleep"`** to pause command execution (bubble dims with an amber ring)
  - **Tap the sleeping bubble** or say **`"wake up"`** anytime (even if the bubble is hidden in standby!) to bring the bubble onto screen and resume listening
  - Built-in text command simulator inside the app for instant testing
- **Ultimate Offline Power Suite (v2.0.0)**
  - **Emergency SOS Beacon**: `"emergency sos"` sends offline SMS with satellite GPS coordinates + Morse SOS flashlight + loud alarm siren (`"stop sos"` to cancel)
  - **Anti-Theft Guard Mode**: `"guard mode"` arms accelerometer motion + charger unplug alarm with strobe torch and spoken warning
  - **Clap Finder (Offline Audio DSP)**: `"clap finder"` listens for a double-clap to flash torch and speak `"I am right here!"`
  - **Offline Screen Reader & Smart Extractor**: `"read this screen"`, `"copy phone number from screen"`, `"take note of this screen"`
  - **Hands-Free Voice Camera**: `"take a selfie"` / `"take photo"` with spoken `"3, 2, 1, cheese!"` countdown & auto-shutter
  - **Hands-Free WhatsApp Instant Reply (`RemoteInput`)**: `"reply <message>"` / `"reply to John <message>"` without opening WhatsApp
  - **Auto-Scroller**: `"auto scroll"` / `"auto scroll slow"` / `"auto scroll fast"` / `"stop scrolling"`
  - **Offline Voice Notes, Reminders, Calculator & Unit Converter**: `"remember buy milk"`, `"read my notes"`, `"remind me in 15 minutes to check the stove"`, `"15 percent of 8500"`, `"5 miles to km"`
  - **Custom Multi-Step Macros & Morning Briefing**: create chained voice routines in Settings and run `"run macro <name>"` or `"morning briefing"`
  - **Live Voice Waveform Pulse & 4 HUD Themes**: ball reacts live to voice loudness + **Cyan / Crimson / Emerald / Stealth** themes
  - **Smart Power & Battery Rules**: spoken alerts on charger connect/disconnect and low battery brightness saver
- **Iron Man Suite (v3.0.0)**
  - **Eyes of Jarvis (Gemini Vision)**: `"what is on this screen?"`, `"solve this"`, `"translate this screen"` (Android 11+ screen capture)
  - **Autonomous AI Screen Agent**: `"agent <goal>"` plans & executes up to 5 multi-step UI taps/scrolls/typing actions
  - **Dynamic Island Capsule & Floating GPS Speedometer HUD**: morphing top camera-cutout pill + `"show speedometer"` live km/h, battery & free RAM overlay
  - **Touchless Air-Wave & Motion Gestures**: Proximity Air-Wave (wake/pause), Double-Shake (torch), Flip Face-Down (mute & sleep), Double-Chop (camera)
  - **Live Sinhala ↔ English Translator Mode**: `"translator mode"` / `"stop translator"` / `"translate <phrase>"`
  - **Encrypted Long-Term Memory Vault (AES-256-GCM)**: `"remember that <key> is <value>"`, `"what is my <key>"`, `"list memories"`
  - **PC / Laptop Remote Control Bridge**: run `python3 companion/jarvis_pc_bridge.py` on Windows/Linux/macOS, set URL & PIN in Settings, then say `"lock my laptop"`, `"mute PC"`, `"pause video on PC"`, or `"open Chrome on PC"`
  - **Secret Passphrase Security Lock**: optional passphrase protects `"stop guard mode"` & `"clear memories"`
  - **Seamless In-App Auto-Updater**: downloads GitHub Release APKs via `DownloadManager` + `FileProvider` directly inside Jarvis
- **Voice Commands Supported**
  - **Phone Calls**: `"Call Mom"`, `"Make a call to John"`, `"Phone 0771234567"`
  - **WhatsApp**: `"Open WhatsApp"`, `"Send WhatsApp message to John saying hello"`, `"Read WhatsApp messages"`, `"Read message from John"`, `"Clear WhatsApp messages"`
  - **YouTube**: `"Open YouTube"`, `"Search YouTube for music"`, `"Play first video"`, `"Play second video"`, `"Play cricket video"`
  - **Screen Control & 4-Way Swipes**: `"Swipe left"`, `"Swipe right"`, `"Scroll down"`, `"Scroll up"`, `"Next page"`, `"Previous page"`, `"Click Subscribe"`, `"Type hello world"`
  - **Time, Date, Alarms & Timers**: `"What time is it?"`, `"What is the date?"`, `"Set alarm for 7 AM"`, `"Set alarm in 20 minutes"`, `"Set timer for 5 minutes"`
  - **Hardware & System**: `"Flashlight on/off"`, `"Volume up/down"`, `"Set volume to 50"`, `"Brightness up/down"`, `"Mute/Unmute"`, `"Battery level"`, `"Go back"`, `"Go home"`, `"Lock screen"`, `"Take screenshot"`
  - **App Launcher**: `"Open <any installed app>"`
- **GitHub APK Auto-Update Support**
  - GitHub Actions workflow (`.github/workflows/build-apk.yml`) automatically runs unit tests, builds `Jarvis-vX.Y.Z.apk`, and publishes it to **GitHub Releases** on every version tag (`v*`) or manual workflow run.
  - Inside Jarvis, tap **Check GitHub Updates** (uses optional `INTERNET` permission only on manual tap; core voice & control remain 100% offline).

## Required Android Permissions

Enable these directly from the Jarvis dashboard:
1. **Display Over Other Apps** — Floating control ball overlay
2. **Accessibility Service** — Navigation buttons, 4-way swipes, YouTube video tap, WhatsApp auto-send
3. **Notification Access** — Read incoming WhatsApp messages offline
4. **Microphone, Contacts, Phone & Notifications** — Voice input & calling contacts by name
5. **Modify System Settings** — Brightness control

> Tip: Tap **Download Offline English Pack** inside Jarvis to ensure offline speech recognition works with no internet connection.

## How to Build & Ship Updates via GitHub

1. Push your changes to `main` — GitHub Actions compiles and uploads `Jarvis-APK` as an artifact.
2. Bump `versionCode` and `versionName` in `app/build.gradle.kts`, then push a tag:
   ```bash
   git tag v1.0.1
   git push origin v1.0.1
   ```
3. GitHub Actions automatically builds and attaches `Jarvis-v1.0.1.apk` to **Releases**.
4. On your phone, open Jarvis and tap **Check GitHub Updates** to download and install the new APK over the old version.

## Local Build

```bash
gradle testDebugUnitTest assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`
