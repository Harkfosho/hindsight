# Hindsight eval: CI fakes (hashing embedder + extractive baseline)

- Dataset: `journal-v2` (30 notes, 37 questions)
- Embedder: `hashing-v1-256`
- Answer model: `extractive-baseline`

## Retrieval (answerable questions, note level)

| Mode | Recall@1 | Recall@3 | Recall@5 | MRR |
|---|---|---|---|---|
| lexical | 68% | 84% | 84% | 0.77 |
| semantic | 60% | 82% | 82% | 0.71 |
| **hybrid** (lexical 1.00, semantic 0.10, shipped) | 65% | 90% | 90% | 0.78 |
| hybrid sweep (lexical 1.00, semantic 1.00) | 68% | 89% | 90% | 0.80 |
| hybrid sweep (lexical 1.00, semantic 0.75) | 65% | 89% | 90% | 0.78 |
| hybrid sweep (lexical 1.00, semantic 0.50) | 65% | 90% | 90% | 0.78 |
| hybrid sweep (lexical 1.00, semantic 0.25) | 65% | 90% | 90% | 0.78 |

## Answers (hybrid retrieval)

| Metric | Value |
|---|---|
| Fact coverage (answerable) | 26% |
| Citation precision | 68% |
| Citation recall | 29% |
| Grounded sentences (lexical) | 100% |
| Answers with an invalid citation | 0% |
| Correct abstention (unanswerable) | 100% |
| False abstention (answerable) | 65% |
| Errors | 0 |
| Latency mean / p95 | 1 ms / 1 ms |
| Time to first token (mean) | 2 ms |

## Per question

| Id | Category | Facts | Cited | Tool calls | Abstained | Answer |
|---|---|---|---|---|---|---|
| q01 | decision | 100% | n01 | 0 | no | Decided: we're taking the smaller place in Normal Heights [2]. |
| q02 | lookup | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q03 | lookup | 100% | n04, n02 | 0 | no | Follow up in four weeks if the pain comes back [1]. Booked Coastline Movers for October 31 with an 8am arrival window [2]. |
| q04 | lookup | 50% | n04 | 0 | no | The physio said the knee pain is IT band tightness, not a joint problem [1]. |
| q05 | lookup | 100% | n03, n05 | 0 | no | The race is the Bay Trail Half on December 13 [1]. Everyone liked the first half more than the ending, and Priya thought the sister's letters were the best par… |
| q06 | lookup | 100% | n23 | 0 | no | I'm turning it down: the offline sync project is the growth I want, and Dana's support matters more right now [2]. |
| q07 | paraphrase | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q08 | paraphrase | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q09 | decision | 100% | n23 | 0 | no | I'm turning it down: the offline sync project is the growth I want, and Dana's support matters more right now [1]. |
| q10 | decision | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q11 | lookup | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q12 | lookup | 100% | n14 | 0 | no | Planted tomatoes (two Sungold, one Cherokee Purple), basil and a row of bush beans in the raised bed [1]. |
| q13 | paraphrase | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q14 | paraphrase | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q15 | paraphrase | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q16 | lookup | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q17 | lookup | 50% | n21 | 0 | no | She's lost half a pound, which the vet says is good [1]. |
| q18 | paraphrase | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q19 | paraphrase | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q20 | lookup | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q21 | lookup | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q22 | lookup | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q23 | paraphrase | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q24 | lookup | 0% | n18 | 0 | no | Idea for a podcast: short interviews with people who changed careers after 35 [1]. |
| q25 | multi-note | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q26 | multi-note | 0% | n23 | 0 | no | I'm turning it down: the offline sync project is the growth I want, and Dana's support matters more right now [2]. |
| q27 | decision | 100% | n15, n21 | 0 | no | The Cherokee Purple split after the heat wave, so next year I'll mulch more and water deeper but less often [1]. Rabies booster is done; the next one is due in… |
| q28 | lookup | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q29 | unanswerable | - | - | 0 | yes | I couldn't find that in your notes. |
| q30 | unanswerable | - | - | 0 | yes | I couldn't find that in your notes. |
| q31 | unanswerable | - | - | 0 | yes | I couldn't find that in your notes. |
| q32 | unanswerable | - | - | 0 | yes | I couldn't find that in your notes. |
| q33 | unanswerable | - | - | 0 | yes | I couldn't find that in your notes. |
| q34 | unanswerable | - | - | 0 | yes | I couldn't find that in your notes. |
| q35 | paraphrase | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q36 | paraphrase | 0% | - | 0 | yes | I couldn't find that in your notes. |
| q37 | paraphrase | 0% | - | 0 | yes | I couldn't find that in your notes. |
