# WorkTime

An Android app that tracks working time with NFC tags. Put a tag at each place you work
(e.g. Office, Home office, Lab) and tap your phone on it to sign in, sign out or switch place.

- Tap the tag of the place you are at to sign in; tap it again to sign out.
- Tap another place's tag to switch place.
- Your own places: add, rename, recolour, sort and archive them in **Settings → Places**.
- Side trips: a place like "Meeting" can be set to *Side trip*. Tap its tag to go there and
  tap it again to go back to where you came from (one tag in the meeting room is enough).
- Log breaks by hand (no automatic break deduction).
- Daily target hours per weekday, set in Settings. Work on weekends, vacation, sick and
  holiday days has no target, so it all counts as overtime. If your hours change (e.g. from
  1 March 8 h Monday to Thursday), add the change from that date: earlier days keep their
  target and overtime.
- Vacation, sick and holiday days. Public holidays of your federal state are filled in
  automatically (default Lower Saxony).
- Optional **company days off**: days your employer gives off every year (e.g. 24 and 31
  December) have no target and don't use vacation days; single ones (a bridge day) you mark
  on the day or with Book days off.
- **Book days off** for a whole date range at once (weekends and holidays are skipped), from
  the Week or Year tab. Set your **vacation days per year** to see how many are left.
  Optionally **carry over** unused days into the next year; carried days lapse after a date
  of your choice (default 30 September) unless you take them before.
- Optional **overtime off days** (Gleittage): a whole day off that keeps its target, so it is
  paid from your overtime. Turn them on in **Settings → Days off and holidays**.
- **What I did**: a short list of points per day, each with an optional time and an activity
  (Working, Meeting, Business travel or your own, in **Settings → Activities**). The **Week**
  tab collects the week's points and copies them as text, e.g. for a weekly report; Week and
  Year add up the time per activity.
- **Sick leave**: **Report sick** on Today fills in the sick note to the secretary (name, date of
  birth, health insurance number, first day, expected last day; German or English) and opens it
  in your mail app (on the desktop: your mail program, e.g. Thunderbird). You send it; WorkTime
  itself never goes online. The working days in between are marked as sick. Your next entry ends
  the sick leave, frees the sick days still ahead and offers the "back at work" mail (as a
  notification if you signed in by tag). Set it up in **Settings → Sick leave**: name, the
  secretary's address and the language sync with your other devices; **date of birth and
  insurance number stay encrypted on each device** (phone: Android Keystore; desktop: GNOME
  keyring, needs `sudo apt install libsecret-tools`) and are never in backups or sync files.
- **Backup**: save everything as one file, restore it on a new phone, or let the app back up
  automatically into a folder, e.g. in the Seafile or Nextcloud app (see below).
