# Gatekeeper

An Android multi-factor authentication app built for a **UI Security** university course. Access is granted **only** when all 8 device, sensor, and environmental conditions hold simultaneously at the moment the **Sign In** button is pressed.

- **App Name:** Gatekeeper
- **Package:** `com.example.gatekeeper`
- **Tech Stack:** Kotlin, XML Views, `minSdk 26`, strictly AndroidX and JUnit only (no third-party libraries).
- **UI Design:** Light theme with deep forest-green accents (`#1B5E20`), English LTR layout, portrait-only, edge-to-edge safe insets (no content hidden behind system bars), and a 2-column grid of circular **Security Seals** toggled by a **Demo Mode** switch.

---

## The 8 Authentication Conditions

Conditions **1–4** are evaluated live when **Sign In** is pressed.  
Conditions **5–8** remain valid for **90 seconds** once satisfied and are automatically reset after a successful sign-in.

| # | Seal Name | Signal / Source | How to Pass | Validity |
|---|---|---|---|---|
| 1 | **Mirror Time** | Current 24-hour clock (`HHmm`) | Enter the current 24-hour time written backwards (e.g., `14:36` → `6341`). The previous minute is also accepted (including midnight rollover `00:00` → `9532`). | Live |
| 2 | **Charging** | Battery state (`ACTION_BATTERY_CHANGED`) | Connect the phone to a charger (USB/AC cable or wireless charger) when pressing **Sign In**. | Live |
| 3 | **Vibrate Mode** | Ringer mode (`AudioManager`) | Switch the device ringer to **Vibrate only** (`RINGER_MODE_VIBRATE`). | Live |
| 4 | **Required App** | Installed & enabled package (`PackageManager` + `<queries>`) | Have **Facebook** (`com.facebook.katana`) installed, enabled, and launchable on the device (disabled pre-installed system stubs are rejected). | Live |
| 5 | **Steering Wheel** | Accelerometer X-axis (`TYPE_ACCELEROMETER`) | Tilt the phone like a steering wheel: **Left → Right → Left**, holding each side for at least **0.4 seconds**. | 90 seconds |
| 6 | **Secret Message** | Incoming notification (`NotificationListenerService`) | While Gatekeeper is open in the foreground, receive a message (WhatsApp, SMS, RCS, Telegram, etc.) from contact **`Test`** containing the code word **`papaya`**. Requires **Notification Access**. | 90 seconds |
| 7 | **Voice Word** | Speech recognition (`RecognizerIntent`, `en-US`) | Tap the microphone button and say **`watermelon`**. Devices without a speech recognizer are handled gracefully without crashing and fail the condition. | 90 seconds |
| 8 | **Decibel Meter** | Live microphone amplitude (`AudioRecord` + `RECORD_AUDIO`) | Sustain loud sound (**≥ 70 dB**) continuously for **2.5 seconds** (speaking loudly, clapping, or playing audio near the microphone). | 90 seconds |

> All thresholds, durations, keywords, and lockout parameters are centralized in a single file:  
> [`Config.kt`](app/src/main/java/com/example/gatekeeper/logic/Config.kt)

---

## Security Decisions

1. **Generic Failure Message (Anti-Enumeration):** Failed sign-in attempts show only a generic error (*"Access denied. Not all security conditions were met."*), never revealing which specific condition(s) failed.
2. **Persistent Exponential Lockout:**
   - After **3 consecutive failed attempts**, sign-in is locked for **30 seconds**.
   - Every subsequent failure doubles the lockout duration (`30s → 60s → 120s → 240s …`, capped at `2^10` to prevent integer overflow).
   - Both the failure counter and lockout expiration timestamp are persisted synchronously (`commit()`) in private `SharedPreferences` so the lockout survives force-stops and app restarts.
3. **Protected Success Screen (`SuccessActivity`) — Defense in Depth:**
   - Declared with `android:exported="false"` in `AndroidManifest.xml`, blocking external apps and non-root `adb` intents from launching it directly.
   - Additionally guarded by a short-lived, **single-use cryptographic token** (`AccessTokenStore` backed by `SecureRandom` and constant-time `MessageDigest.isEqual` verification). If the token is missing, invalid, expired, or reused, `SuccessActivity` immediately calls `finish()`.
