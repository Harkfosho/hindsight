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

### iOS (App Store Connect)

Each TestFlight upload needs a new build number. Pass it as the optional argument:

```bash
UNSIGNED=1 scripts/archive-testflight.sh          # check the Release archive builds; no signing
DEVELOPMENT_TEAM=<team ID> scripts/archive-testflight.sh <build-number>
```

Upload `build/testflight/export/Hindsight.ipa` with Xcode Organizer or Transporter. The team ID is kept out of `ExportOptions.plist`.
