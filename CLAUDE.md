# WorkTime: notes for Claude Code

Android app (Kotlin, Jetpack Compose, Room) plus a Linux desktop app (Compose Multiplatform, `desktop/`). NFC tags sign you
in, out or switch place. Package `com.kevinrempel.worktime`. Android sources under `app/src/main/java/com/kevinrempel/worktime/`;
data, calculations, backup and sync without Android classes under `shared/src/main/kotlin/com/kevinrempel/worktime/` (compiled
into both apps as an extra source folder). In `shared/` only Room's annotations are allowed, no `android.*`
(`SharedSourcesTest` checks). `sharedUi/` = Compose code both apps compile (palette `Theme.kt`, place colours/icons
`PlaceStyle.kt`); no `android.*` there either.

## Where things live
- `shared/…/data/Database.kt`: Room entities (Place, NfcTag, WorkSession, BreakEntry, DayOff, HoursChange, Activity, DayTask, CompanyDay) and the DAO. `app/…/data/AppDatabase.kt`: DB version and migrations (`MIGRATION_1_2` … `MIGRATION_5_6`). `DayType` enum and `DayOff` (manual day types) are here. `CompanyDay` = recurring company day off ("MM-dd"); `Snapshot.defaultType` makes it `COMPANY` on workdays while `companyDaysOff` is on (a public holiday wins). Hours: settings' weekday targets apply until the first `HoursChange`; each change applies from its date until the next. `HoursChange.vacationDays` (null = as before) sets the vacation days per year; `Snapshot.vacationAllowance` shares a year with a change out by calendar days, rounded to full days. Never use `settings.vacationDaysPerYear` for a year.
- `shared/…/data/WorkRepository.kt`: all rules. `applyPlace` = scan logic (same place signs out, other place switches, side trips go back), breaks, manual edits, `setDayType`.
- `shared/…/data/Snapshot.kt`: read model for the UI. Worked time, targets (`targetMinutesFor` uses the hours that apply on a date; never use `settings.targetMinutesFor` for a day), overtime balance (`balanceUntil`), next day off, "What I did" points (`tasksOn`, `byActivity`). `TimeCalc` = time maths.
- `shared/…/data/Backup.kt`: JSON backup format (`BackupCodec`). A new table or setting must go into the backup too. `backup/AutoBackup.kt`: backup files and the automatic backup into a SAF folder (Seafile/Nextcloud app).
- `shared/…/data/Holidays.kt`: public holidays (Easter-based). `shared/…/data/Settings.kt`: `AppSettings` and `SettingsSource`; `app/…/data/SettingsStore.kt` keeps them in SharedPreferences. `shared/…/Format.kt`: time/duration formatting.
- `shared/…/sync/Sync.kt`: two-way sync through the backup folder. `SyncRecords` splits the data into records (keys like `session:<id>`, `dayoff:<date>`, `tasks:<date>`, `hours:<date>`), `SyncMerge` keeps the newer version of each (a record's `base` = the version it was made on top of; two changes that didn't know of each other are a `SyncConflict`, kept in `ConflictLog` with "take back", listed in Settings › Backup via `ui/SyncLabels.kt`), `SyncTracker` notices changes by comparing fingerprints (nothing else needs to tell it), `SyncEngine` runs one sync. `backup/SyncManager.kt`: the Android side (start, resume, 30 s after a change). New places, entries, breaks and activities get random ids (`Ids.next()`) so devices never collide.
- `ui/`: tabs Today · Week · Month (`HistoryScreen`) · Year (`YearScreen` + `YearView`) · Settings. Week/Month/Year swipe with `rememberPeriodPager` (page `PAGER_NOW` = current period). `SettingsScreen` = menu, `SettingsPageScreen` = its sub-pages (enum `SettingsPage`), `SettingsSections` = hours and backup; Places, Activities and Tags have their own screens. `DayScreen`, `TasksEditor` = "What I did" editor, `Root.kt` = tabs and navigation, `Components.kt` = shared widgets, `Theme.kt` = fixed pastel palette, `Labels.kt` = enum → string.
- `notify/`: status notification (pill) and break alarm. `widget/`: home-screen widget. `shared/…/export/CsvExport.kt`: CSV contents; `export/CsvFile.kt` writes them to a picked file.
- `desktop/`: same data and rules, its own screens. `DesktopApp.kt` = the desktop's MainViewModel (all actions); `data/DesktopDatabase.kt` = Room on SQLite (bundled driver), same entities/DAO, its OWN version number; `data/FileSettings.kt` = settings in `settings.json` (backup format), `DesktopPrefs` = desktop-only values; `backup/DesktopBackup.kt` = automatic backup into a plain folder (rules in `shared/…/data/BackupFolder.kt`, shared with the phone) and `DesktopSync` (start, focus, 30 s after a change, every 2 min, on close). `Strings.kt` reads the app's `strings.xml` (copied in at build time): `tr("key", …)`, `trn(…)`; desktop-only texts are `dt_*` keys at the end of both strings files. `ui/Shell.kt` = sidebar (`Pane`) + view + day panel (`Navigator.openDay`), `ui/screens/*Pane.kt` = the views, `ui/Components.kt` = port of the phone's widgets, `ui/DesktopWidgets.kt` = page frame, period arrows, typed time/date fields, file dialogs. Data in `~/.local/share/worktime` (`-Dworktime.dataDir` to change).
- Strings: `res/values/strings.xml` (English) and `res/values-de/strings.xml` (German). Every new string goes into both.
- Tests: `app/src/test/` (`RepositoryTest` with `FakeDao`, `TimeCalcTest`, `BackupTest`, `SharedSourcesTest`); `desktop/src/test/` (`DesktopDataTest` = real SQLite + sync through a folder, `StringsTest` = every key the desktop uses exists in EN and DE).
- `mockup/`: old HTML design mockups, not part of the app.

## Rules for changes
- A new table or setting must go into the sync too: a record key in `SyncRecords.of`/`build`; a phone-only setting goes into `sharedSettings`/`withSharedSettings`. New rows of synced tables get `Ids.next()`.
- A new DB column or table needs a version bump plus a migration in BOTH databases (`app/…/AppDatabase.kt` and `desktop/…/DesktopDatabase.kt`, which counts its own versions). Never lose user data: users only ever update, never reinstall.
- A new feature = logic in `shared/` (never in a screen) + a screen in `app/…/ui` + a screen in `desktop/…/ui/screens`. Some people use only the desktop: it must offer every function except NFC, notifications and the widget. Phone-only code stays in `app/`.
- Raise `versionCode` in `app/build.gradle.kts` for every release (and keep `appVersion` in `desktop/build.gradle.kts` = `versionName`); keep signing with the debug key.
- The app is edge-to-edge: a new text field needs `imePadding()` on its scroll container and must clear focus on ON_STOP (see `TasksEditor`).
- Keep the README in step when settings or labels change (colleagues set the app up from it).

## Working efficiently
- Big files (`Components.kt`, `HistoryScreen.kt`, `SettingsScreen.kt`): grep first, then read line ranges.
- Build quietly: `./gradlew -q test assembleRelease 2>&1 | tail -30` (all modules; desktop alone: `:desktop:test`).
- Look at desktop screens without a display: `./gradlew -q :desktop:renderPanes -Pout=$PWD/shots [-Ppanes=TODAY,WEEK] [-Plang=de]`, then view the PNGs (demo data from `RenderPanes.kt`, never your own).
