# Hindsight

**Ask your notes, privately.** Write notes or journal entries, then ask questions in plain language ("What did I decide about the move?"). Hindsight searches your entries on the device, streams an answer from Apple's on-device model, and links every claim to the note it came from. Nothing leaves the device.

Built with **Kotlin Multiplatform**: the notes domain, search, agent loop, citation checking, screen state and evaluation suite are shared Kotlin; the UI is native **SwiftUI**, and Apple's **Foundation Models** and **NaturalLanguage** frameworks are plugged in behind Kotlin interfaces. An [Android app](#android) renders the same shared core in **Jetpack Compose**, with Google's **Gemini Nano** (ML Kit GenAI Prompt API) as its on-device model.

| Ask, with a cited answer | Tap a citation | Notes | Apple Intelligence off |
|---|---|---|---|
| ![Ask screen with a streamed, cited answer](docs/screenshots/ask-light.png) | ![The cited note opened from the answer, dark mode](docs/screenshots/note-dark.png) | ![Notes list](docs/screenshots/notes-light.png) | ![Search-only fallback](docs/screenshots/fallback-light.png) |

| Dark mode | |
|---|---|
| ![Ask screen, dark](docs/screenshots/ask-dark.png) | ![Notes list, dark](docs/screenshots/notes-dark.png) |

The answer screenshots show the real on-device model running in the iOS 27 simulator on an Apple-silicon Mac with Apple Intelligence on.

## What it does

- **Notes and journal entries**: create, edit, filter and delete, stored in SQLite on the device.
- **Ask**: a question runs hybrid search over your notes (keyword BM25 + on-device sentence embeddings), the top passages go to the on-device model as numbered sources, and the answer streams in with `[n]` citations. Each citation is a link to its note.
- **A second search when it can't find something**: if the model says it couldn't find the answer, the agent asks it for related keywords ("bedtime" → "sleep, screens"), searches again with them and answers once more. The model also has two tools, `searchNotes` and `readNote`, but in the eval Apple's on-device model never called them on its own, so this retry is driven by the agent, not left to the model.
- **Clear refusals**: if Apple's guardrails decline a question, Ask says so ("try rephrasing") and still lists the matching notes, after one automatic retry with a neutral "summarize" framing.
- **Checked citations**: every cited number is resolved against the passages the model was actually shown; invented numbers are dropped from the answer (and counted by the eval).
- **Honest "I don't know"**: if the notes don't contain the answer, the model is told to say so, and the UI shows that no source was cited.
- **Graceful fallback**: if Apple Intelligence is off, unsupported or still downloading, Ask explains why and shows the matching notes instead of an answer.
- **Accessibility**: Dynamic Type throughout (system text styles only), VoiceOver labels, headers and hints, combined list rows, and light/dark mode.

## Architecture

```mermaid
flowchart TB
    subgraph iOS["iOS app (SwiftUI, Swift 6)"]
        Views["NotesListView · NoteEditorView · AskView"]
        Models["@Observable screen models<br/>(mirror Kotlin StateFlows)"]
        Views --> Models
    end

    subgraph Apple["HindsightApple (Swift package)"]
        FM["FoundationModelsAnswerModel<br/>streaming + native Tool wrappers"]
        NL["NaturalLanguageEmbedder<br/>NLEmbedding sentence vectors"]
        CLI["hindsight-eval (macOS CLI)"]
    end

    subgraph Shared["Shared Kotlin core (KMP: iOS, macOS, JVM)"]
        UI["Controllers: NotesList · Ask · NoteDraft<br/>(StateFlow screen state)"]
        Agent["AskAgent: retrieve → prompt → stream<br/>Tools: searchNotes, readNote<br/>CitationTracker"]
        Retrieval["Chunker · BM25 · cosine · RRF hybrid"]
        Notes["NoteLibrary · SqlNoteStore (SQLDelight)"]
        Ports["AnswerModel · EmbeddingProvider<br/>(interfaces)"]
        Eval["Eval suite: recall@k, MRR,<br/>citation precision/recall, grounding"]
        UI --> Agent --> Retrieval --> Notes
        Agent --> Ports
        Retrieval --> Ports
        Eval --> Agent
    end

    Models -- "SKIE: Flow → AsyncSequence,<br/>suspend → async" --> UI
    FM -. implements .-> Ports
    NL -. implements .-> Ports
    CLI --> Eval
    FM --> CLI
```

### How the pieces talk