- **Sync** with the WorkTime desktop app for Linux (or another phone) through that folder, both
  ways (see [Desktop app](#desktop-app-linux)).
- Week overview with overtime and your next day off, Month and Year tabs with charts (swipe left
  and right for other weeks, months and years, or tap the week, month or year to jump to any
  other one), manual edits with scroll-wheel time pickers,
  CSV export (German Excel format by default).
- Home screen widget and a "signed in" notification.
- English or German: follows the phone's language, or choose in **Settings → Language and icon**.

All data stays on the phone. There is no account and the app has no internet permission.
Backups and sync go only through the folder you choose.

## Install

Download `WorkTime.apk` from the latest [release](../../releases), open it on the phone and
allow installing from that source. Android 8.0 or newer, with NFC.

## Getting started

1. **Set your hours.** In **Settings → Working hours**, enter your target hours for each weekday
   (e.g. 8, 7:30 or 7.5). The default is 6 h Monday to Friday. When your hours change later,
   tap **Hours change from a date** there instead of overwriting them. Each period can have its
   own **vacation days per year** (e.g. fewer after going from 5 to 4 days a week); in the year of
   the change they are shared out by calendar days and rounded to full days.
2. **Holidays.** In **Settings → Days off and holidays → State**, pick your federal state (default
   Lower Saxony) or *None*. Only holidays of the whole state are added; days that count only
   in some towns (e.g. Assumption Day in parts of Bavaria) you mark by hand.
   Also set your **vacation days per year** on the same page (default 30). Switch on **Carry over
   unused days** if your employer lets you take leftover days into the next year: set the days you
   bring into the year you start tracking, and when carried days lapse (default 30 September, or
   never). If your employer gives days off every year (e.g. 24 and 31 December), switch on
   **Company days off** there and add them.
3. **Set up your places.** Office, Home office and Lab are there to start with. In
   **Settings → Places** you can rename them, add more (e.g. "Meeting" as a side trip),
   change their order or archive the ones you don't need. Archived places keep their old
   entries. A place doesn't need a tag: you can also use its button on the Today tab.
4. **Add your tags.** Any NFC tag works (e.g. cheap NTAG213 stickers): the app only reads its
   ID. Add each tag under **Settings → Tags** and choose its place.
5. **Log breaks.** Start and end breaks in the app: nothing is deducted automatically.
6. **Turn on backups.** See below.

## Updates and your data

Download the new `WorkTime.apk` from the latest release and install it over the old one.
Your recorded times are kept. (Updating from 2.x to 3.0: notes you wrote on single entries
move to that day's "What I did" list.)

**Never uninstall the app.** That deletes all recorded times. If you really have to, save a
backup file first (**Settings → Backup → Save a backup file**) and restore it afterwards.

(Updating to 3.2: each line of "What I did" becomes a point of its own, as *Working*.)

## Backup

In **Settings → Backup**:

- **Automatic backup**: tap it and choose a folder. After changes (once you are signed out)
  and at least once a day, WorkTime writes a new file `worktime-backup-<date>_<time>.json`
  into it and keeps the newest 30. The folder can belong to a cloud app:
  - **Seafile**: install the Seafile app and log in to your server first. In the folder
    picker, open the menu (☰), choose Seafile, go into a library and a folder (e.g.
    `WorkTime`) and tap **Use this folder**. The files go straight to the server.
  - **Nextcloud** works the same way with the Nextcloud app.
  If a backup fails, the app says so when you open it, and the reason is shown in Settings.
- **Save a backup file**: one file with all entries, places, tags, days off, points and
  settings, saved wherever you like.
- **Restore from a backup**: pick a backup file. This replaces everything on the phone
  (it asks first). Backups from older app versions can be restored in newer ones.
  With sync on, the other devices go back to the backup too.
- **Sync with other devices**: needs the automatic backup folder. Turn it on, on every device
  that should share the data (e.g. the phone and the desktop app, which uses the same folder
  through the Nextcloud or Seafile desktop client). Each device writes its own file
  `worktime-sync-<device>.json` into the folder and reads the others'. The phone syncs when the
  app starts or comes to the front, and half a minute after a change; nothing runs in the
  background otherwise. Changes go both ways; if the same entry, day or setting was changed
  on two devices, the later change wins. If that replaced a change made on the other device
  at the same time, Settings › Backup lists it under "changes replaced by sync": each shows
  what is there now and what was replaced, and **Take back** puts the replaced one back on
  all devices. A new device takes over the data that is already
  there. The status notification and the Samsung pill are set per phone and don't sync.

## Worked time in the status bar (Samsung)

While you are signed in, WorkTime can show your worked time today (e.g. `5:42`) in a small
pill in the top left corner, next to the clock. On a break it shows `Break`. This needs
Android 16 (One UI 8 or newer). Samsung only shows the pill after a hidden setting is
turned on:

1. **Turn on developer options.** Open the phone's **Settings → About phone → Software
   information** and tap **Build number** seven times. Enter your PIN if asked. The phone
   then says that developer mode is on.
2. **Allow live notifications.** Go back to **Settings**. At the bottom there is now
   **Developer options**. Open it, find **Live notifications for all apps** and switch it on.
3. **Set up WorkTime.** In the app, go to **Settings → Notifications**. Switch
   **Show while signed in** on and leave **Samsung pill workaround** off (it is off by default
   and only shown on Samsung phones).
4. **Check.** The **Status bar pill** row in the same section should say "on" or "allowed".
   If it says "turned off", tap it and allow live notifications for WorkTime. Then tap a tag:
   the pill appears as soon as you are signed in.

If the pill disappears later, usually after a One UI update, check that **Live notifications
for all apps** is still on.

**Samsung pill workaround** is a fallback if the developer option doesn't help. It also
shows the pill, but Samsung then labels the lock screen card "Gemini Intelligence".

## Desktop app (Linux)

WorkTime for the desktop does everything the phone app does, except reading NFC tags: you sign
in, out and switch place with the buttons on **Today**. Tags are added on the phone; on the
desktop you can rename them, give them another place or remove them. The views are the phone's
tabs and settings side by side in a sidebar; a day opens in a panel on the right.

- **Install** (Debian/Ubuntu), once:

  ```
  curl -fsSL https://noisedistortion.github.io/worktime/install.sh | sh
  ```

  This adds WorkTime's signed package source and installs WorkTime. **Updates then come with the
  normal system updates** (Software Updater / `sudo apt upgrade`). It starts from the app menu
  (Office › WorkTime). A single `.deb` is also attached to each
  [release](../../releases) (`sudo apt install ./worktime_*.deb`, but then no updates).
- **Your data** is in `~/.local/share/worktime/` (a SQLite database `worktime.db`, the settings
  and the sync state). Only one WorkTime runs at a time.
- **Using it with the phone**: in **Backup**, choose the folder that your Nextcloud or Seafile
  desktop client keeps in step (e.g. `~/Nextcloud/WorkTime`), and on the phone choose the same
  folder on the server (see [Backup](#backup)). Turn on **Sync with other devices** on both.
  The desktop syncs when it starts, when its window comes to the front, half a minute after a
  change, every two minutes while it runs, and once more when you close it. Start the desktop
  with sync on before you enter anything there: a new device takes over the data already in
  the folder.
- **Statistics** (desktop only): for a year or one of its months, worked time, days worked,
  time per working day and how much of it is in What I did points; time and days per place and
  per activity; and per task: points with the same text add up, sortable and with a filter.
- **Calendar** (desktop only): WorkTime reads your calendars straight from **Thunderbird** on
  the same computer (e.g. a Nextcloud calendar you added there), with no password and no
  internet. In **Calendar**, switch on the calendars you want; each starts *Off*. With *Auto*,
  events with "Urlaub"/"vacation" in the title or category book vacation on working days,
  "Dienstreise"/"business trip" becomes an entry at the place *Business travel* (all-day trips:
  from 08:00 for that day's target; not where you already have entries) plus a What I did point,
  and other timed events become What I did points with their duration (activity Meeting).
  Declined and cancelled events are left out. A calendar can also be set to take everything as
  meetings, business trips or vacation. The calendar is read at the start, when you come back
  to the window and every 15 minutes if Thunderbird changed something, from your count-from
  date to a year ahead; moved and deleted events follow. Anything you change or delete in
  WorkTime yourself stays as you left it. The results reach the phone through the sync.
  Thunderbird must keep the calendar offline (the default: *Offline support* in the calendar's
  properties).
- Dates are typed as `24.12.2026`, times as `8`, `830` or `8:30`.
- Texts are English or German, following the computer's language.

## Build

Needs JDK 21 and the Android SDK (compileSdk 37).

```
./gradlew test assembleRelease
```

The APK is in `app/build/outputs/apk/release/`. The release build is signed with the local
debug key.

Desktop app:

```
./gradlew :desktop:test :desktop:run      # tests, then start it
./gradlew :desktop:packageDeb             # desktop/build/compose/binaries/main/deb/
./gradlew :desktop:packageAppImage        # desktop/build/compose/binaries/main/app/
./gradlew :desktop:renderPanes -Pout=shots    # every view with demo data as PNG, no screen needed
```

Publishing a desktop version: push a tag `desktop-vX.Y.Z` (higher than the last one). The workflow
`.github/workflows/desktop-release.yml` tests and builds the `.deb`, attaches it to a GitHub
release and publishes the signed APT repository (`desktop/packaging/apt-repo.sh`) on GitHub Pages;
installed copies update from there. Set up once in the repository settings: Pages › Source
"GitHub Actions"; Environments › github-pages › allow the tag pattern `desktop-v*`; the secret
`APT_GPG_PRIVATE_KEY` (the repository's signing key, armored; `APT_GPG_PASSPHRASE` if it has one).
Keep a copy of that key: a new key means everyone has to run the install line again.

## License

MIT, see [LICENSE](LICENSE).
