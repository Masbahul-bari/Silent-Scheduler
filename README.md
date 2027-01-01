# Silent Scheduler

An Android app that looks like an alarm clock and switches your phone to **Silent** or **Vibrate** on a
schedule, then switches it **back** when the time is over. Built for salat times and office meetings.
Kotlin, Android framework only (no libraries), Android 8.0+.

## Preview
<img src="docs/preview.gif" alt="Silent Scheduler: quick silence with the wheel time picker, then the salat and meeting list" width="300">

Open `preview.html` in any browser for an interactive preview of the main screen. Tap **Until…** or a meeting
time to try the wheel time picker (turn sound on for the tick). The times shown are examples.

## Install
Copy `SilentScheduler.apk` to your phone and open it (allow "Install unknown apps"), or with USB debugging:
`adb install -r SilentScheduler.apk`

## First run
1. **Allow Do Not Disturb access** (orange card). Android won't let any app turn on Silent without it.
2. **Allow alarms & reminders** if asked (Android 12), and allow notifications.
3. ⚙ Settings → **Use my location** (or enter coordinates) → check the adhan times against your mosque.
4. Switch on the prayers you want. Tap a prayer to set *start offset after adhan* and *duration*.
5. Tap **+** to add meetings: fixed start/end time, Silent or Vibrate, repeat days or one time only.
6. On Xiaomi/Oppo/Vivo/Realme/Samsung: Settings → *Turn off battery optimisation* and allow Autostart.

## How it behaves
- Overlapping windows merge; Silent wins over Vibrate.
- When the last window ends, the ringer goes back to what it was before (or always to Ring, if you pick that in
  Settings). If you changed the ringer yourself in the meantime, the app leaves your change alone.
- Notification during quiet time with **End now**, which restores the ringer immediately.
- **Quick silence**: 15 min / 30 min / 1 h / 2 h / until a set time, starting now.
- One-time schedules turn themselves off after they run, like a one-off alarm.
- Runs on exact alarms (no background service, no battery drain). Re-plans after reboot, clock or time-zone changes.

## Build
`gradle assembleDebug` (JDK 17+, Android SDK 37). Tests: `gradle testDebugUnitTest`.

## Code
```
Schedule.kt   data model (fixed-time or prayer-anchored window, mode, repeat days)
Store.kt      SharedPreferences: schedules, settings, saved ringer state
Prayer.kt     offline prayer-time calculation (Karachi, MWL, ISNA, Egypt, Umm al-Qura; Hanafi/Standard Asr)
Engine.kt     works out active windows → sets/restores ringer → arms the next exact alarm
Receivers.kt  alarm, boot/time-change, notification "End now"
Wheel.kt      iOS-style wheel time picker with tick sound and vibration
MainActivity / EditActivity / SettingsActivity   UI (built in code, dark alarm-clock style)
```
