# Hindsight eval: nl embedder + apple model (macOS Version 27.2.1 (Build 26B131))

- Dataset: `journal-v2` (30 notes, 37 questions)
- Embedder: `nl-sentence-en-r1-d512`
- Answer model: `apple-foundation-models-on-device`
- Grounding judge: `apple-foundation-models-on-device (yes/no judge)`

## Retrieval (answerable questions, note level)

| Mode | Recall@1 | Recall@3 | Recall@5 | MRR |
|---|---|---|---|---|
| lexical | 69% | 84% | 84% | 0.77 |
| semantic | 19% | 35% | 50% | 0.31 |
| **hybrid** (lexical 1.00, semantic 0.10, shipped) | 69% | 84% | 87% | 0.79 |
| hybrid sweep (lexical 1.00, semantic 1.00) | 55% | 79% | 87% | 0.70 |
| hybrid sweep (lexical 1.00, semantic 0.75) | 55% | 82% | 87% | 0.70 |
| hybrid sweep (lexical 1.00, semantic 0.50) | 60% | 82% | 87% | 0.73 |
| hybrid sweep (lexical 1.00, semantic 0.25) | 66% | 82% | 87% | 0.77 |

## Answers (hybrid retrieval)

| Metric | Value |
|---|---|
| Fact coverage (answerable) | 90% |
| Citation precision | 100% |
| Citation recall | 93% |
| Grounded sentences (lexical) | 92% |
| Grounded sentences (judge) | 95% (0 unclear) |
| Judge control: rejects a sentence against an unrelated note | 100% (28 pairs) |
| Answers with an invalid citation | 0% |
| Correct abstention (unanswerable) | 100% |
| False abstention (answerable) | 7% |
| Errors | 1 |
| Latency mean / p95 | 1548 ms / 2281 ms |
| Time to first token (mean) | 1411 ms |

## Grounding: lexical check vs judge

| Id | Lexical | Judge | Sentence |
|---|---|---|---|
| q36 | unsupported (33% overlap) | supported | You were advised to brush more gently using a soft brush [6]. |

## Per question

