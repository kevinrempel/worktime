# WorkTime

An Android app that tracks working time with NFC tags. Put a tag at each place you work
(e.g. Office, Home office, Lab) and tap your phone on it to sign in, sign out or switch place.

- Tap the tag of the place you are at to sign in; tap it again to sign out.
- Tap another place's tag to switch place.
- Your own places: add, rename, recolour, sort and archive them in **Settings → Places**.
- Side trips: a place like "Meeting" can be set to *Side trip*. Tap its tag to go there and
  tap it again to go back to where you came from (one tag in the meeting room is enough).
- Log breaks by hand (no automatic break deduction).
- **Contracts** (Settings → Contracts): each with a period, target hours per weekday and
  vacation days per year. Every day uses the contract that applies on that day, so new hours
  don't change past overtime. Work on days without a target counts as overtime.
- **Vacation**: allowance from the contracts (shared out for part years), taken, planned and
  remaining days; leftover days carry into the next year.
- Vacation, sick, holiday and **company days off**. Company days off (e.g. 24 and 31 December)
  can be set once for every year and don't use vacation days. Lower Saxony public holidays are
  filled in automatically.
- **What I did**: points per day, each with an optional time and an activity (Working,
  Meeting, Business travel, or your own in Settings → Activities). The day shows how much of
  the worked time is assigned. The **Week** tab collects the week's points and copies them as
  text, e.g. for a weekly report.
- **Year** tab: every month with working, vacation, sick and free days, target, worked time
  and difference; vacation overview; statistics per activity, task and place for the year or
  a month.
- Week overview with overtime and your next day off, history with charts, manual edits,
  CSV export (German Excel format by default).
