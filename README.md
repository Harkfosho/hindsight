# Hindsight

**Ask your notes, privately.** Write notes or journal entries, then ask questions in plain language ("What did I decide about the move?"). Hindsight searches your entries on the device, streams an answer from the on-device model, and links every claim to the note it came from. Nothing leaves the device.

Built with **Kotlin Multiplatform**: notes, search, the agent loop, citation checking, screen state and the evaluation suite are shared Kotlin. **iOS** uses native **SwiftUI** with Apple's **Foundation Models** and **NaturalLanguage**. **Android** uses **Jetpack Compose** with Google's **Gemini Nano** (ML Kit GenAI Prompt API).

| iOS Ask | iOS citation | iOS Notes | iOS fallback |
|---|---|---|---|
| ![Ask screen with a streamed, cited answer](docs/screenshots/ask-light.png) | ![The cited note opened from the answer, dark mode](docs/screenshots/note-dark.png) | ![Notes list](docs/screenshots/notes-light.png) | ![Search-only fallback](docs/screenshots/fallback-light.png) |

| Android Notes | Android Ask |
|---|---|
| ![Android notes list](docs/screenshots/android-notes.png) | ![Android Ask when Gemini Nano is unavailable](docs/screenshots/android-ask.png) |

iOS answer screenshots use the real on-device model in the iOS 27 simulator (Apple-silicon Mac, Apple Intelligence on). Android screenshots are from the emulator; Gemini Nano is unavailable there, so Ask shows the on-device fallback message.

## Features

- **Notes**: create, edit, filter and delete; stored in SQLite on the device.
- **Ask**: hybrid search (BM25 + embeddings) feeds numbered passages to the on-device model; answers stream with `[n]` citation links.
- **Retry on abstention**: if the model can't find an answer, the agent asks for related keywords, searches again, and answers once more.
- **Citation checks**: invented source numbers are dropped; refusals and "I don't know" are shown clearly, with matching notes still listed.
- **Fallback**: if the on-device model is off, unsupported or still downloading, Ask explains why and shows matching notes instead.

## Architecture

Shared Kotlin core, native UIs, platform models behind interfaces. Details and trade-offs: [`docs/architecture.md`](docs/architecture.md).

```mermaid
flowchart TB
    subgraph Clients["Native clients"]
        iOS["iOS SwiftUI"]
        Android["Android Compose"]
    end
    subgraph Shared["Shared Kotlin core"]
        UI["Controllers / StateFlow"]
        Agent["AskAgent + citations"]
        Retrieval["BM25 + embeddings"]
        Notes["SQLDelight notes"]
        Ports["AnswerModel · EmbeddingProvider"]
        UI --> Agent --> Retrieval --> Notes
        Agent --> Ports
        Retrieval --> Ports
    end
    iOS --> UI
    Android --> UI
    AppleFM["Foundation Models"] -. implements .-> Ports
    Nano["Gemini Nano"] -. implements .-> Ports
```

```
shared/        Kotlin Multiplatform core + tests
apple/         Foundation Models + NaturalLanguage adapters, eval CLI
iosApp/        SwiftUI app
androidApp/    Jetpack Compose app + Gemini Nano adapter
eval/          dataset and committed reports
docs/          architecture, evaluation, screenshots
```

## Privacy

- Notes, embeddings and answers stay on the device. No accounts, analytics or cloud sync. The Android app declares no `INTERNET` permission.
- **iOS**: embeddings from `NLEmbedding`; answers from `SystemLanguageModel` (Apple Foundation Models).
- **Android**: embeddings from the shared hashing embedder; answers from Gemini Nano via AICore when the device supports it.
- The model sees only passages retrieved for the current question, in a fresh session each time.

## Evaluation

Fixed dataset ([`eval/dataset.json`](eval/dataset.json): 30 notes, 37 questions) through the same `NoteLibrary` and `AskAgent` the apps use. Full metrics, fusion notes and judge analysis: [`docs/evaluation.md`](docs/evaluation.md). Per-question tables: [`eval/results/`](eval/results/).

| | CI fakes | Real on-device (Apple) |
|---|---|---|
| Embedder | hashing baseline | `NLEmbedding` sentence (512-d) |
| Answer model | extractive baseline | Apple Foundation Models |
| Recall@5 lexical / semantic / **hybrid** | 84% / 82% / **90%** | 84% / 48% / **87%** |
| Recall@1 hybrid | 65% | 68% |
| MRR hybrid | 0.78 | 0.79 |
| Fact coverage | 26% | **90%** |
| Citation precision / recall | 68% / 29% | **100% / 93%** |
| Grounded sentences (lexical) | 100% | 90% |
| Grounded sentences (judge) | n/a | 90% |
| Answers with an invalid citation | 0% | **0%** |
| Correct abstention (6 unanswerable) | 100% | **100%** |
| False abstention (answerable) | 65% | 7% |

The real-model column is Apple Foundation Models (run 2026-12-07). Gemini Nano is covered by mapping unit tests; a full Nano eval needs a supported phone and is not in these reports.

## Running

**iOS** — Xcode 27, iOS 27 simulator, JDK 21, Apple-silicon Mac. Real answers need macOS 26+ with Apple Intelligence on.

```bash
scripts/build-shared.sh
open iosApp/Hindsight.xcodeproj
```

Run the **Hindsight** scheme. On first launch, tap **Add Sample Notes**. Launch args: `-ui-testing`, `-model-unavailable`, `-empty`.

**Android** — JDK 21 and the Android SDK (`sdk.dir` in `local.properties` or `ANDROID_HOME`).

```bash
./gradlew :androidApp:installDebug
```

For deterministic UI tests / screenshots (in-memory store, extractive model, sample notes), start with extras:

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
cd iosApp && xcodebuild test -project Hindsight.xcodeproj -scheme Hindsight -destination 'platform=iOS Simulator,name=iPhone 18 Pro,OS=27.0'
```

```bash
./gradlew :androidApp:connectedDebugAndroidTest
```

Real Apple on-device eval:

```bash
cd apple && swift run -c release hindsight-eval --embedder nl --model apple --out ../eval/results/macos-apple-on-device.md
```

## TestFlight

Privacy manifest, export-compliance flag and a 1024-px icon are in place. To archive:

```bash
DEVELOPMENT_TEAM=<your team ID> scripts/archive-testflight.sh
```

Bundle ID defaults to `dev.harkirat.Hindsight`. `UNSIGNED=1 scripts/archive-testflight.sh` checks a Release archive without an account.

## License

MIT
