# Hindsight

**Ask your notes, privately.** Write notes or journal entries, then ask questions in plain language ("What did I decide about the move?"). Hindsight searches on device, streams an answer from the on-device model, and links every claim to the note it came from. Nothing leaves the device.

**Kotlin Multiplatform** core (notes, hybrid search, agent loop, citations, eval). Native UIs: **SwiftUI** + Apple Foundation Models on iOS; **Jetpack Compose** + Gemini Nano on Android.

| iOS Ask | Android Ask | iOS Notes | Android Notes |
|---|---|---|---|
| ![iOS Ask with a cited answer](docs/screenshots/ask-light.png) | ![Android Ask with a cited answer](docs/screenshots/android-ask-answer.png) | ![iOS notes list](docs/screenshots/notes-light.png) | ![Android notes list](docs/screenshots/android-notes.png) |

| iOS fallback | Android fallback |
|---|---|
| ![iOS search-only fallback](docs/screenshots/fallback-light.png) | ![Android Ask when Gemini Nano is unavailable](docs/screenshots/android-ask-fallback.png) |

iOS answer screenshots use Apple’s on-device model in the iOS 27 simulator. Android answer screenshots use the deterministic extractive baseline in UI tests (Gemini Nano needs a supported phone).

## Features

- **Notes** in on-device SQLite — create, edit, filter, delete
- **Ask** with hybrid search (BM25 + embeddings) and streaming `[n]` citation links
- **Retry on abstention** — keyword rewrite, second search, one more answer
- **Citation checks** — invented sources dropped; clear refusals and “I don’t know”
- **Fallback** when the on-device model is off or unavailable — matching notes still shown

## Architecture

Shared Kotlin core, native UIs, platform models behind interfaces. Details: [`docs/architecture.md`](docs/architecture.md).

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
shared/     KMP core + tests
apple/      Foundation Models + NL adapters, eval CLI
iosApp/     SwiftUI
androidApp/ Compose + Gemini Nano
eval/       dataset + reports
docs/       architecture, evaluation, screenshots
```

## Privacy

Notes, embeddings, and answers stay on device — no accounts, analytics, or cloud sync. Android declares no `INTERNET` permission.

- **iOS:** `NLEmbedding` + `SystemLanguageModel`
- **Android:** hashing embedder + Gemini Nano via AICore when supported

## Evaluation

Same `NoteLibrary` / `AskAgent` as the apps, on [`eval/dataset.json`](eval/dataset.json) (30 notes, 37 questions). Full write-up: [`docs/evaluation.md`](docs/evaluation.md). Tables: [`eval/results/`](eval/results/).

| | CI fakes | Apple on-device |
|---|---|---|
| Recall@5 hybrid | **90%** | **87%** |
| Fact coverage | 26% | **90%** |
| Citation precision / recall | 68% / 29% | **100% / 93%** |
| Invalid citations | 0% | **0%** |
| Correct abstention (6) | 100% | **100%** |
| False abstention | 65% | 7% |

Apple column: Foundation Models, 2026-12-07. Gemini Nano is covered by mapping unit tests, not this table.

## Develop

**iOS** (Xcode 27, JDK 21, Apple silicon; real answers need Apple Intelligence):

```bash
scripts/build-shared.sh && open iosApp/Hindsight.xcodeproj
```

**Android** (JDK 21, Android SDK):

```bash
./gradlew :androidApp:installDebug
```

**Tests:** `./gradlew :shared:jvmTest :shared:runEval :androidApp:testDebugUnitTest` · `cd apple && swift test` · iOS / Compose UI tests as in CI. Real Apple eval: `cd apple && swift run -c release hindsight-eval --embedder nl --model apple --out ../eval/results/macos-apple-on-device.md`.

**TestFlight:** `DEVELOPMENT_TEAM=<id> scripts/archive-testflight.sh` (bundle ID `dev.harkirat.Hindsight`). `UNSIGNED=1` checks a Release archive without an account.

## License

MIT