| Id | Category | Facts | Cited | Sources | Tool calls | Abstained | Answer |
|---|---|---|---|---|---|---|---|
| q01 | decision | 100% | n01 | n02, n01, n13, n30, n06 | 0 | no | You decided to take the smaller place in Normal Heights [2]. Rent is $2,350, it's a 12 minute bike ride to work, and the landlord allows the cat. The lease sta… |
| q02 | lookup | 100% | n01 | n01, n29, n13, n08, n10 | 0 | no | The rent at the new apartment in Normal Heights is $2,350 [1]. |
| q03 | lookup | 100% | n02 | n04, n02, n13, n30, n06 | 0 | no | The movers, Coastline Movers, are scheduled to arrive on October 31 with an 8am window [2]. |
| q04 | lookup | 100% | n04 | n04, n13, n03, n12, n21 | 0 | no | The physio said your knee pain is due to IT band tightness, not a joint problem [1]. They recommended foam rolling every evening and doing clamshells, 3 sets o… |
| q05 | lookup | 100% | n03 | n03, n05, n21, n13, n04 | 0 | no | Your half marathon is the Bay Trail Half on December 13 [1]. |
| q06 | lookup | 100% | n06 | n06, n23, n28, n13, n12 | 0 | no | Dana wants you to lead the offline sync project end to end before the spring review [1]. You should write the design doc by October 16 and pair with Luis on co… |
| q07 | paraphrase | 100% | n08 | n08, n24, n13, n06, n28 | 0 | no | You should get Sam new bike lights because his front light broke in October [1]. |
| q08 | paraphrase | 100% | n09 | n09, n23, n30, n13, n04 | 0 | no | The car maintenance cost $412 [1]. |
| q09 | decision | 100% | n23 | n23, n21, n13, n30, n17 | 0 | no | You turned down the startup job because the role was mostly maintenance work, and you wanted to focus on the offline sync project, which you feel is the growth… |
| q10 | decision | 100% | n16 | n16, n30, n13, n07, n23 | 0 | no | You bought the 14 inch laptop with 32 GB of memory because you carry it every day and battery life matters more than screen size [1]. |
| q11 | lookup | 100% | n15 | n14, n15, n07, n29, n17 | 0 | no | The beans in the garden got powdery mildew, so you pulled them [2]. |
| q12 | lookup | 100% | n14 | n14, n07, n15, n29, n17 | 0 | no | You planted two Sungolds and one Cherokee Purple tomato [1]. |
| q13 | paraphrase | 0% | - | n06, n07, n13, n12, n18, n14, n15, n29, n08 | 1 | yes | I couldn't find that in your notes. |
| q14 | paraphrase | 100% | n10 | n10, n30, n13, n07, n06 | 0 | no | Your savings goal is $10,000 by March, and the emergency fund is currently at $8,200 [1]. |
| q15 | paraphrase | 100% | n11 | n06, n07, n04, n30, n11 | 0 | no | You fly to Mexico from January 9 to January 17 [5]. |
| q16 | lookup | 100% | n12 | n12, n13, n18, n28, n04 | 0 | no | You are taught Spanish lessons by Elena [1]. |
| q17 | lookup | 50% | n21 | n21, n13, n12, n03, n06 | 0 | no | The vet said that Miso had lost half a pound, which is good [1]. |
| q18 | paraphrase | 100% | n20 | n20, n11, n16, n10, n13 | 0 | no | Cutting screens at night after 10pm for two weeks made you fall asleep in about 15 minutes instead of 40 [1]. You also woke up less in the night [1]. |
| q19 | paraphrase | 100% | n24 | n24, n11, n13, n12, n06 | 0 | no | You have a plan to toast for Ravi's wedding on November 21, starting with the camping story where he forgot the tent poles, keeping the speech under three minu… |
| q20 | lookup | 100% | n19 | n06, n19, n23, n13, n04 | 0 | no | You are leaning toward a "last-writer-wins" approach per field, using a vector clock only for the notes body [2]. Luis worries about clock skew on devices, so… |
| q21 | lookup | 100% | n28 | n28, n02, n13, n06, n30 | 0 | no | Your parents arrive on December 20 and stay through the 27th [1]. You need to clear the desk in the guest room and arrange to see the tide pools at Cabrillo [1… |
| q22 | lookup | 0% | - | - | 0 | no | Declined by on-device guardrails. Try rephrasing the question. |
| q23 | paraphrase | 100% | n13 | n13, n17, n12, n21, n03 | 0 | no | Your therapist suggested waiting a day before agreeing to a new request and asking what you'd drop to make room [1]. |
| q24 | lookup | 100% | n18 | n18, n08, n13, n06, n12 | 0 | no | Your podcast idea is called "Second Draft" [1]. |
| q25 | multi-note | 50% | n04, n03 | n04, n13, n03, n27, n30 | 0 | no | Your knee problem was IT band tightness, not a joint issue, and the physio advised foam rolling every evening and doing clamshells, 3 sets of 15 [1]. Your half… |
| q26 | multi-note | 100% | n06 | n06, n23, n19, n11, n13 | 0 | no | You have two plans with Luis on the offline sync project: you need to write the design doc by October 16 and pair with Luis on conflict resolution [1]. |
| q27 | decision | 100% | n15 | n15, n21, n14, n18, n25 | 0 | no | You should mulch more and water deeper but less often, as the Cherokee Purple split after the heat wave [1]. |
| q28 | lookup | 100% | n22 | n22, n13, n06, n30, n07 | 0 | no | You volunteer at the food bank warehouse, sorting produce on Saturday mornings from 9 to noon [1]. You signed up for twice a month [1]. |
| q29 | unanswerable | - | - | n09, n01, n13, n30, n23, n06, n16, n02 | 1 | yes | I couldn't find that in your notes. |
| q30 | unanswerable | - | - | n05, n13, n30, n23, n12, n18, n02, n04, n24 | 1 | yes | I couldn't find that in your notes. |
| q31 | unanswerable | - | - | n25, n20, n02, n05, n11, n28 | 1 | yes | I couldn't find that in your notes. |
| q32 | unanswerable | - | - | n29, n13, n08, n10, n30, n16, n23, n18 | 1 | yes | I couldn't find that in your notes. |
| q33 | unanswerable | - | - | n07, n06, n04, n13, n17, n14, n29, n26 | 1 | yes | I couldn't find that in your notes. |
| q34 | unanswerable | - | - | n12, n17, n30, n15, n05, n04, n07, n24 | 1 | yes | I couldn't find that in your notes. |
| q35 | paraphrase | 100% | n20 | n10, n13, n12, n06, n30, n20, n08, n23, n29 | 1 | no | Your bedtime rule is to avoid screens after 10pm for two weeks, allowing a paper book [6]. |
| q36 | paraphrase | 100% | n17 | n13, n12, n06, n30, n20, n17, n09, n28, n21, n29 | 1 | no | You were advised to brush more gently using a soft brush [6]. |
| q37 | paraphrase | 0% | - | n11, n13, n24, n30, n06, n08, n16, n12, n18 | 1 | yes | I couldn't find that in your notes. |
