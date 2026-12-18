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
  holiday days has no target, so it all counts as overtime.
- Vacation, sick and holiday days; Lower Saxony public holidays are filled in automatically.
- **What I did**: a short bullet list per day. The **Week** tab collects the week's points
  and copies them as text, e.g. for a weekly report.
- Week overview with overtime and your next day off, history with charts, manual edits,
  CSV export (German Excel format by default).
- Home screen widget and a "signed in" notification.
- English or German: follows the phone's language, or choose in **Settings → Language**.

All data stays on the phone. There is no account and no sync.

## Install

Download `WorkTime.apk` from the latest [release](../../releases), open it on the phone and
allow installing from that source. Android 8.0 or newer, with NFC.

## Getting started

1. **Set your hours.** In **Settings**, enter your target hours for each weekday
   (e.g. 8, 7:30 or 7.5). The default is 6 h Monday to Friday.
2. **Holidays.** Public holidays are filled in for Lower Saxony. If you work somewhere else,
   switch them off in **Settings** and add your holidays as days off by hand.
3. **Set up your places.** Office, Home office and Lab are there to start with. In
   **Settings → Places** you can rename them, add more (e.g. "Meeting" as a side trip),
   change their order or archive the ones you don't need. Archived places keep their old
   entries. A place doesn't need a tag: you can also use its button on the Today tab.
4. **Add your tags.** Any NFC tag works (e.g. cheap NTAG213 stickers): the app only reads its
   ID. Add each tag under **Tags** and choose its place.
5. **Log breaks.** Start and end breaks in the app: nothing is deducted automatically.

## Updates and your data

Download the new `WorkTime.apk` from the latest release and install it over the old one.
Your recorded times are kept. (Updating from 2.x to 3.0: notes you wrote on single entries
move to that day's "What I did" list.)

**Never uninstall the app.** That deletes all recorded times. If you really have to, export
a CSV first.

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
   **Show while signed in** on and leave **Samsung pill workaround** off.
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

The APK is in `app/build/outputs/apk/release/`. The release build is signed with the local
debug key.

## License

MIT, see [LICENSE](LICENSE).
