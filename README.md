# Dayline

Dayline turns your Android call history into a calendar. See how much time you spent on calls this month, tap a date to see who called, or open a contact to add up conversations across their saved numbers.

**[Download Dayline for Android](https://github.com/himanagendra/dayline/releases/latest/download/Dayline.apk)** · [User guide](docs/GUIDE.md) · [Releases](https://github.com/himanagendra/dayline/releases)

Android 8.0 or later. Dayline reads your phone’s system call log and processes it on the device. It requests read access to calls and contacts and has no internet permission.

<p>
  <img src="docs/images/month.png" width="31%" alt="Monthly calendar with call counts and hours and minutes per date">
  <img src="docs/images/day.png" width="31%" alt="One day of fictional calls grouped by caller and sorted by talk time">
  <img src="docs/images/call-log.png" width="31%" alt="Call log showing fictional contacts and a masked unsaved number">
</p>

The screenshots use fictional names, masked numbers and generated calls.

## What you can do

- **Browse by date.** Switch between Month, Week and Day. Each period has call counts and total talk time. The calendar starts at the earliest available live or archived call.
- **Find a person.** Search by name or number. Open a caller to see their all-time count, talk time and individual calls.
- **Inspect a busy day.** Sort callers by latest call, cumulative talk time or name. Expand the timeline to see individual entries.
- **Keep older history.** Back up manually, choose a daily time for calls and contacts, or enable **Real-time backup** to save call-log changes throughout the day. The calendar reads the on-device archive together with the live log, matching overlapping records. Export a ZIP containing call records and contact cards.
- **Personalize and share.** Choose one of six themes and the figures underneath each date. Share the latest APK download link from Settings.

## Install

1. On an Android 8.0 or newer phone, tap **Download Dayline for Android** above. Wait until **Dayline.apk** finishes downloading, then open it in Downloads. This single APK includes the app and its interface for all supported processor types.
2. If Android asks, open **Settings → Allow from this source** for the browser or file manager you used, then return and tap **Install**. If Dayline is already installed, choose **Update** to keep its settings and archive.
3. Open Dayline and allow call-log access. Allow contacts access to display saved names and group a contact’s numbers.
4. To keep calls beyond your dialer’s retention period, open the gear beside **Today**, select **Back up now**, then turn on **Automatic backup** and choose a time.

If Android reports an **invalid package** or a **parsing error**, download a fresh copy of **Dayline.apk** from the release link. The checksum and GitHub source ZIP are separate files. If Android reports a **package conflict**, use an update from the same publisher as your installed copy. Uninstalling Dayline removes its internal archive. If a managed device blocks installation, its administrator controls that setting.

Some Android installers or device policies restrict call-log permission. With an authorized Android debugging connection, the signed APK can also be installed with `adb install -r Dayline.apk`.

## Build from source

Open the project in Android Studio with JDK 17 or 21 and Android SDK Platform 36 installed. From the project root run `./gradlew assembleDebug` on macOS or Linux, or `.\gradlew.bat assembleDebug` on Windows. The debug APK uses the application ID `app.dayline.calendar.qa` so it can be installed alongside the release.

## Distribution

The signed APK for this source revision is in [distribution](distribution/Dayline.apk). Versioned releases include a SHA-256 checksum. The same APK is also published to the repository’s Maven registry as `io.github.himanagendra:dayline`, with artifact type `apk`. Use the download link above to install it on a phone.

[GitHub Packages](https://github.com/himanagendra/dayline/packages) · [GitHub Releases](https://github.com/himanagendra/dayline/releases)
