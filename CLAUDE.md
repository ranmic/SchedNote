# SchedNote

Android app that turns any notification into a reminder for a chosen date and time (similar to ReNotify).
Single-module Kotlin + Jetpack Compose app. Package / applicationId: `app.schednote`. minSdk 26, target/compile SDK 35.
Personal project, sideloaded; not on Google Play.

## Status

The project builds cleanly with `./gradlew assembleDebug`. Treat a compile error as a regression from a recent change, and keep the design unchanged when fixing it.

## Build, install, run

Run from the project root (macOS). `.claude/settings.json` sets `JAVA_HOME` (Android Studio's bundled JDK).
Set `ANDROID_HOME`, and override `JAVA_HOME` if needed, in `.claude/settings.local.json`, which is not committed. Keep personal paths out of committed files.

```sh
./gradlew assembleDebug          # build → app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # build + install on the connected phone (USB/wireless debugging)
./gradlew lint                   # Android lint
```

adb may not be on PATH, so call it by its full path, as below (the default macOS SDK location, written out so permission rules can match it).

```sh
~/Library/Android/sdk/platform-tools/adb shell am start -n app.schednote/.MainActivity
~/Library/Android/sdk/platform-tools/adb logcat --pid=$(~/Library/Android/sdk/platform-tools/adb shell pidof -s app.schednote)
# Post a test notification to capture (Android 10+; posts from the shell's package):
~/Library/Android/sdk/platform-tools/adb shell cmd notification post -S bigtext -t "Test title" test_tag "Body text to remind me about"
# Open notification-access settings:
~/Library/Android/sdk/platform-tools/adb shell am start -a android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
```

There are no unit tests yet. To verify a change, build, install and exercise the flow on the device.
1. Post a test notification.
2. Open the app or the "Remind me" Quick Settings tile.
3. Tap the notification and pick "In 1 hour" or a custom time.
4. Check that it appears under Reminders.

To test that reminders fire, set a custom time 1–2 minutes ahead.

## Architecture

All source is in `app/src/main/java/app/schednote/`.

| File | Role |
|---|---|
| `CaptureService.kt` | `NotificationListenerService`. It keeps `active` (a StateFlow of what's in the drawer now) and writes every notification to history. It skips ongoing notifications, group summaries and its own notifications. |
| `Db.kt` | Plain `SQLiteOpenHelper` singleton (no Room). Tables: `history` (14-day retention, deduped on pkg+title+body) and `tasks`. `Db.changes` is a counter StateFlow that the UI watches to know when to reload. |
| `Reminders.kt` | `Reminders` posts the reminder notification (actions: Done / +1 hour / Tomorrow). `Scheduler` handles AlarmManager exact alarms and re-arming. `ReminderReceiver` handles alarm fire and notification actions. `BootReceiver` re-arms after reboot or app update. |
| `SchedNoteTileService.kt` | Quick Settings tile. It opens `MainActivity` with `EXTRA_QUICK`, and the activity closes itself after saving. |
| `MainActivity.kt` | Entry point. Handles tile launches and `ACTION_SEND` text shares. |
| `Ui.kt` | All Compose UI: `MainScreen` (Notifications and Reminders tabs) and `EditorDialog` (title, details, quick-time chips, date and time pickers). |
| `Models.kt` | Data classes: `Captured` (a notification, live or from history) and `Task` (a saved reminder). |
| `Theme.kt` | `SchedNoteTheme`: Material 3 dynamic colors on API 31+, indigo fallback below. Follows the system dark mode. |
| `Times.kt` | Time helpers and display formatting. |
| `Helpers.kt` | Settings intents, the tile-add request (API 33+) and the app icon cache. |
| `SchedNoteApp.kt` | Creates the notification channel and re-arms alarms on start. |

How the pieces connect:
1. The listener sees a notification and writes it to `history`.
2. The user taps it and `EditorDialog` opens.
3. Saving calls `Db.addTask` and then `Scheduler.schedule`, which sets an exact alarm.
4. When the alarm fires, `ReminderReceiver` (`ACTION_FIRE`) calls `Reminders.show`.
5. Tapping the reminder opens the source app via `getLaunchIntentForPackage`.

## Conventions

- Keep it small: one module, no DI framework and no Room. Use the plain SQLite helper; if you add columns, bump the DB version and write `onUpgrade`.
- Database and alarm work runs off the main thread (`Dispatchers.IO` or the service's executor).
- PendingIntent request codes: an alarm uses `taskId`, and the action buttons use `taskId * 10 + slot`. Keep these from colliding.
- All PendingIntents use `FLAG_IMMUTABLE`.
- Everything stays on the device. Don't add the INTERNET permission or analytics, and keep backup and device transfer off (`allowBackup="false"` plus `res/xml/data_extraction_rules.xml`).
- UI strings are English. The user's phone may be set to Hebrew, so keep layouts RTL-safe: use start/end, never left/right.

## Gotchas

- **Notification access** has to be granted by hand in system settings. On Android 13+, sideloaded APKs need *App info → ⋮ → Allow restricted settings* first.
- After a reinstall the listener sometimes doesn't reconnect. `CaptureService.ensureBound()` (called on resume) calls `requestRebind`.
- Exact alarms: `USE_EXACT_ALARM` on API 33+ and `SCHEDULE_EXACT_ALARM` (maxSdk 32) below that. If exact alarms are denied, the code falls back to inexact `setAndAllowWhileIdle`.
- OEM battery killers (Samsung, Xiaomi) can stop the listener. The fix is to set the app's battery usage to Unrestricted.
- `startActivityAndCollapse(Intent)` is deprecated on API 34+. The tile already uses the PendingIntent overload there.