- **Kotlin → Swift** (screen state, the answer stream): [SKIE](https://skie.touchlab.co) exports `StateFlow`s as Swift `AsyncSequence`s, `suspend` functions as `async` calls with cancellation, and sealed classes and enums as exhaustive Swift enums. The `@Observable` screen models just `for await` the shared state.
- **Swift → Kotlin** (the model and embeddings): the interfaces in `shared/.../model/AnswerModel.kt` and `retrieval/EmbeddingProvider.kt` use plain callbacks and synchronous calls, which Kotlin/Native exports cleanly as Objective-C protocols. Kotlin wraps the model's callbacks in a `callbackFlow`, so cancelling the collector cancels generation.
- **Tools**: tools are defined and executed in Kotlin (`agent/Tools.kt`). The Swift side wraps each one as a Foundation Models `Tool` with a dynamic `GenerationSchema`, so Apple's runtime drives the tool-calling loop while every lookup runs through the shared `CitationTracker`.
- **Search-before-ask**: the on-device model has a small context window (about 4K tokens), so retrieval runs first and the top 5 passages (capped at 2,400 characters) go in the prompt. If the context still overflows, the agent retries once with the top 2.

### Repository layout

```
shared/        Kotlin Multiplatform core (commonMain, appleMain, androidMain, jvmMain) + tests
apple/         Swift package: Foundation Models + NaturalLanguage adapters, eval CLI, tests
iosApp/        SwiftUI app (hand-written Xcode project, folder-synced groups), unit + UI tests
androidApp/    Jetpack Compose app, Gemini Nano adapter, unit + emulator UI tests
eval/          dataset.json and the latest reports in eval/results/
scripts/       build-shared.sh: builds Shared.xcframework and copies it into apple/
```

## Privacy

- Notes, search vectors and answers stay on the device. Storage is a local SQLite file; embeddings come from `NLEmbedding`; answers come from `SystemLanguageModel`, Apple's on-device model. The app makes no network requests and has no analytics, accounts or cloud sync.
- The model sees only the passages retrieved for the current question, in a fresh session each time; nothing is kept between questions.
- Logs never include note text (only error descriptions, via `os.Logger`).

## Evaluation

The suite in `shared/.../eval/` runs a fixed dataset ([`eval/dataset.json`](eval/dataset.json): 30 fictional journal entries, 37 questions) through the same `NoteLibrary` and `AskAgent` the app uses. Questions cover direct lookups, paraphrases ("espresso recipe" vs a note about a grinder), decisions, multi-note questions, and 6 questions the notes cannot answer. Three paraphrase questions (q35–q37: the note shares no words with the question) were added later as a held-out check: they were written before any of the fixes they test were run.

**Metrics**

| Metric | Meaning |
|---|---|
| Recall@k, MRR | Retrieval: are the right notes in the top k? (note level, answerable questions) |
| Fact coverage | Does the answer contain the expected key facts? |
| Citation precision / recall | Are cited notes relevant, and are the relevant notes cited? |
| Grounded sentences (lexical) | Share of answer sentences that cite a source *and* whose content words mostly appear in that source. Deterministic, runs in CI |
| Grounded sentences (judge) | Real-model eval only: Apple's on-device model answers yes/no to "does the cited source support this sentence?" Entailment-style, so it accepts faithful paraphrases, but it isn't deterministic |
| Judge control | Each answer's first cited sentence, checked against an unrelated note. The judge should say no; a judge that says yes to everything scores 0% |
| Invalid citations | Answers citing a source number the model was never shown |
| Abstention | Says "I couldn't find that" for unanswerable questions, and not for answerable ones |

**Results** (run on 2026-12-07, dataset `journal-v2`; full per-question tables, including a fusion-weight sweep, in [`eval/results/`](eval/results))

| | CI fakes | Real on-device models |
|---|---|---|
| Embedder | hashing baseline | `NLEmbedding` sentence (512-d) |
| Answer model | extractive baseline | Apple Foundation Models (on device) |
| Recall@5 lexical / semantic / **hybrid** | 84% / 82% / **90%** | 84% / 48% / **87%** |
| Recall@1 hybrid | 65% | 68% |
| MRR hybrid | 0.78 | 0.79 |
| Fact coverage | 26% | **90%** |
| Citation precision / recall | 68% / 29% | **100% / 93%** |
| Grounded sentences (lexical) | 100% | 90% |
| Grounded sentences (judge) | n/a | 90% (0 unclear) |
| Judge control (rejects unrelated note) | n/a | **100%** (28 of 28) |
| Answers with an invalid citation | 0% | **0%** |
| Correct abstention (6 unanswerable) | 100% | **100%** |
| False abstention (answerable) | 65% | 7% (2 of 31) |
| Errors | 0 | 1 (a guardrail refusal) |
| Latency mean / p95 | ~1 ms | 2.99 s / 4.14 s (Apple M5; see below) |

What the numbers say:

- The real model answers well when retrieval finds the note: it never cited a source it wasn't shown and abstained on all 6 unanswerable questions.
- **Fusion is weighted toward BM25** (lexical 1.0, semantic 0.1). `NLEmbedding` alone is a weak retriever here (48% recall@5), and plain RRF let it push the right note out of first place: on this dataset plain RRF gets 53% recall@1 and 0.70 MRR, while the weighted fusion gets 68% and 0.79 and keeps hybrid's recall@5. In effect BM25 sets the order and embeddings add notes BM25 missed. The weight was picked on the first 34 questions, before q35–q37 existed. On the CI hashing embedder, plain RRF is slightly better (0.80 vs 0.78 MRR), which is why the sweep stays in every report.
- **Keyword retry on "couldn't find it"**: with retrieval held the same, it cut false abstentions from 13% to 7% and raised fact coverage from 83% to 88%. It answered two of the three held-out paraphrase questions ("bedtime rule" found the sleep note, "advice about my teeth" found the dentist note) without making up answers to the 6 unanswerable ones. It costs one extra model call, only when the first answer is an abstention.
- **Remaining misses**: "What's my espresso recipe?" still fails. The retry *does* surface the coffee note, but the model won't connect "18 grams in, 36 out" to espresso. "What's the plan for the holidays with my family?" fails because the suggested keywords never included "parents". "What's the hangboard routine?" is refused by Apple's guardrails even after the neutral rephrase (likely the word "hang"); the app now explains the refusal instead of showing a generic error.
- **The entailment-style judge mostly agrees with the lexical check.** It rejected all 28 mismatched sentence/note pairs, so it isn't rubber-stamping. On the committed run, it and the lexical check agreed on every sentence. On an earlier run they disagreed on exactly one: "You were advised to brush more gently using a soft brush" (33% word overlap with "brushing too hard… suggested a soft brush"). The judge accepted that faithful paraphrase, which the lexical check flags. The lexical score stays as the CI gate because it's deterministic.
- **Latency is noisy on this Mac.** Five full runs on 2026-12-07 ranged from 1.5 s to 5.0 s mean. A control run of the previous commit landed inside that range too, so the spread comes from the on-device model, not the code. Treat the table's figure as one sample.
- The CI column is a *pipeline* check, not a quality score: the extractive baseline only quotes sentences that overlap the question, so it abstains often, and it can't suggest keywords, so the retry never fires there. It keeps CI deterministic and catches regressions in retrieval, prompting and citation handling.

### What runs where

| Check | CI (GitHub Actions) | Needs a Mac with Apple Intelligence |
|---|---|---|
| Kotlin unit tests (JVM) | ✅ | |
| Eval with fakes (`runEval`) | ✅ | |
| Swift package tests (adapters, Kotlin↔Swift bridge) | ✅ | |
| iOS unit + UI tests (baseline model, in-memory store) | ✅ | |
| Eval with the real on-device model (`hindsight-eval --model apple`) | ❌ | ✅ (Apple silicon, macOS 26+, Apple Intelligence on) |
| Running the app with real answers in the simulator | ❌ | ✅ |
| Android: APK build + unit tests | ✅ | |
| Android: Compose UI tests (emulator, extractive model) | ❌ (local) | |
| Android: real answers from Gemini Nano | ❌ | needs a supported Android phone instead |

CI virtual machines don't have Apple Intelligence, so real-model numbers come from running the CLI locally and committing the report.

## Design trade-offs

- **KMP with native screens, not shared UI.** The interesting logic (retrieval, the agent loop, citation checking, evaluation) is platform-neutral and worth writing and testing once. The UI is where platform feel matters, and where Apple's frameworks (Foundation Models, `@Observable`, accessibility) are Swift-first, so screens stay native.
- **The model behind an interface.** Foundation Models is Swift-only, so the core defines `AnswerModel` and `EmbeddingProvider` and the platform injects implementations. That also makes the agent testable with scripted fakes and lets the eval compare models.
- **Tools execute in Kotlin, but the platform drives the loop.** Apple's runtime already runs tool calling well; re-implementing it in Kotlin would mean prompting a 3B model to emit JSON. Keeping execution in Kotlin still gives exact citation tracking.
- **Retrieve first, and let the agent (not the model) search again.** A small model with a small context does better starting from evidence than deciding when to search. The eval showed it doesn't decide to search at all: zero tool calls across 37 questions. So the follow-up search is a deterministic agent step: on an abstention, the agent asks the model for keywords and searches with them.
- **Brute-force vector search.** A personal corpus is thousands of chunks at most; a linear scan takes milliseconds and has no index to keep in sync.
- **Hybrid retrieval with weighted reciprocal-rank fusion.** BM25 and cosine scores aren't comparable, so ranks are fused instead of scores. Plain RRF hurt recall@1 with `NLEmbedding`, so the semantic ranker is down-weighted. One weight is tuned on a small dataset, and the sweep in every report keeps that choice easy to re-check.
- **Two grounding checks.** The lexical check is cheap and deterministic, so it runs in CI, but it can mark a faithful paraphrase as unsupported. The real-model eval adds an on-device yes/no judge, which handles paraphrase, plus a negative control so a judge that always says yes would show up. It's left out of CI because the model isn't deterministic and CI machines don't have it.
- **Dependencies kept small**: coroutines, SQLDelight, kotlinx-serialization and SKIE on the Kotlin side; no third-party Swift packages. Android adds only Jetpack (Compose, Activity, Lifecycle) and ML Kit's GenAI Prompt API.

## Running it

**Requirements**: Xcode 27 with the iOS 27 simulator runtime, JDK 21, an Apple-silicon Mac. For real answers, macOS 26+ with Apple Intelligence turned on (the simulator uses the Mac's model).

```bash
scripts/build-shared.sh
```

```bash
open iosApp/Hindsight.xcodeproj
```

Run the **Hindsight** scheme on an iOS 27 simulator. On first launch, tap **Add Sample Notes** and try the suggested questions.

Launch arguments for testing: `-ui-testing` (in-memory store, sample notes, deterministic baseline model), `-model-unavailable` (shows the fallback), `-empty` (no sample notes).

## Tests and evals

```bash
./gradlew :shared:jvmTest
```

```bash
./gradlew :shared:runEval
```

```bash
cd apple && swift test
```

```bash
cd iosApp && xcodebuild test -project Hindsight.xcodeproj -scheme Hindsight -destination 'platform=iOS Simulator,name=iPhone 18 Pro,OS=27.0'
```

Real on-device evaluation (Apple silicon Mac with Apple Intelligence on):

```bash
cd apple && swift run -c release hindsight-eval --embedder nl --model apple --out ../eval/results/macos-apple-on-device.md
```

`hindsight-eval` also accepts `--embedder hashing` and `--model extractive|none` to mix real and fake components.

## TestFlight builds

The project is set up for App Store Connect:
- a privacy manifest (`iosApp/Hindsight/PrivacyInfo.xcprivacy`): no tracking, no collected data, and the one required-reason API the binary links (file metadata, for the SQLite store);
- the export-compliance flag (no non-exempt encryption);
- an opaque 1024-px icon.

Signing and upload need your Apple Developer account:

1. In App Store Connect, create the app with bundle ID `dev.harkirat.Hindsight`, or change `PRODUCT_BUNDLE_IDENTIFIER` to one you own.
2. Archive and export a signed `.ipa`. The build number defaults to a UTC timestamp.

   ```bash
   DEVELOPMENT_TEAM=<your team ID> scripts/archive-testflight.sh
   ```

3. Upload `build/testflight/export/Hindsight.ipa` with Xcode's Organizer or the Transporter app, then add testers in TestFlight.

`UNSIGNED=1 scripts/archive-testflight.sh` checks that a Release archive builds without any account.

## Android

`androidApp/` is a Jetpack Compose app on the same shared core: the Notes, editor and Ask screens render the shared `NotesListController`, `NoteDraft` and `AskController` state, and storage is the same SQLDelight schema through the Android driver (`shared/src/androidMain`).

- **Model**: `GeminiNanoAnswerModel` implements the shared `AnswerModel` with ML Kit's GenAI Prompt API (Gemini Nano through Android's AICore). It streams answers, checks status at startup, downloads the model when it is downloadable, and maps ML Kit error codes onto the shared error kinds (an oversized request becomes `CONTEXT_WINDOW_EXCEEDED`, so the agent's retry with fewer sources works the same as on iOS).
- **Fallback**: on phones without Gemini Nano (and on the emulator), Ask explains why and shows matching notes, like the iOS search-only mode.
- **Embeddings**: the shared `HashingEmbedder`. Android has no built-in sentence embedder like `NLEmbedding`, and retrieval leans on BM25 anyway (semantic weight 0.1).
- **No model tool calls**: ML Kit's function calling is experimental and limited to Gemini Nano 4, so tools aren't passed. The agent's own keyword retry still runs a second search.
- **Not yet measured**: Gemini Nano needs a supported phone (for example Pixel 9 or later) and doesn't run on the emulator, so the adapter is covered by unit tests of its mappings, not by a real-model eval. Running the eval against Gemini Nano is the next step.

**Requirements**: JDK 21 and the Android SDK (Gradle downloads the compile SDK it needs). Point Gradle at the SDK with `sdk.dir=…` in `local.properties` or `ANDROID_HOME`.

```bash
./gradlew :androidApp:installDebug
```

```bash
./gradlew :androidApp:testDebugUnitTest
```

Compose UI tests (in-memory store, extractive model; needs a running emulator or device):

```bash
./gradlew :androidApp:connectedDebugAndroidTest
```

## License

MIT
