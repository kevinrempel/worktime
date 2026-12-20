# WorkTime: notes for Claude Code

Android app (Kotlin, Jetpack Compose, Room). NFC tags sign you in, out or switch place.
Package `com.kevinrempel.worktime`, sources under `app/src/main/java/com/kevinrempel/worktime/`.

## Where things live
- `data/Database.kt`: Room entities (Place, NfcTag, WorkSession, BreakEntry, DayOff, DayNote), DAO, DB version and migrations (`MIGRATION_1_2`, `MIGRATION_2_3`). `DayType` enum and `DayOff` (manual day types) are here.
- `data/WorkRepository.kt`: all rules. `applyPlace` = scan logic (same place signs out, other place switches, side trips go back), breaks, manual edits, `setDayType`.
- `data/Snapshot.kt`: read model for the UI. Worked time, targets, overtime balance (`balanceUntil`), next day off. `TimeCalc` = time maths.
- `data/Holidays.kt`: public holidays (Easter-based). `data/Settings.kt`: `AppSettings` in SharedPreferences.
- `ui/`: one file per screen (`TodayScreen`, `WeekScreen`, `HistoryScreen`, `DayScreen`, `SettingsScreen`, `PlacesScreen`, `TagsScreen`), `Root.kt` = tabs and navigation, `Components.kt` = shared widgets, `Theme.kt` = fixed pastel palette, `Labels.kt` = enum → string.
- `notify/`: status notification (pill) and break alarm. `widget/`: home-screen widget. `export/CsvExport.kt`: CSV.
- Strings: `res/values/strings.xml` (English) and `res/values-de/strings.xml` (German). Every new string goes into both.
- Tests: `app/src/test/` (`RepositoryTest` with `FakeDao`, `TimeCalcTest`).
- `mockup/`: old HTML design mockups, not part of the app.

## Rules for changes
- A new DB column or table needs a version bump plus a migration. Never lose user data: users only ever update, never reinstall.
- Raise `versionCode` in `app/build.gradle.kts` for every release; keep signing with the debug key.
- The app is edge-to-edge: a new text field needs `imePadding()` on its scroll container and must clear focus on ON_STOP (see `NotesEditor`).
- Keep the README in step when settings or labels change (colleagues set the app up from it).

## Working efficiently
- Big files (`Components.kt`, `HistoryScreen.kt`, `SettingsScreen.kt`): grep first, then read line ranges.
- Build quietly: `./gradlew -q test assembleRelease 2>&1 | tail -30`.
