# Hindsight eval: CI fakes (hashing embedder + extractive baseline)

- Dataset: `journal-v2` (30 notes, 37 questions)
- Embedder: `hashing-v1-256`
- Answer model: `extractive-baseline`

## Retrieval (answerable questions, note level)

| Mode | Recall@1 | Recall@3 | Recall@5 | MRR |
|---|---|---|---|---|
| lexical | 69% | 84% | 84% | 0.77 |
| semantic | 60% | 84% | 84% | 0.71 |
| **hybrid** (lexical 1.00, semantic 0.10, shipped) | 66% | 90% | 90% | 0.78 |
| hybrid sweep (lexical 1.00, semantic 1.00) | 69% | 90% | 90% | 0.80 |
| hybrid sweep (lexical 1.00, semantic 0.75) | 66% | 90% | 90% | 0.78 |
| hybrid sweep (lexical 1.00, semantic 0.50) | 66% | 90% | 90% | 0.78 |
| hybrid sweep (lexical 1.00, semantic 0.25) | 66% | 90% | 90% | 0.78 |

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

| Id | Category | Facts | Cited | Sources | Tool calls | Abstained | Answer |
|---|---|---|---|---|---|---|---|
| q01 | decision | 100% | n01 | n02, n01, n18, n23, n28 | 0 | no | Decided: we're taking the smaller place in Normal Heights [2]. |
| q02 | lookup | 0% | - | n01, n29, n08, n13, n10 | 0 | yes | I couldn't find that in your notes. |
| q03 | lookup | 100% | n04, n02 | n04, n02, n07, n23, n11 | 0 | no | Follow up in four weeks if the pain comes back [1]. Booked Coastline Movers for October 31 with an 8am arrival window [2]. |
| q04 | lookup | 50% | n04 | n04, n03, n13, n12, n21 | 0 | no | The physio said the knee pain is IT band tightness, not a joint problem [1]. |
| q05 | lookup | 100% | n03, n05 | n03, n05, n21, n26, n12 | 0 | no | The race is the Bay Trail Half on December 13 [1]. Everyone liked the first half more than the ending, and Priya thought the sister's letters were the best par… |
| q06 | lookup | 100% | n23 | n06, n23, n28, n19, n26 | 0 | no | I'm turning it down: the offline sync project is the growth I want, and Dana's support matters more right now [2]. |
| q07 | paraphrase | 0% | - | n08, n24, n17, n14, n04 | 0 | yes | I couldn't find that in your notes. |
| q08 | paraphrase | 0% | - | n23, n09, n26, n06, n01 | 0 | yes | I couldn't find that in your notes. |
| q09 | decision | 100% | n23 | n23, n21, n08, n24, n05 | 0 | no | I'm turning it down: the offline sync project is the growth I want, and Dana's support matters more right now [1]. |
| q10 | decision | 0% | - | n16, n12, n15, n26, n25 | 0 | yes | I couldn't find that in your notes. |
| q11 | lookup | 0% | - | n14, n15, n26, n19, n02 | 0 | yes | I couldn't find that in your notes. |
| q12 | lookup | 100% | n14 | n14, n11, n16, n22, n09 | 0 | no | Planted tomatoes (two Sungold, one Cherokee Purple), basil and a row of bush beans in the raised bed [1]. |
| q13 | paraphrase | 0% | - | n08, n06, n29, n17, n20 | 0 | yes | I couldn't find that in your notes. |
| q14 | paraphrase | 0% | - | n10, n16, n14, n12, n24 | 0 | yes | I couldn't find that in your notes. |
| q15 | paraphrase | 0% | - | n27, n26, n10, n23, n07 | 0 | yes | I couldn't find that in your notes. |
| q16 | lookup | 0% | - | n12, n15, n03, n11, n20 | 0 | yes | I couldn't find that in your notes. |
| q17 | lookup | 50% | n21 | n21, n13, n12, n03, n18 | 0 | no | She's lost half a pound, which the vet says is good [1]. |
| q18 | paraphrase | 0% | - | n20, n11, n10, n16, n29 | 0 | yes | I couldn't find that in your notes. |
| q19 | paraphrase | 0% | - | n24, n11, n15, n08, n20 | 0 | yes | I couldn't find that in your notes. |
| q20 | lookup | 0% | - | n06, n19, n23, n03, n07 | 0 | yes | I couldn't find that in your notes. |
| q21 | lookup | 0% | - | n28, n02, n07, n03, n09 | 0 | yes | I couldn't find that in your notes. |
| q22 | lookup | 0% | - | n27, n30, n08, n06, n29 | 0 | yes | I couldn't find that in your notes. |
| q23 | paraphrase | 0% | - | n13, n17, n12, n21, n03 | 0 | yes | I couldn't find that in your notes. |
| q24 | lookup | 0% | n18 | n18, n08, n29, n20, n10 | 0 | no | Idea for a podcast: short interviews with people who changed careers after 35 [1]. |
| q25 | multi-note | 0% | - | n04, n03, n13, n27, n12 | 0 | yes | I couldn't find that in your notes. |
| q26 | multi-note | 0% | n23 | n06, n23, n19, n11, n01 | 0 | no | I'm turning it down: the offline sync project is the growth I want, and Dana's support matters more right now [2]. |
| q27 | decision | 100% | n15, n21 | n15, n21, n18, n14, n25 | 0 | no | The Cherokee Purple split after the heat wave, so next year I'll mulch more and water deeper but less often [1]. Rabies booster is done; the next one is due in… |
| q28 | lookup | 0% | - | n22, n19, n23, n10, n18 | 0 | yes | I couldn't find that in your notes. |
| q29 | unanswerable | - | - | n09, n01, n23, n18, n02 | 0 | yes | I couldn't find that in your notes. |
| q30 | unanswerable | - | - | n05, n12, n17, n08, n25 | 0 | yes | I couldn't find that in your notes. |
| q31 | unanswerable | - | - | n25, n20, n02, n05, n11 | 0 | yes | I couldn't find that in your notes. |
| q32 | unanswerable | - | - | n29, n08, n13, n10, n26 | 0 | yes | I couldn't find that in your notes. |
| q33 | unanswerable | - | - | n28, n05, n01, n26, n16 | 0 | yes | I couldn't find that in your notes. |
| q34 | unanswerable | - | - | n12, n17, n30, n15, n05 | 0 | yes | I couldn't find that in your notes. |
| q35 | paraphrase | 0% | - | n10, n19, n20, n06, n25 | 0 | yes | I couldn't find that in your notes. |
| q36 | paraphrase | 0% | - | n02, n13, n04, n22, n21 | 0 | yes | I couldn't find that in your notes. |
| q37 | paraphrase | 0% | - | n11, n20, n08, n14, n24 | 0 | yes | I couldn't find that in your notes. |
