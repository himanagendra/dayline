# Using Dayline

Start on **Calendar** for a period summary, **People** for a contact’s total, or **Call log** for individual calls. All examples below are generated. The unknown caller appears as `+91 XXXX XX 0142`.

## Read the calendar

Month is the default view. With **Both** selected in Settings, the number on the left under a date is its call count and the value on the right is hours and minutes. For example, **3** and **1:12** means three calls totaling one hour and 12 whole minutes. Dayline adds the recorded seconds before displaying whole minutes. A total under one minute shows **0:00**. Open the date for durations down to the second. Missed calls count toward the number of calls and add zero talk time.

Tap **Week** for seven dates and their daily totals. Tap a date in either view to open its day. The arrows skip days, weeks and months with no calls. Tap the period title to choose a year and month from your history. Only dates with live or archived calls can be selected, including dates with missed calls. **Today** returns to today when it has calls. Otherwise **Latest call** returns to the most recent date with a call. **All time** summarizes the full history available to Dayline.

<p>
  <img src="images/month.png" width="30%" alt="Month view showing a count and duration underneath each date">
  <img src="images/week.png" width="30%" alt="Week view with daily totals">
  <img src="images/choose-date.png" width="30%" alt="Choose a date from months and years with calls">
</p>

## See who you talked to

Open a date and choose **Latest call**, **Talk time** or **Name A–Z**. Each row combines that caller’s calls for the selected day. **Show calls** expands the individual timeline. Tap a person to open their all-time history.

In **People**, search for a name or phone number. **Call history** lists callers by total talk time. **Contacts** lets you pick a saved contact, including a contact with no calls. A profile shows counts by call type, total talk time and the individual entries. Durations come from Android’s recorded seconds for incoming and outgoing calls.

<p>
  <img src="images/day.png" width="30%" alt="Day view sorted by cumulative talk time">
  <img src="images/people.png" width="30%" alt="People directory with fictional contacts">
  <img src="images/contact.png" width="30%" alt="A fictional contact’s all-time totals and individual calls">
</p>

## Browse individual calls

Tap **Call log** at the bottom right. Calls appear newest first under date headings. Use **All**, **Incoming**, **Outgoing** or **Missed** to filter the list. Each row shows the caller, time, direction and duration. Tap a row for that caller’s profile, or use **Show more** for older entries.

<img src="images/call-log.png" width="360" alt="Recent individual calls, including a masked unknown number">

## Change the appearance

Tap the **gear beside Today**. Select Grove, Black & white, Pure black, Graphite grey, Ocean blue, or Plum & rose. Under **Under each date**, select **Calls only**, **Hours only**, or **Both**. Both duration options use hours and minutes in the month and week grids. Changes apply immediately and persist when you reopen Dayline.

## Keep an archive

1. In **Settings → Daily backup**, tap **Back up now** to capture the calls and contacts currently available.
2. Turn on **Automatic backup** and choose the local time. Settings shows the next scheduled run and the last successful backup. Android can delay background work under battery or device restrictions.
3. Continue using Calendar, People and Call log normally. Dayline combines the saved archive with current records. Repeated backups update overlapping calls and contact cards. Turning off automatic backup preserves the existing archive.
4. Tap **Export a copy** and select a destination to keep a ZIP outside the app. It contains `calls.jsonl` with one call per line and `contacts.vcf` with contact cards. A copy saved outside Dayline survives clearing app data or uninstalling. Treat it as personal information.

**Real-time backup** is a separate switch under **Automatic backup**. Turning it on saves the call log already on the phone. It then watches for Android to add or update a call and saves its recorded type and duration. Allow the optional Phone permission for extra checks at ringing, answering and disconnect. Missed, declined and outgoing calls are included when the dialer logs them. A ring by itself does not establish an answered call or a talk duration.

The daily schedule still controls the full contact-card backup. With real-time backup alone, you can export archived call rows and any previously backed-up cards. Switching real-time backup off keeps the archive. Android can delay background work, particularly when the phone is idle or background use is restricted. After a force-stop, open Dayline again so it can catch up from the available call log.

The first backup can capture only the history Android still exposes. Dayline reads its internal archive automatically. The exported ZIP is for safekeeping or use with other tools. This version has no ZIP import screen.

## Share Dayline

In **Settings → Share Dayline**, tap **Share download link** and choose a recipient or **Copy** in the Android share sheet. The recipient gets the latest signed APK from GitHub. The shared text contains only the public download URL.

<p>
  <img src="images/settings.png" width="43%" alt="Settings showing six themes and three date-display options">
  <img src="images/backup-share.png" width="43%" alt="Backup schedule, export control and Share download link button">
</p>
