# SchedNote

Turn any Android notification into a reminder for a specific date and time.

## What it does

- **Captures every notification** (needs notification access). It keeps a searchable list of what's in your drawer now, plus two weeks of history, so a notification you swiped away can still be recovered.
- **Tap a notification → pick when.** Quick choices are *In 1 hour*, *In 3 hours*, *This evening*, *Tomorrow 9:00* and *Next week*, or you can pick any date and time. You can edit the title and details, and optionally clear the original from the drawer.
- **The reminder fires at that exact time** as a new notification showing the original app's name. Tapping it opens that app. Its buttons are **Done**, **+1 hour** and **Tomorrow**.
- **"Remind me" Quick Settings tile:** pull down the drawer, tap the tile, pick the notification, pick a time. The app closes and you're back where you were.
- **Share sheet:** share text from any app → *Remind me later*.
- **Reminders tab:** upcoming and done reminders. You can check them off, delete them, tap one to reschedule it, or use **+** to add your own.
- Reminders survive reboots and app updates. Everything stays on the phone: there's no internet permission, and Android backup is turned off. That also means reminders don't carry over to a new phone.

## Build and install

1. Install [Android Studio](https://developer.android.com/studio) and open this `SchedNote` folder. Let it sync; the first sync downloads Gradle and the libraries.
2. On the phone, enable **Developer options → USB debugging** and connect it by cable (or use Wireless debugging).
3. Press **Run ▶**. Android Studio builds the app and installs it.

To get an APK file instead, use **Build → Build App Bundle(s) / APK(s) → Build APK(s)** and copy `app/build/outputs/apk/debug/app-debug.apk` to the phone.

Requirements: Android 8.0 or newer. Built for Android 15 (targetSdk 35).

## First run

1. Allow notifications. This is how reminders reach you.
2. Tap **Grant access** and switch SchedNote on in *Notification access*.
   - **If the switch is greyed out** (Android 13+ when the APK is installed from a file), open **App info → ⋮ (top right) → Allow restricted settings**, then try again. Installing straight from Android Studio usually avoids this.
3. Add the tile: **⋮ → Add Quick Settings tile** (Android 13+), or edit your Quick Settings and drag **Remind me** in.
4. Samsung, Xiaomi and some other phones kill background apps aggressively. Set SchedNote's battery usage to **Unrestricted** so it keeps capturing notifications and reminders arrive on time.

## What gets captured

Most notifications are captured. Ongoing ones, like music players, downloads and navigation, are skipped, and so are "group summary" bundles such as "3 new messages"; the individual messages inside them are kept.

## Project layout

| File | What it does |
|---|---|
| `CaptureService.kt` | NotificationListenerService: live drawer list plus history recording |
| `Db.kt` | SQLite storage (history, reminders) |
| `Reminders.kt` | Posting reminder notifications, alarm scheduling, action/boot receivers |
| `SchedNoteTileService.kt` | Quick Settings tile |
| `Ui.kt` | Compose screens and the reminder editor dialog |
| `MainActivity.kt` | Entry point; handles the tile and share intents |

## License

[MIT](LICENSE)
