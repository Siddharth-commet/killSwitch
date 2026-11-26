# KillSwitch Android

Android companion implementation of **KillSwitch** inside `android/`.

## Features

- **Installed App Picker (`InstalledAppsActivity`, `InstalledAppsProvider`)**: Queries `PackageManager` for launchable installed apps on the device so you can search and add any app to the watchlist.
- **Persistent Background Tracking (`MonitorForegroundService`, `BootCompletedReceiver`, `KillSwitchAccessibilityService`)**:
  - Runs as a `START_STICKY` foreground service with a persistent notification.
  - Tracks foreground app screen time via `UsageStatsManager` (`PACKAGE_USAGE_STATS`) and optional Accessibility window events.
  - Restarts automatically on device boot (`BOOT_COMPLETED`) while KillSwitch is armed.
- **Warnings & Enforcement (`EnforcementService`, `AppBlocker`, `BlockOverlayActivity`)**:
  - Sends a high-priority notification when an app enters its warning threshold.
  - When the daily budget is exhausted, sends the user Home (if Accessibility is enabled), kills background processes (`KILL_BACKGROUND_PROCESSES`), shows the full-screen `BlockOverlayActivity`, and logs the violation.
- **Master Self Kill Switch (`KillSwitchController`)**:
  - **In-app toggle & red "SELF KILL SWITCH — STOP SERVICE & EXIT APP" button** on `MainActivity`.
  - **One-tap "KILL SWITCH (STOP APP)" action** directly inside the persistent background notification.
  - Engaging it disarms auto-start (disabling `BootCompletedReceiver` revival), closes active sessions in SQLite, stops `MonitorForegroundService`, cancels notifications, and exits the app process (`Process.killProcess` / `System.exit(0)`).
- **Relational SQLite Schema & Weekly Reports**:
  - `KillSwitchDbHelper` (`applications`, `rules`, `usage_sessions`, `violations`) + DAOs + 7-day `ReportService` with Markdown/CSV sharing.

## Required Android Permissions

1. **Usage Access (`PACKAGE_USAGE_STATS`)** — Required to measure foreground app usage.
2. **Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)** — Allows presenting `BlockOverlayActivity` from the background when an app exhausts its budget.
3. **Post Notifications (`POST_NOTIFICATIONS`)** — Required on Android 13+ for the foreground monitor notification and budget warnings.
4. **Accessibility Service (Optional)** — Enables instant app-switch detection and `GLOBAL_ACTION_HOME` enforcement.

## Build (Requires Android SDK)

1. Open the `android/` folder in **Android Studio**, or set `ANDROID_HOME` / `sdk.dir` in `android/local.properties`.
2. Build and run unit tests:

```powershell
cd android
.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon
```
