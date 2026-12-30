# Development

## Requirements

- **iOS / Apple eval:** Xcode 27, iOS 27 simulator, JDK 21, Apple-silicon Mac. Real on-device answers need macOS 26+ with Apple Intelligence on.
- **Android:** JDK 21 and the Android SDK (`sdk.dir` in `local.properties` or `ANDROID_HOME`).

## iOS

```bash
scripts/build-shared.sh
open iosApp/Hindsight.xcodeproj
```

Run the **Hindsight** scheme. On first launch, tap **Add Sample Notes**.

Launch arguments:

- `-ui-testing` — in-memory store, sample notes, extractive baseline model
- `-model-unavailable` — search-only fallback
- `-empty` — no sample notes

## Android

```bash
./gradlew :androidApp:installDebug
```

Deterministic UI / screenshots (in-memory store, extractive model, sample notes):

```bash
adb shell am start -n dev.harkirat.hindsight/.android.MainActivity \
  --ez ui-testing true --ez model-unavailable true
```

Pass `--ez empty true` to skip seeding notes.

## Tests

```bash
./gradlew :shared:jvmTest
./gradlew :shared:runEval
./gradlew :androidApp:testDebugUnitTest
cd apple && swift test
```

```bash
cd iosApp && xcodebuild test -project Hindsight.xcodeproj -scheme Hindsight \
  -destination 'platform=iOS Simulator,name=iPhone 18 Pro,OS=27.0'
```

```bash
./gradlew :androidApp:connectedDebugAndroidTest
```

### Before every push

`.githooks/pre-push` runs the tests CI runs and blocks the push if any fail. Turn it on once per clone (Mac only):

```bash
git config core.hooksPath .githooks
```

It needs a clean working tree and does not rerun files that already passed. Skip it once with `git push --no-verify`. The emulator tests above are not included.

Real Apple on-device eval:

```bash
cd apple && swift run -c release hindsight-eval --embedder nl --model apple \
  --out ../eval/results/macos-apple-on-device.md
```

`hindsight-eval` also accepts `--embedder hashing` and `--model extractive|none`.

## TestFlight

Privacy manifest, export-compliance flag, and a 1024-px icon are in place.

```bash
DEVELOPMENT_TEAM=<your team ID> scripts/archive-testflight.sh
```

Bundle ID defaults to `dev.harkirat.Hindsight`. `UNSIGNED=1 scripts/archive-testflight.sh` checks a Release archive without an account.

## Store release

Store builds use the same commands as the tests above. Credentials are never committed: keystores (`*.jks`, `*.keystore`) are gitignored, and the signing values come from the environment.

### Android (Google Play)

Create the upload keystore once, outside the repo:

```bash
keytool -genkeypair -v -keystore ~/keys/hindsight-upload.jks -keyalg RSA -keysize 2048 \
  -validity 10000 -alias hindsight-upload
```

Then build the bundle. Every Play upload needs a higher `versionCode`:

```bash
export HINDSIGHT_UPLOAD_STORE_FILE=~/keys/hindsight-upload.jks
export HINDSIGHT_UPLOAD_STORE_PASSWORD=<store password>
export HINDSIGHT_UPLOAD_KEY_ALIAS=hindsight-upload
export HINDSIGHT_UPLOAD_KEY_PASSWORD=<key password>
./gradlew :androidApp:bundleRelease -Phindsight.versionCode=<n>
```

The signed bundle is `androidApp/build/outputs/bundle/release/androidApp-release.aab`. Without the `HINDSIGHT_UPLOAD_*` variables the release bundle builds unsigned, so check that it is signed before uploading.

Release builds are shrunk, optimized and obfuscated by R8. The bundle carries the mapping file, so Play Console deobfuscates crash reports by itself. To read a stack trace locally, use `androidApp/build/outputs/mapping/release/mapping.txt` from the same build.

R8 can remove code that is only reached by reflection. That does not fail the build, only the running app, and CI does not run the release build. So before uploading, and always after updating ML Kit or the Android Gradle plugin, run it on a device or emulator (uninstall any Play or debug copy first; the `HINDSIGHT_UPLOAD_*` variables must be set):

```bash
./gradlew :androidApp:installRelease
```

#### Upload from GitHub

The **Upload to Google Play testing** workflow builds, signs and uploads the bundle. Start it from the Actions tab on `main` with a new version code, and choose who gets it:

- `internal`: your internal testers, usually within minutes. Start here.
- `closed`: the testers invited to the `Closed test` track, not the default `Alpha` one. If you rename the track in Play Console, update `TRACKS` in `scripts/upload-play.py`. Google may review it first.
- `open`: anyone who joins the test on Google Play (`beta`). Google may review it first.

Release notes are optional. The form on GitHub takes a single line, so use the terminal for more:

```bash
gh workflow run play-testing.yml --ref main -f version_code=<n> -f testing=internal -f release_notes="• First change
• Second change"
```

Set up closed or open testing in Play Console (testers, countries) before choosing it here. A version code can be uploaded only once, so to move a tested build to a wider group or to production, promote it in Play Console instead of running this again. The workflow never touches production.

Set it up once:

1. In a [Google Cloud](https://console.cloud.google.com/) project, enable the **Google Play Android Developer API**. Create a service account with no project roles, then create a JSON key for it.
2. In Play Console, open **Users and permissions** and invite the service account's email. Give it access to Hindsight only, with permission to release to testing tracks and not to production.
3. In the GitHub repository, open **Settings > Environments** and create `google-play`. Under **Deployment branches and tags**, allow only `main`.
4. Add these secrets to that environment:

| Secret | Value |
|---|---|
| `HINDSIGHT_UPLOAD_KEYSTORE_BASE64` | The keystore file as text: `base64 < ~/keys/hindsight-upload.jks` |
| `HINDSIGHT_UPLOAD_STORE_PASSWORD` | Keystore password |
| `HINDSIGHT_UPLOAD_KEY_ALIAS` | `hindsight-upload` |
| `HINDSIGHT_UPLOAD_KEY_PASSWORD` | Key password |
| `PLAY_SERVICE_ACCOUNT_JSON` | The whole JSON key file |

Delete the downloaded JSON key once it is saved, and keep your own backup of the keystore: GitHub never shows a secret again.

### iOS (App Store Connect)

Each TestFlight upload needs a new build number. Pass it as the optional argument:

```bash
UNSIGNED=1 scripts/archive-testflight.sh          # check the Release archive builds; no signing
DEVELOPMENT_TEAM=<team ID> scripts/archive-testflight.sh <build-number>
```

Upload `build/testflight/export/Hindsight.ipa` with Xcode Organizer or Transporter. The team ID is kept out of `ExportOptions.plist`.
