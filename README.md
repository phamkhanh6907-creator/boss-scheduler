# BossScheduler (Android)

Standalone Android app (Kotlin, Android 11+ / API 30+) that opens a chosen game at multiple scheduled times each day, detects configured buttons/UI on screen using image template matching, taps them, and returns home / locks the screen when finished.

## Features

- **Multiple daily schedules**: Add as many 24-hour times per day as you need (`AlarmManager.setExactAndAllowWhileIdle`).
- **Smart button detection (no OpenCV setup needed)**: Pure-Kotlin coarse-to-fine template matching using `AccessibilityService.takeScreenshot()` (Android 11+, no repeated MediaProjection popup).
- **In-app screenshot cropper**: Pick a screenshot of your game, drag a box around a button (e.g., *Boss*, *Battle*, *Claim*), and save it directly as a task step.
- **Step types**:
  - `Find & Tap Button (Crop Image)` — polls the screen until the button appears, then taps its center.
  - `Wait for UI / Boss Result (Crop Image)` — waits until a screen/button appears without tapping.
  - `Wait Fixed Seconds` — simple delay.
  - `Tap Screen Position (%)` — resolution-independent tap by X/Y percentage.
  - `Press Back Button` — sends Android Back.
- **Exit & turn off when done**: Optional switches to return to the Home screen and lock/turn off the screen (`GLOBAL_ACTION_LOCK_SCREEN`).
- **Auto-reschedules on reboot**: Restores enabled alarms via `BootReceiver`.

## Important Note About PIN / Password Lock Screens

Android **does not allow** third-party apps to unlock or bypass a PIN/password lock screen for security reasons. Because of that, BossScheduler handles both cases cleanly:

- **If your phone is unlocked** (or using Android's built-in **Extend Unlock / Smart Lock** at a trusted place): When the alarm fires, the game launches and runs automatically right away.
- **If your phone is locked with a PIN/password**: When the alarm fires, BossScheduler wakes the screen and shows a high-priority notification + Android's standard unlock prompt. As soon as you unlock your phone (via `USER_PRESENT` / `requestDismissKeyguard`), the game launches and runs automatically.

## How to Build the APK

This PC does not currently have Java/Android Studio installed, so you have two easy options:

### Option A: Build with GitHub Actions (no local install)
1. Push this folder to a GitHub repository.
2. Go to the **Actions** tab and run **Build Debug APK** (runs automatically on push to `main`/`master`).
3. Download `BossScheduler-debug-apk` from the workflow artifacts and install `app-debug.apk` on your Android phone.

### Option B: Build locally with Android Studio
1. Install [Android Studio](https://developer.android.com/studio).
2. Open this folder (`tool danh boss`) in Android Studio and let Gradle sync.
3. Click **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Install `app/build/outputs/apk/debug/app-debug.apk` on your Android phone (Android 11+).

## First-Time Setup on Your Phone

1. Install and open **BossScheduler**.
2. Tap **Accessibility** and turn **BossScheduler** ON.
   - *(On Android 13+, if it says "Restricted setting" for a sideloaded APK: open **Settings → Apps → BossScheduler → ⋮ (top right) → Allow restricted settings**, then enable Accessibility.)*
3. Allow **Notifications** and set Battery usage to **Unrestricted** so alarms fire on time.
4. Tap **Choose Installed App** and pick your game.
5. Take a screenshot of the game buttons you want it to tap, then use **+ Add Step → Find & Tap Button (Crop Image)** to crop each button tightly.
6. Add your daily times under **Daily Schedules**, then test once with **Run Now**.
