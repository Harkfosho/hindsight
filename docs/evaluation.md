# Evaluation

The suite in `shared/src/commonMain/kotlin/dev/harkirat/hindsight/eval/` runs a fixed dataset ([`eval/dataset.json`](../eval/dataset.json): 30 fictional journal entries, 37 questions) through the same `NoteLibrary` and `AskAgent` the apps use. Questions cover direct lookups, paraphrases ("espresso recipe" vs a note about a grinder), decisions, multi-note questions, and 6 questions the notes cannot answer. Three paraphrase questions (q35–q37: the note shares no words with the question) were added later as a held-out check: they were written before any of the fixes they test were run.

Committed reports live in [`eval/results/`](../eval/results/). The headline numbers are summarized in the [README](../README.md#evaluation).

## Metrics

| Metric | Meaning |
|---|---|
| Recall@k, MRR | Retrieval: are the right notes in the top k? (note level, answerable questions) |
| Fact coverage | Does the answer contain the expected key facts? |
| Citation precision / recall | Are cited notes relevant, and are the relevant notes cited? |
| Grounded sentences (lexical) | Share of answer sentences that cite a source *and* whose content words mostly appear in that source. Deterministic, runs in CI |
| Grounded sentences (judge) | Real-model eval only: the on-device model answers yes/no to "does the cited source support this sentence?" Entailment-style, so it accepts faithful paraphrases, but it isn't deterministic |
| Judge control | Each answer's first cited sentence, checked against an unrelated note. The judge should say no; a judge that says yes to everything scores 0% |
| Invalid citations | Answers citing a source number the model was never shown |
| Abstention | Says "I couldn't find that" for unanswerable questions, and not for answerable ones |

## Reading the numbers

Results below refer to the committed Apple on-device run (2026-12-07, dataset `journal-v2`).

- The real model answers well when retrieval finds the note: it never cited a source it wasn't shown and abstained on all 6 unanswerable questions.
- **Fusion is weighted toward BM25** (lexical 1.0, semantic 0.1). `NLEmbedding` alone is a weak retriever here (48% recall@5), and plain RRF let it push the right note out of first place: on this dataset plain RRF gets 53% recall@1 and 0.70 MRR, while the weighted fusion gets 68% and 0.79 and keeps hybrid's recall@5. In effect BM25 sets the order and embeddings add notes BM25 missed. The weight was picked on the first 34 questions, before q35–q37 existed. On the CI hashing embedder, plain RRF is slightly better (0.80 vs 0.78 MRR), which is why the sweep stays in every report.
- **Keyword retry on "couldn't find it"**: with retrieval held the same, it cut false abstentions from 13% to 7% and raised fact coverage from 83% to 88%. It answered two of the three held-out paraphrase questions ("bedtime rule" found the sleep note, "advice about my teeth" found the dentist note) without making up answers to the 6 unanswerable ones. It costs one extra model call, only when the first answer is an abstention.
- **Remaining misses**: "What's my espresso recipe?" still fails. The retry *does* surface the coffee note, but the model won't connect "18 grams in, 36 out" to espresso. "What's the plan for the holidays with my family?" fails because the suggested keywords never included "parents". "What's the hangboard routine?" is refused by on-device guardrails even after the neutral rephrase (likely the word "hang"); the app explains the refusal instead of showing a generic error.
- **The entailment-style judge mostly agrees with the lexical check.** It rejected all 28 mismatched sentence/note pairs, so it isn't rubber-stamping. On the committed run, it and the lexical check agreed on every sentence. On an earlier run they disagreed on exactly one: "You were advised to brush more gently using a soft brush" (33% word overlap with "brushing too hard… suggested a soft brush"). The judge accepted that faithful paraphrase, which the lexical check flags. The lexical score stays as the CI gate because it's deterministic.
- **Latency is noisy.** Five full runs on 2026-12-07 ranged from 1.5 s to 5.0 s mean. A control run of the previous commit landed inside that range too, so the spread comes from the on-device model, not the code. Treat the table's figure as one sample.
- The CI column is a *pipeline* check, not a quality score: the extractive baseline only quotes sentences that overlap the question, so it abstains often, and it can't suggest keywords, so the retry never fires there. It keeps CI deterministic and catches regressions in retrieval, prompting and citation handling.

## What runs where

| Check | CI (GitHub Actions) | Local requirements |
|---|---|---|
| Kotlin unit tests (JVM) | yes | JDK 21 |
| Eval with fakes (`runEval`) | yes | JDK 21 |
| Swift package tests (adapters, Kotlin↔Swift bridge) | yes | Xcode |
| iOS unit + UI tests (baseline model, in-memory store) | yes | Xcode / iOS simulator |
| Eval with the real on-device model (`hindsight-eval --model apple`) | no | Apple silicon, macOS 26+, Apple Intelligence on |
| Running the iOS app with real answers in the simulator | no | same as above |
| Android: APK build + unit tests | yes | JDK 21, Android SDK |
| Android: Compose UI tests (emulator, extractive model) | no (local) | emulator or device |
| Android: real answers from Gemini Nano | no | supported phone (for example Pixel 9+); covered in-repo by mapping unit tests |

CI virtual machines don't have Apple Intelligence or Gemini Nano, so real-model Apple numbers come from running the CLI locally and committing the report.

## Commands

```bash
./gradlew :shared:runEval
```

This fails when a score is worse than the baseline in `EvalBaseline.kt` (latency is not compared). When a change moves a score on purpose, update the baseline and `eval/results/ci-fakes.md` together.

```bash
cd apple && swift run -c release hindsight-eval --embedder nl --model apple --out ../eval/results/macos-apple-on-device.md
```

`hindsight-eval` also accepts `--embedder hashing` and `--model extractive|none` to mix real and fake components.
