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
