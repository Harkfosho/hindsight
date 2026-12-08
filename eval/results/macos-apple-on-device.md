# Hindsight eval: nl embedder + apple model (macOS Version 27.2.1 (Build 26B131))

- Dataset: `journal-v1` (30 notes, 34 questions)
- Embedder: `nl-sentence-en-r1-d512`
- Answer model: `apple-foundation-models-on-device`

## Retrieval (answerable questions, note level)

| Mode | Recall@1 | Recall@3 | Recall@5 | MRR |
|---|---|---|---|---|
| lexical | 75% | 93% | 93% | 0.86 |
| semantic | 20% | 38% | 54% | 0.34 |
| hybrid | 59% | 88% | 96% | 0.77 |

## Answers (hybrid retrieval)

| Metric | Value |
|---|---|
| Fact coverage (answerable) | 93% |
| Citation precision | 100% |
| Citation recall | 93% |
| Grounded sentences | 92% |
| Answers with an invalid citation | 0% |
| Correct abstention (unanswerable) | 100% |
| False abstention (answerable) | 4% |
| Errors | 1 |
| Latency mean / p95 | 1151 ms / 1642 ms |
| Time to first token (mean) | 1059 ms |

## Per question

| Id | Category | Facts | Cited | Abstained | Answer |
|---|---|---|---|---|---|
| q01 | decision | 100% | n01 | no | You decided to take the smaller place in Normal Heights for the move [2]. The rent is $2,350, it's a 12 minute bike ride to work, and the landlord allows the ca |
| q02 | lookup | 100% | n01 | no | The rent at the new apartment in Normal Heights is $2,350 [4]. |
| q03 | lookup | 100% | n02 | no | The movers, Coastline Movers, are scheduled to arrive on October 31 with an 8am window [2]. |
| q04 | lookup | 100% | n04 | no | The physio said the knee pain is IT band tightness, not a joint problem [2]. They recommended foam rolling every evening and doing clamshells, 3 sets of 15. |
| q05 | lookup | 100% | n03 | no | Your half marathon is the Bay Trail Half on December 13 [1]. |
| q06 | lookup | 100% | n06 | no | Dana wants you to lead the offline sync project end to end before the spring review [1]. You need to write the design doc by October 16 and pair with Luis on co |
| q07 | paraphrase | 100% | n08 | no | You should get Sam new bike lights because his front light broke in October [2]. |
| q08 | paraphrase | 100% | n09 | no | The car maintenance cost $412 [1]. |
| q09 | decision | 100% | n23 | no | You turned down the startup job because the role was mostly maintenance work, and you wanted to focus on the offline sync project, with Dana's support being mor |
| q10 | decision | 100% | n16 | no | You bought the 14 inch laptop with 32 GB of memory because you carry it every day and battery life matters more than screen size [1]. |
| q11 | lookup | 100% | n15 | no | The beans in the garden got powdery mildew, so you pulled them [2]. |
| q12 | lookup | 100% | n14 | no | You planted two Sungolds and one Cherokee Purple tomato [1]. |
| q13 | paraphrase | 0% | - | yes | I couldn't find that in your notes. |
| q14 | paraphrase | 100% | n10 | no | Your emergency fund is at $8,200, with a goal of $10,000 by March [1]. |
| q15 | paraphrase | 100% | n11 | no | You fly to Mexico from January 9 to January 17 [5]. |
| q16 | lookup | 100% | n12 | no | You are taught Spanish lessons by Elena [1]. |
| q17 | lookup | 50% | n21 | no | The vet said that Miso has lost half a pound, which is good [2]. |
| q18 | paraphrase | 100% | n20 | no | Cutting screens at night after 10pm for two weeks made you fall asleep in about 15 minutes instead of 40 [1]. You also woke up less in the night. |
| q19 | paraphrase | 100% | n24 | no | You have a wedding toast prep for Ravi's wedding on November 21, which includes starting with the camping story where he forgot the tent poles, keeping the spee |
| q20 | lookup | 100% | n19 | no | You are leaning toward a "last-writer-wins" approach per field, using a vector clock only for the notes body [2]. Luis worries about clock skew on devices, so y |
| q21 | lookup | 100% | n28 | no | Your parents arrive on December 20 and stay through the 27th [1]. You need to clear the desk in the guest room and arrange to see the tide pools at Cabrillo for |
| q22 | lookup | 0% | - | no | GUARDRAIL_VIOLATION: The on-device model declined to answer this question. |
| q23 | paraphrase | 100% | n13 | no | Your therapist suggested waiting a day before agreeing to a new request and asking what you'd drop to make room [1]. |
| q24 | lookup | 100% | n18 | no | Your podcast idea is called "Second Draft" [1]. |
| q25 | multi-note | 50% | n04 | no | Your knee pain is due to IT band tightness, not a joint problem [2]. Training includes foam rolling every evening, doing clamshells for 3 sets of 15, and follow |
| q26 | multi-note | 100% | n06 | no | You have two plans with Luis on the offline sync project: you need to write the design doc by October 16 and pair with Luis on conflict resolution [1]. |
| q27 | decision | 100% | n15 | no | You should mulch more and water deeper but less often next year because the Cherokee Purple split after the heat wave [1]. |
| q28 | lookup | 100% | n22 | no | You volunteer at the food bank warehouse, sorting produce on Saturday mornings from 9 to noon [1]. You signed up for twice a month [1]. |
| q29 | unanswerable | - | - | yes | I couldn't find that in your notes. |
| q30 | unanswerable | - | - | yes | I couldn't find that in your notes. |
| q31 | unanswerable | - | - | yes | I couldn't find that in your notes. |
| q32 | unanswerable | - | - | yes | I couldn't find that in your notes. |
| q33 | unanswerable | - | - | yes | I couldn't find that in your notes. |
| q34 | unanswerable | - | - | yes | I couldn't find that in your notes. |