- Home screen widget and a "signed in" notification.
- English or German: follows the phone's language, or choose in **Settings → Language**.
- Backup file and restore, plus automatic backups into a folder you choose, e.g. in the
  Nextcloud app (see [Backup](#backup)).
- **Sync** between phones and the **desktop app for Debian** through the same folder
  (see [Sync and desktop app](#sync-and-desktop-app)).
- **Calendar import**: meetings, business trips and vacation from the work calendars you choose
  (see [Calendar](#calendar)).
- **Sick leave**: a profile and your company mail account; *Report sick* mails the secretary,
  and your first entry afterwards reports that you are back (see [Sick leave](#sick-leave)).

Your data stays on your devices and in the folder you choose. There is no account, no
tracker and no Google service, so WorkTime runs on de-Googled systems such as /e/OS,
LineageOS and GrapheneOS. The app only goes online to send the sick-leave mails through
your company's mail server, if you set that up.

## Install

**With an F-Droid app (recommended, gets updates automatically):** WorkTime is in the
[IzzyOnDroid](https://apt.izzysoft.de/fdroid/) repository. Some F-Droid apps (e.g. Droid-ify)
already include that repository; in the official F-Droid app, add it first under
Settings → Repositories (or scan the QR code on the IzzyOnDroid page).

**By hand:** download `WorkTime.apk` from the latest [release](../../releases), open it on the
phone and allow installing from that source.

Android 8.0 or newer. NFC is optional: without it you use the buttons in the app and the widget.

## Getting started

1. **Set your hours.** In **Settings → Contracts**, edit the contract: target hours for
   each weekday (e.g. 8, 7:30 or 7.5) and your vacation days per year. When your hours change,
   add a new contract from that date. Company days off go under **Settings → Company days off**.
2. **Holidays.** Public holidays are filled in for Lower Saxony. If you work somewhere else,
   switch them off in **Settings** and add your holidays as days off by hand.
3. **Set up your places.** Office, Home office and Lab are there to start with. In
   **Settings → Places** you can rename them, add more (e.g. "Meeting" as a side trip),
   change their order or archive the ones you don't need. Archived places keep their old
   entries. A place doesn't need a tag: you can also use its button on the Today tab.
4. **Add your tags.** Any NFC tag works (e.g. cheap NTAG213 stickers): the app only reads its
   ID. Add each tag under **Settings → NFC tags** and choose its place.
5. **Log breaks.** Start and end breaks in the app: nothing is deducted automatically.

## Updates and your data

Updates from the F-Droid app, or a new `WorkTime.apk` installed over the old one, keep your
recorded times. (Updating from 2.x to 3.0: notes you wrote on single entries move to that day's
"What I did" list.)

**Uninstalling deletes all recorded times.** Save a backup first (see below).

**Coming from 3.0.2 or older:** from 3.2.0 on, WorkTime is signed with a new key, so the new
version can't be installed over the old one. Do this once:

1. Update to **3.1.0** from the [releases](../../releases) (still installs over the old app).
2. **Settings → Backup → Save a backup file.**
3. Uninstall WorkTime, install 3.2.0 or newer (from IzzyOnDroid or the releases).
4. **Settings → Backup → Restore from a backup.**

After that, updates install normally again.

## Backup

**By hand:** **Settings → Backup → Save a backup file** writes one JSON file with everything:
entries, breaks, tags, places, days off, "What I did" notes and settings. **Restore from a
backup** replaces all data on the phone with the file's content, e.g. on a new phone.

**Automatically:** **Settings → Automatic backup → Choose** a folder. WorkTime then saves a new
file there about a minute after each change once you are signed out (while signed in at most
every 6 hours), and at least once a day. It keeps the newest 30 of its own files and never
touches other files in the folder.

WorkTime has no internet permission. To back up to a server, pick a folder that another app
provides or syncs:

- **Nextcloud or Murena Workspace:** install the Nextcloud app and sign in (Murena Workspace
  runs on Nextcloud: server `https://murena.io` for a Murena account, or your own server). In the folder picker, open the menu, choose
  **Nextcloud** and create or pick a folder such as `WorkTime`. Files go straight to the server.
- **Any WebDAV server:** with DAVx⁵ (WebDAV mounts), the server shows up in the folder picker
  the same way.
- **A synced folder:** a folder on the phone that Syncthing, FolderSync or similar keeps in sync.

The files are plain JSON (`worktime-backup-2026-12-19_173012.json`), so scripts can read them
too.

## Sync and desktop app

Phones and computers keep the same data by sharing one folder, e.g. a Nextcloud folder:

- **Phone:** Settings → Automatic backup → choose the folder (e.g. in the Nextcloud app), then
  switch on **Sync through the backup folder**.
- **Computer:** the desktop app (below) → Settings → **Choose folder…** → the same folder as
  the Nextcloud desktop client keeps it on disk, e.g. `~/Nextcloud/WorkTime`.

Each device writes only its own file (`worktime-sync-<device>.json`) and reads the others'. The
data is split into small records (one entry with its breaks, one day's "What I did", one
contract, …); when the same record was changed on two devices, the later change wins.
Deletions sync too. The phone syncs when it starts, when you open it, and half a minute after a
change; the desktop app every two minutes and after changes.

Phone-only settings (notification, Samsung workaround) and the mail password don't sync.

### Desktop app (Debian)

A Compose Multiplatform app in `desktop/` that uses the same code for data, calculations,
backup and sync as the phone (`shared/`). It has Today, Week, Year, a day editor and all
settings. No NFC: sign in with the buttons. Its data is in `~/.local/share/worktime/state.json`,
its settings (sync folder, mail password) in `~/.config/worktime/desktop.properties` (readable
only by you).

```
./gradlew :desktop:run                # start it
./gradlew :desktop:packageDeb         # .deb in desktop/build/compose/binaries/main/deb/
sudo apt install ./desktop/build/compose/binaries/main/deb/worktime_*.deb
```

## Calendar

**Settings → Calendar → Import from calendars** (asks for the calendar permission). WorkTime
reads the phone's calendar store: Samsung Calendar, Google, Exchange, and Nextcloud/CalDAV
calendars synced with DAVx⁵ (on /e/OS the Murena account does this).

Every calendar starts **Off**: nothing is read from it. Give your work calendars a role:

| Role | What happens |
|---|---|
| Automatic | Title with "Urlaub/Vacation/Ferien" → vacation, "Dienstreise/Business trip/Travel" → business trip, other timed events → meeting, other all-day events → nothing |
| Meetings | Each event becomes a point of What I did, with its time and the activity Meeting |
| Business trips | An entry at the place "Business travel" for the trip's time (all-day: the contract's hours from 8:00) and a point with the activity Business travel |
| Vacation | The working days in the event are marked as vacation |

The import runs at the start, when you open the app (at most every 15 minutes) and on
**Import now**, for the last 60 days and the next year. Changes and deletions in the calendar
are followed. Anything you change or remove by hand in WorkTime is left alone from then on.
Declined invitations are skipped. Imported items reach the desktop app through the sync.

## Sick leave

1. **Settings → Profile:** name, date of birth, health insurance number, secretary's email.
2. **Settings → Company mail:** SMTP server, encryption (STARTTLS, port 587, or SSL/TLS, port
   465), user name, password, sender address, language of the mails. **Send test mail** checks
   it. The password stays encrypted on the phone (Android Keystore) and is never synced or
   backed up.
3. **Today → Report sick:** first and expected last day. WorkTime shows the mail, sends it to
   the secretary (with name, date of birth and insurance number) and marks the working days as
   sick.
4. When you record work again (sign in, or add an entry), WorkTime mails the secretary that
   you started work again normally that day and frees the sick days still ahead. Switch this
   off under **Mail when work starts again**. If sending fails, it is tried again with your
   next entry.

The desktop app has the same profile, mail settings and *Report sick*.

## /e/OS and other Android without Google

WorkTime works fully on /e/OS: it uses no Google services and no network. Notes:

- Install it from IzzyOnDroid with an F-Droid app (see [Install](#install)); App Lounge doesn't
  list IzzyOnDroid apps.
- There is no Google backup on /e/OS: set up the [automatic backup](#backup), e.g. to your
  Murena Workspace through the Nextcloud app.
- The status bar pill needs Android 16. Whether the system shows it depends on the /e/OS
  build; **Settings → Notifications → Status bar pill** shows what the phone does. The normal
  "signed in" notification works on every version.
- The Samsung pill workaround only appears on Samsung phones.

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
   **Show while signed in** on and leave **Samsung pill workaround** off (the default).
4. **Check.** The **Status bar pill** row in the same section should say "on" or "allowed".
   If it says "turned off", tap it and allow live notifications for WorkTime. Then tap a tag:
   the pill appears as soon as you are signed in.

If the pill disappears later, usually after a One UI update, check that **Live notifications
for all apps** is still on.

**Samsung pill workaround** is a fallback if the developer option doesn't help. It also
shows the pill, but Samsung then labels the lock screen card "Gemini Intelligence".

## Build

Needs JDK 21 and the Android SDK (compileSdk 37).

```
./gradlew test assembleRelease
```

The APK is in `app/build/outputs/apk/release/`. It is signed with the release key if one is
configured in `keystore.properties` (see [SIGNING.md](SIGNING.md)); otherwise it is unsigned.
Store texts and graphics are in `fastlane/metadata/android/`.

## License

MIT, see [LICENSE](LICENSE).
