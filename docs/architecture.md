# Architecture

Hindsight keeps platform-neutral logic in a Kotlin Multiplatform core and renders native UIs on each platform.

```mermaid
flowchart TB
    subgraph iOS["iOS app (SwiftUI, Swift 6)"]
        Views["NotesListView · NoteEditorView · AskView"]
        Models["@Observable screen models<br/>(mirror Kotlin StateFlows)"]
        Views --> Models
    end

    subgraph Android["Android app (Jetpack Compose)"]
        AViews["NotesScreen · NoteEditorScreen · AskScreen"]
        AViews --> Controllers
    end

    subgraph Apple["HindsightApple (Swift package)"]
        FM["FoundationModelsAnswerModel<br/>streaming + native Tool wrappers"]
        NL["NaturalLanguageEmbedder<br/>NLEmbedding sentence vectors"]
        CLI["hindsight-eval (macOS CLI)"]
    end

    subgraph Shared["Shared Kotlin core (KMP: iOS, macOS, Android, JVM)"]
        Controllers["Controllers: NotesList · Ask · NoteDraft<br/>(StateFlow screen state)"]
        Agent["AskAgent: retrieve → prompt → stream<br/>Tools: searchNotes, readNote<br/>CitationTracker"]
        Retrieval["Chunker · BM25 · cosine · RRF hybrid"]
        Notes["NoteLibrary · SqlNoteStore (SQLDelight)"]
        Ports["AnswerModel · EmbeddingProvider<br/>(interfaces)"]
        Eval["Eval suite: recall@k, MRR,<br/>citation precision/recall, grounding"]
        Controllers --> Agent --> Retrieval --> Notes
        Agent --> Ports
        Retrieval --> Ports
        Eval --> Agent
    end

    Models -- "SKIE: Flow → AsyncSequence,<br/>suspend → async" --> Controllers
    FM -. implements .-> Ports
    NL -. implements .-> Ports
    Gemini["GeminiNanoAnswerModel"] -. implements .-> Ports
    CLI --> Eval
    FM --> CLI
```

## Interop

- **Kotlin → Swift** (screen state, the answer stream): [SKIE](https://skie.touchlab.co) exports `StateFlow`s as Swift `AsyncSequence`s, `suspend` functions as `async` calls with cancellation, and sealed classes and enums as exhaustive Swift enums. The `@Observable` screen models just `for await` the shared state.
- **Swift → Kotlin** (the model and embeddings): the interfaces in `shared/src/commonMain/kotlin/dev/harkirat/hindsight/model/AnswerModel.kt` and `retrieval/EmbeddingProvider.kt` use plain callbacks and synchronous calls, which Kotlin/Native exports cleanly as Objective-C protocols. Kotlin wraps the model's callbacks in a `callbackFlow`, so cancelling the collector cancels generation.
- **Android**: Compose screens collect the same `StateFlow` controllers directly. `GeminiNanoAnswerModel` implements `AnswerModel` with ML Kit's GenAI Prompt API.
- **Tools**: tools are defined and executed in Kotlin (`agent/Tools.kt`). On Apple, each one is wrapped as a Foundation Models `Tool` with a dynamic `GenerationSchema`, so Apple's runtime drives the tool-calling loop while every lookup runs through the shared `CitationTracker`. On Android, ML Kit function calling is not used; the agent's keyword retry still runs a second search.
- **Search-before-ask**: the on-device model has a small context window (about 4K tokens), so retrieval runs first and the top 5 passages (capped at 2,400 characters) go in the prompt. If the context still overflows, the agent retries once with the top 2.

## Design trade-offs

- **KMP with native screens, not shared UI.** Retrieval, the agent loop, citation checking, and evaluation are platform-neutral and worth writing once. UI stays native where platform feel and frameworks matter.
- **The model behind an interface.** The core defines `AnswerModel` and `EmbeddingProvider`; each platform injects an implementation. That keeps the agent testable with fakes and lets the eval compare models.
- **Tools execute in Kotlin; the platform may drive the loop.** Re-implementing tool calling in Kotlin would mean prompting a small model to emit JSON. Keeping execution in Kotlin still gives exact citation tracking.
- **Retrieve first, and let the agent (not the model) search again.** A small model with a small context does better starting from evidence. The eval showed Apple's model made zero tool calls across 37 questions, so follow-up search is a deterministic agent step on abstention.
- **Brute-force vector search.** A personal corpus is thousands of chunks at most; a linear scan takes milliseconds and has no index to keep in sync.
- **Hybrid retrieval with weighted reciprocal-rank fusion.** BM25 and cosine scores aren't comparable, so ranks are fused instead of scores. Plain RRF hurt recall@1 with `NLEmbedding`, so the semantic ranker is down-weighted.
- **Two grounding checks.** The lexical check is cheap and deterministic for CI. The real-model eval adds an on-device yes/no judge for paraphrase, plus a negative control.
- **Dependencies kept small**: coroutines, SQLDelight, kotlinx-serialization and SKIE on Kotlin; no third-party Swift packages. Android adds Jetpack (Compose, Activity, Lifecycle) and ML Kit's GenAI Prompt API.

## Repository layout

```
shared/        Kotlin Multiplatform core (commonMain, appleMain, androidMain, jvmMain) + tests
apple/         Swift package: Foundation Models + NaturalLanguage adapters, eval CLI, tests
iosApp/        SwiftUI app (hand-written Xcode project, folder-synced groups), unit + UI tests
androidApp/    Jetpack Compose app, Gemini Nano adapter, unit + emulator UI tests
eval/          dataset.json and the latest reports in eval/results/
docs/          Architecture, evaluation notes, screenshots
scripts/       build-shared.sh: builds Shared.xcframework and copies it into apple/
```
