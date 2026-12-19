# Signing WorkTime releases

Android only installs an update over an existing app if both are signed with the **same key**.
If the key is lost, nobody can publish updates that install over the old app any more, and
users have to uninstall it, which deletes their recorded times. So the release key is the one
file of this project that must never get lost.

Up to 3.0.2 the APKs were signed with the build machine's debug key (`~/.android/debug.keystore`).
That key changes whenever the machine is set up again. From 3.2.0 on, releases use a dedicated
release key, kept outside git and backed up.

## 1. Create the release key (once)

```sh
keytool -genkeypair -v \
  -keystore ~/keys/worktime-release.jks -alias worktime \
  -keyalg RSA -keysize 4096 -validity 36500 \
  -dname "CN=Kevin Rempel, O=WorkTime"
```

Use a long password. A PKCS12 keystore (the default) has a single password, so use it for both
`storePassword` and `keyPassword`.

## 2. Back it up (before the first release)

Keep at least two copies of `worktime-release.jks` **and** its password, in different places.
For example:

- in your password manager (as an attachment, together with the password)
- on an offline USB stick or an encrypted backup disk

Never commit it. `.gitignore` already excludes `*.jks`, `*.keystore` and `keystore.properties`.

Note the certificate fingerprint; IzzyOnDroid and F-Droid use it to check every update:

```sh
keytool -list -v -keystore ~/keys/worktime-release.jks -alias worktime | grep SHA256
```

## 3. Build a signed release

```sh
cp keystore.properties.example keystore.properties   # then fill in path and passwords
./gradlew clean test assembleRelease
cp app/build/outputs/apk/release/app-release.apk WorkTime.apk
apksigner verify --print-certs WorkTime.apk           # must show the release key's SHA-256
```

`apksigner` is in the Android SDK under `build-tools/<version>/`.

Without `keystore.properties` (and without the `WORKTIME_*` environment variables) the build
produces an **unsigned** `app-release-unsigned.apk`. That is on purpose: reproducible-build checks
(IzzyOnDroid, F-Droid) build the app themselves without your key and compare their unsigned
result with your signed APK.

## 4. Moving existing installs from the debug key (once)

Phones that have 3.0.2 or older can't update to an APK signed with the new key. They need one
reinstall. The new backup feature makes that safe:

1. **3.1.0, "bridge" release, signed one last time with the old debug key.** Build it on the
   machine that built the earlier releases, with a `keystore.properties` that points to the old
   key:

   ```
   storeFile=/home/you/.android/debug.keystore
   storePassword=android
   keyAlias=androiddebugkey
   keyPassword=android
   ```

   Build it from the 3.1.0 commit (versionCode 15), not from a later one. Publish it as a normal
   GitHub release. It installs over 3.0.2 and adds Settings → Backup.
   (If the old debug key is gone, skip this step: users of 3.0.2 can only keep their data as CSV.)

2. **Users of 3.1.0 save a backup:** Settings → Backup → *Save a backup file*, or set up the
   automatic backup.

3. **The first release after 3.1.0 (3.2.0 or later), signed with the new key.** Point `keystore.properties` to the new key, build, publish. This is the version to
   submit to IzzyOnDroid.

4. **Users switch once:** uninstall 3.1.0, install 3.2.0 (from GitHub or IzzyOnDroid), then
   Settings → Backup → *Restore from a backup*. Afterwards they get every update in place.

## 5. Optional: let GitHub build and sign releases

`.github/workflows/release.yml` builds, tests, signs and publishes a release when you push a tag
such as `v3.2.0`. It needs four repository secrets (Settings → Secrets and variables → Actions):

| Secret | Value |
|---|---|
| `WORKTIME_KEYSTORE_BASE64` | `base64 -w0 ~/keys/worktime-release.jks` |
| `WORKTIME_KEYSTORE_PASSWORD` | the keystore password |
| `WORKTIME_KEY_ALIAS` | `worktime` |
| `WORKTIME_KEY_PASSWORD` | the key password |

This makes GitHub a third copy of the key, but also means anyone who gets push access to the
repository can publish a signed release. If you prefer to sign only on your own machine, delete
the workflow and keep using step 3.

## If the key is ever lost

Make a new key, publish with it, and tell users to back up, reinstall and restore (as in step 4).
Ask IzzyOnDroid to accept the new certificate in their issue tracker, and explain what happened.
