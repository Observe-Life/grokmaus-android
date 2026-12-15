# OpenMausBot for Android (Unofficial)

[简体中文](README.md) | **English**

[![Version](https://img.shields.io/badge/version-v1.3.3-111111.svg)](CHANGELOG.md)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-19B85B.svg)](#requirements--build)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7C5CE6.svg)](app/build.gradle.kts)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

This community-maintained Android adaptation of [OpenMausBot (MausBot)](https://github.com/milind-soni/OpenMausBot) is independent of the upstream team. Thanks to the OpenMausBot authors and contributors for their work.

Pair your phone with the desktop companion to chat, reply and approve requests from Android notifications. You can also try the offline demo without pairing.

---

## Screenshots

> Real-device captures from `v1.3.3` (Demo mode).

| Home · Pinned Mascots & Approvals | Task Center · Approvals & Routines | Chat · Multi-Thread & Action Cards | Bot Settings · Official Mascots |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/home.jpg" width="210" alt="Home Screen"/> | <img src="docs/screenshots/task_center.jpg" width="210" alt="Task Center Screen"/> | <img src="docs/screenshots/chat.jpg" width="210" alt="Chat Screen"/> | <img src="docs/screenshots/bot_settings.jpg" width="210" alt="Bot Settings Screen"/> |

---

## Key Features

1. **Minimalist Grok-Style UI & Edge-to-Edge Fade Header**
   * High-whitespace canvas, 3-column pinned mascot grid, divider-free conversation list, and a strict 4-tier corner radius token system (`MausDimens`).
   * Translucent flat capsule top bar paired with a 6-stop vertical fade backdrop extending seamlessly behind the system status bar.
   * Opaque horizontal slide page transitions, toggleable haptic feedback, and ripple-free switches (`MausSwitch`).

2. **Official OpenMausBot SVG Assets & Full State Animations**
   * Ports all 10 official OpenMausBot SVG body paths (including the exact `cursor` mark), 48-point eye-ring expressions, and official diagonal gradient (including metallic Chrome finish).
   * Supports `data:image` Base64 avatars, relative paths, and dual Bearer/Query token auth fallback.
   * Implements full state animations: subtle blinking at rest, squash-and-stretch hop when working/thinking, high-frequency dual-axis vibration with periodic exclamation (`!`) glyph morph when alerting, and gentle bobbing on unread replies.

3. **Full-Width Bubbles, Haptic Long-Press Menu & Inline Free Copy**
   * Keeps full message bubble width; long-pressing any bubble or attachment triggers haptic feedback and opens the hardware-shadowed 6-emoji reaction strip + vertical action menu (*Free Copy / Copy All / Quote Reply / Read Aloud*).
   * Choosing **Free Copy** activates an in-place `SelectionContainer` on that bubble so you can drag-select any text fragment cleanly, and tapping blank space exits selection mode.

4. **Rich Markdown & Full Card Adaptation**
   * Renders horizontally scrollable GFM tables, H1–H6 headings, blockquotes, task checklists, language-tagged code blocks with one-tap copy, and clickable links.
   * Strips `[digest] ... reply:` debug wrappers, ANSI escape codes, and stray control characters.
   * Supports approval cards (*Allow / Always Allow / Deny*), multi-question/multi-select cards, and image/audio/file attachments.

5. **Low-Power SSE Keep-Alive & Direct Notification Approval**
   * **Zero-Polling Single SSE**: `MausKeepAliveService` maintains a single idle `OkHttp` SSE stream without holding a permanent `WakeLock`, pausing timers offline and resuming via `Last-Event-ID`.
   * **Act Directly from Notifications**: High-priority `maus_approval` notifications include inline action buttons, `RemoteInput` quick replies, and optional lock-screen content redaction (`VISIBILITY_PRIVATE`).
   * **Minimal Notification Mode**: Keep-alive status uses minimal silent importance with a one-tap shortcut to hide the ongoing channel icon while keeping approval alerts intact.

6. **Multi-Thread Switching, Task Center, Full-Text Search & System Share**
   * **Multi-Session & Grouped Model Switcher**: Tap the center header capsule to switch or create threads (syncing API/routine/external threads), and switch models grouped by engine from the `···` menu with the active model pinned on top.
   * **On-Demand Pagination & Scroll-to-Bottom**: Loads the latest `50` messages and fetches older pages on scroll via `before` cursors with a floating scroll-to-bottom button, draft persistence, failed-send retry, and live SSE `runtime` step-progress timelines.
   * **Task Center & Routines**: Unified dashboard for Pending Approvals, Running tasks (with instant stop), Done, Failed items, and full `/api/routines` management.
   * **Search & Android System Share**: Server `/api/search` full-text search with centered scope chips (*Current Thread* / *All Messages*) plus native Android `ACTION_SEND` / `ACTION_SEND_MULTIPLE` share integration.

7. **Media Uploads, Voice & Offline Demo**
   * Photo & file uploads (`/api/attachments`, `/api/files`), microphone speech dictation, and desktop `/api/tts/speak` playback with local TTS fallback.
   * Portrait-locked ZXing QR scanner (zero GMS dependency, works on Chinese OEM ROMs, supports flashlight & gallery QR decode).
   * Built-in **Demo Mode** and dedicated **Diagnostics** screen for testing notifications without a live desktop server.

---

## Quick Start & Background Keep-Alive Setup

1. **Install the APK**: Build from source below, or download `OpenMausBot-Android-Unofficial-v1.3.3-release.apk` from [Releases](../../releases).
2. **Pair Desktop**: Enable mobile pairing in OpenMausBot on your computer (LAN IP, Tailscale, or HTTPS reverse proxy), then scan the QR code or paste an `openmausbot://pair?...` / web pairing link.
3. **Try Without a Server**: Tap **Demo Mode** at the bottom of the pairing screen to explore the full UI and trigger test approval/question notifications.
4. **OPPO / ColorOS Background Tips**:
   * Open **Settings** (top-left profile icon) → **Computer & Connection** → **Background & Keep-Alive Permissions**;
   * Tap **Ignore Battery Optimizations** to whitelist the app;
   * Optionally hide the keep-alive channel while keeping approval alerts enabled;
   * Open **App Background Details** to allow full background activity, auto-launch, and lock the app in Recents.

---

## Requirements & Build

* **JDK**: 17 (verified with Microsoft OpenJDK `17.0.19`)
* **Android SDK**: `compileSdk = 35`, `minSdk = 26`, `targetSdk = 35`
* **Toolchain**: Gradle `8.7` / AGP `8.5.2` / Kotlin `2.0.21` / Compose BOM `2024.10.01`

Create `local.properties` in the project root pointing to your Android SDK, then run:

```powershell
# Run unit tests
.\gradlew.bat testDebugUnitTest

# Build Debug APK
.\gradlew.bat assembleDebug

# Build R8-minified & resource-shrunk Release APK
.\gradlew.bat assembleRelease
```

Artifacts are output as `app/build/outputs/apk/<buildType>/OpenMausBot-Android-Unofficial-v<versionName>-<buildType>.apk`.

---

## Security & Signing Notes

* **LAN Cleartext Traffic**: [AndroidManifest.xml](app/src/main/AndroidManifest.xml) sets `android:usesCleartextTraffic="true"` to support local LAN `companion` endpoints (`http://192.168.x.x:8810`) out of the box. Over public or untrusted networks, always use HTTPS or an encrypted tunnel such as Tailscale.
* **Release Signing**: For convenient overwrite installs during local testing, the `release` build type in [app/build.gradle.kts](app/build.gradle.kts) currently uses the default `debug` signing config. Configure your own private release keystore before public distribution and never commit keystore files.

---

## Project Structure

```text
├── README.md                                   # Simplified Chinese documentation
├── README_EN.md                                # English documentation
├── CHANGELOG.md                                # Release notes
├── LICENSE                                     # MIT License
├── docs/
│   ├── ARCHITECTURE.md                         # Architecture & companion protocol notes
│   └── screenshots/                            # UI preview screenshots
└── app/src/
    ├── main/
    │   ├── AndroidManifest.xml
    │   ├── res/
    │   └── java/com/grokmaus/android/
    │       ├── MausApplication.kt
    │       ├── MainActivity.kt
    │       ├── data/                           # Models, PairingParser, MausApiClient, LocalStore, DemoDataProvider, MausRepository
    │       ├── notify/                         # MausNotifier, ApprovalActionReceiver
    │       ├── service/                        # MausKeepAliveService, BootReceiver
    │       ├── voice/                          # MausVoiceManager
    │       └── ui/
    │           ├── theme/                      # Theme.kt, Tokens.kt
    │           ├── components/                 # OfficialMascotAssets, BotMascotAvatar, ExecutionTimeline, FloatingContextMenu, MausDesignSystem, SimpleMarkdown, ModernScanOverlayView
    │           └── screens/                    # HomeScreen, ChatScreen, TaskCenterScreen, RoutinesScreen, SearchScreen, BotSettingsScreen, SettingsScreen, DiagnosticsScreen, PairingScreen, PortraitCaptureActivity
    └── test/java/com/grokmaus/android/
        └── ProtocolAndModelsTest.kt
```

---

## Additional Docs

* [Architecture & Protocol Design (ZH)](docs/ARCHITECTURE.md)
* [Changelog (ZH)](CHANGELOG.md)
* [MIT License](LICENSE)
