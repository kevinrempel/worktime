# WorkTime

An Android app that tracks working time with NFC tags. Put a tag at each place you work
(Office, Home office, Lab) and tap your phone on it to sign in, sign out or switch place.

- Tap the tag of the place you are at to sign in; tap it again to sign out.
- Tap another place's tag to switch place.
- Log breaks by hand (no automatic break deduction).
- Daily target hours per weekday, set in Settings.
- Vacation, sick and holiday days; Lower Saxony public holidays are filled in automatically.
- History with charts, manual edits with notes, CSV export (German Excel format by default).
- Home screen widget and a "signed in" notification.

All data stays on the phone. There is no account and no sync.

## Install

Download `WorkTime.apk` from the latest [release](../../releases), open it on the phone and
allow installing from that source. Android 8.0 or newer, with NFC.

## Getting started

1. **Set your hours.** In **Settings**, enter your target hours for each weekday
   (e.g. 8, 7:30 or 7.5). The default is 6 h Monday to Friday.
2. **Holidays.** Public holidays are filled in for Lower Saxony. If you work somewhere else,
   switch them off in **Settings** and add your holidays as days off by hand.
3. **Add your tags.** Any NFC tag works (e.g. cheap NTAG213 stickers): the app only reads its
   ID. Add each tag under **Tags** and choose its place (Office, Home office or Lab).
4. **Log breaks.** Start and end breaks in the app: nothing is deducted automatically.

## Updates and your data

Download the new `WorkTime.apk` from the latest release and install it over the old one.
Your recorded times are kept.

**Never uninstall the app.** That deletes all recorded times. If you really have to, export
a CSV first.

### Samsung status bar pill

On One UI the small status bar pill needs **Developer options → Live notifications for all
apps** switched on.

## Build

Needs JDK 21 and the Android SDK (compileSdk 37).

```
./gradlew test assembleRelease
```

The APK is in `app/build/outputs/apk/release/`. The release build is signed with the local
debug key.