4. **Foreground-Only Sensing & Listening:**
   - Accelerometer listeners, `AudioRecord` microphone sampling, `BroadcastReceiver`s, timers, and `ForegroundMessageBus` (notification forwarding) are registered strictly in `onResume()` and unregistered/stopped in `onPause()`.
   - In-progress hold timers (steering tilt and decibel hold) are reset on pause so background time cannot accumulate, and notifications arriving while backgrounded are discarded.
   - `AudioRecord` is also explicitly released before launching `RecognizerIntent` to avoid microphone contention.
5. **Fail-Closed Design:**
   - Missing hardware sensors (accelerometer/microphone), denied permissions (`RECORD_AUDIO`, Notification Access), missing speech recognizer, or disabled system app stubs always cause their respective condition to fail.
6. **Post-Login Reset:**
   - Immediately upon successful authentication, timed conditions (5–8) and the password field are cleared so navigating back requires fresh verification.
7. **Backup Disabled (`android:allowBackup="false"`):**
   - Prevents extracting or restoring `SharedPreferences` (which stores the lockout counter and timer) via ADB backup.
8. **Demo Mode Off by Default:**
   - The **Demo Mode** switch starts OFF so live seal indicators and hints are hidden by default unless explicitly enabled for demonstration.

---

## Known Weaknesses & Limitations

- **Client-Side Clock & Storage Manipulation:** The lockout timestamp uses wall-clock time (`System.currentTimeMillis()`) stored in `SharedPreferences`. Manually advancing the device clock or clearing app data in Android Settings resets the lockout, and Mirror Time relies on local device time. In a production system, lockout enforcement and time validation should be server-side or backed by hardware-attested monotonic clocks.
- **Notification & Contact Spoofing:** Condition 6 trusts incoming notification metadata (`EXTRA_TITLE` / `MessagingStyle`). Another local app could post a spoofed notification with title `"Test"` and body `"papaya"`, or a user could rename any contact to `"Test"`. Hardening would restrict allowed messaging package names and verify sender identity cryptographically.
- **Package Name Check Without Signature Verification:** Condition 4 checks that `com.facebook.katana` is installed, enabled, and launchable, without pinning the official Facebook signing certificate.
- **Client-Side Trust Model:** On a rooted device or with instrumentation frameworks (e.g., Frida), local validation logic and sensor streams could be hooked or spoofed.
- **Demo Mode Included in the App:** Demo Mode exposes live sensor states and hints for grading and demonstration. Production release builds should strip Demo Mode completely (e.g., behind `BuildConfig.DEBUG`).
- **Environmental Exposure:** Saying `"watermelon"` aloud and producing loud noise for the decibel meter are vulnerable to nearby eavesdropping and impractical in quiet environments.
- **Screen Recording (`FLAG_SECURE`):** `WindowManager.LayoutParams.FLAG_SECURE` is intentionally omitted on `SuccessActivity` so the course demo video can be recorded; production security screens should enable `FLAG_SECURE` to block screenshots and screen capture.

---

## Project Structure

- `app/src/main/java/com/example/gatekeeper/logic/` — Pure Kotlin detection & security logic (zero Android framework dependencies):
  - `Config.kt` — Centralized thresholds, keywords, and security constants.
  - `ConditionId.kt`, `MirrorPasswordValidator.kt`, `RequiredAppValidator.kt`, `SteeringWheelDetector.kt`, `ContactMessageDetector.kt`, `VoiceWordValidator.kt`, `DecibelMeterDetector.kt`.
  - `LockoutManager.kt`, `AccessTokenStore.kt`, `GatekeeperEngine.kt`.
- `app/src/test/java/com/example/gatekeeper/logic/` — JUnit unit tests covering all detectors, edge cases, lockout persistence, and token security.
- `app/src/main/java/com/example/gatekeeper/` — Android layer:
  - `MainActivity.kt`, `SuccessActivity.kt`, `ForegroundAudioDecibelMonitor.kt`, `GatekeeperNotificationListenerService.kt`, `ForegroundMessageBus.kt`, `SharedPrefsLockoutStorage.kt`, `AppAccessGate.kt`.

---

## Running Unit Tests & Building

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```
