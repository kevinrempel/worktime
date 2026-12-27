# Signing WorkTime

Up to 3.4.1 every release was signed with the debug key of the machine that built it
(`CN=Android Debug`, SHA-256 `52:9A:1F:75:21:B3:7D:5B:AB:A2:2D:99:49:D8:57:E1:56:4D:12:68:75:41:BB:A4:10:F2:9C:57:F5:C9:6B:44`).
That works, but a debug key is not meant for publishing: its password is the well-known
`android`, and stores like IzzyOnDroid want a real release key.

Changing the key normally means uninstalling, which deletes all recorded times. Android 9 and
newer can avoid that: an APK carries the **key history** (the *lineage*, APK Signature Scheme
v3), in which the old key vouches for the new one. A phone that has a release signed with the
old key then takes the new release as a normal update, data included.

That's why the app needs Android 9 or newer (minSdk 28) from this release on. Phones with
Android 8 keep the version they have; it keeps working, it just doesn't get updates.

## Once: make the release key and the key history

You need the old debug key, `~/.android/debug.keystore` on the machine that built the releases.
Check that it is the right one:

```
keytool -list -v -keystore ~/.android/debug.keystore -storepass android | grep SHA256
```

It must print the SHA-256 above. If it doesn't, stop: without that key the rotation can't be
made, and the next release would again need an uninstall.

`apksigner` is in the Android SDK: `$ANDROID_HOME/build-tools/<version>/apksigner`.

1. **Make the release key** (asks for a password; choose a long one):

   ```
   keytool -genkeypair -keystore ~/worktime-release.jks -alias worktime \
       -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=WorkTime"
   ```

2. **Back up both keys** (`~/worktime-release.jks` with its password, and
   `~/.android/debug.keystore`) somewhere safe, e.g. a password manager and an offline copy.
   Losing the release key means no more updates without uninstalling.

3. **Write the key history** and commit it. It holds only certificates and signatures, no
   private keys:

   ```
   mkdir -p signing
   apksigner rotate --out signing/lineage.bin \
       --old-signer --ks ~/.android/debug.keystore --ks-key-alias androiddebugkey --ks-pass pass:android \
       --new-signer --ks ~/worktime-release.jks --ks-key-alias worktime
   git add signing/lineage.bin
   ```

## Every release

```
./gradlew test assembleRelease
WORKTIME_KEYSTORE=~/worktime-release.jks tools/signRelease.sh
```

This writes `WorkTime.apk` (ignored by git) for the GitHub release. The script prints the
signing certificate (the release key) and the key history (debug key, then release key).
The old debug key isn't needed for this any more.

Before publishing the first release with the new key, install it **over** the current release on
a phone and check that the data is still there.

## Good to know

- After a phone has the new release, an APK signed only with the debug key can no longer update
  it (Android refuses to go back to the old key). The plain `assembleRelease` output is for trying
  out on phones without WorkTime; anything you publish goes through `tools/signRelease.sh`.
- IzzyOnDroid and other stores check the certificate of the release key. Print it with
  `apksigner verify --print-certs WorkTime.apk`.
