# DRAGO DINO AI

Local-only, open-source Android automation utility built with Kotlin and Jetpack Compose for the **original Google Chrome Dinosaur Game (`chrome://dino`)**.

> **Honest Scope:** This app never clones, embeds, or simulates the Chrome Dino game. All screen analysis runs strictly on-device via `MediaProjection`, and tap gestures are dispatched strictly inside Google Chrome via a user-authorized `AccessibilityService`.

## Application Details

- **Project Name:** DRAGO DINO AI
- **Application ID:** `com.drago.dinoai`
- **Minimum SDK:** API 24 (Android 7.0)
- **Target / Compile SDK:** API 37
- **Network Access:** None (`INTERNET` permission is **not** declared)
- **Build Type Output:** Debug APK (`app-debug.apk`, not production-signed)

## Features & Architecture

1. **HOME** — Primary Neon Hacker HUD with independent readiness checks (Chrome installation, AccessibilityService binding, MediaProjection session, Notifications), prominent `START DINO` 10-step startup workflow, `PAUSE` / `RESUME`, always-accessible `EMERGENCY STOP`, live detection readout, real performance telemetry (FPS, processing time, latency, dropped frames, JVM heap, thermal state), and event log.
2. **HISTORY** — Local-only Room database storing genuine completed sessions. Displays personal best calculated strictly from high-confidence verified scores (`Score unavailable` otherwise). Starts completely empty—no sample data.
3. **SETTINGS** — Live theme switching (`Cyber Cyan`, `Electric Blue`, `Plasma Purple`), sound feedback, haptic feedback, `Auto Restart` (default **OFF**), detection performance tier (`12 / 20 / 30 FPS`), permission recovery shortcuts, clear local history dialog, and diagnostics.

### Package Structure (`app/src/main/java/com/example/dragodino/`)

- `core/` — Domain models, `EngineState`, `CapabilityStatus`, settings enums
- `capture/` — `DinoCaptureService` (Android 14+ `mediaProjection` foreground service) & `SessionBridge`
- `accessibility/` — `DinoAccessibilityService` (Chrome foreground detection + safe non-overlapping `dispatchGesture`)
- `detection/` — `DinoGameDetector` (Day/Night polarity, horizon detection, Dino/cactus/bird clustering, velocity), `ScoreRecognizer` (local 5×7 template matcher), `ImageToLumaConverter`
- `decision/` — `DinoStateMachine` & `JumpDecisionEngine` (predictive jump timing, latency compensation, cooldowns, duplicate suppression, Auto Restart confirmation)
- `performance/` — `PerformanceMonitor` (real rolling window metrics)
- `storage/` & `history/` — Room `DragoDatabase`, `SessionDao`, `HistoryRepository`
- `settings/` — DataStore `SettingsRepository`
- `automation/` — `ChromeLauncher`, `FeedbackPlayer`
- `ui/` — Jetpack Compose Neon Hacker UI with adaptive `NavigationBar` / `NavigationRail`

## Permissions

- `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_MEDIA_PROJECTION` — Required for active screen capture session.
- `POST_NOTIFICATIONS` — Ongoing control notification with Pause/Resume/Stop actions (Android 13+).
- `VIBRATE` — Optional haptic feedback on primary controls.
- `BIND_ACCESSIBILITY_SERVICE` — User-enabled AccessibilityService configured with `canRetrieveWindowContent="false"` (never reads passwords or other apps).

## Known Limitations

- **Ducking / Elevated Bird Obstacles:** Standard Android Chrome (`chrome://dino`) touch controls support tapping to jump/restart only—there is no duck touch gesture on mobile Chrome. Bird obstacles are detected as elevated clusters for telemetry, and the app does **not** claim automated ducking.
- **Direct `chrome://dino` Intent Restrictions:** Some modern Android Chrome versions block external `chrome://` deep links. When blocked, the app copies `chrome://dino` to the clipboard and launches Google Chrome so you can paste it into the address bar.
- **Local Score OCR:** The lightweight 5×7 template matcher rejects low-confidence frames rather than inventing digits. Chrome's account-synced high score is not accessible.
- **Physical Device Verification:** Automated builds and JVM/Robolectric tests run without a physical Android phone. Real-world gesture latency and Chrome layout calibration must be validated on-device.

## Local Build & Tests

```bash
chmod +x ./gradlew
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`

## GitHub Actions APK Build

Push this repository to GitHub (e.g., `DRAGO-DINO-AI-PROFESSIONAL`). The workflow in `.github/workflows/android-build.yml` runs automatically on pushes/PRs to `main` or via manual `workflow_dispatch`:
1. Runs `./gradlew :app:testDebugUnitTest`
2. Builds `./gradlew :app:assembleDebug`
3. Verifies `app-debug.apk` exists
4. Uploads `drago-dino-ai-debug-apk` as a downloadable workflow artifact (Debug APK, not production-signed)

## Installation Guide (Android)

1. Download the `drago-dino-ai-debug-apk` artifact ZIP from the GitHub Actions run and extract `app-debug.apk`.
2. Open the APK on your Android device and allow "Install unknown apps" for your browser/file manager if prompted.
3. Open **Drago Dino AI**.
4. Tap **ACCESSIBILITY** and manually enable **Drago Dino AI Tap Controller** in Android Settings.
5. Return to the app and tap **START DINO**.
6. Approve the official Android screen capture (`MediaProjection`) prompt.
7. Once Chrome opens (`chrome://dino` — paste if Android blocked the deep link), tap the Dino once to begin a run.
8. Use the persistent notification's **PAUSE** / **STOP** buttons or return to the app to tap **EMERGENCY STOP** at any time.
