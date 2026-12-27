package dev.harkirat.hindsight

import dev.harkirat.hindsight.eval.AnswerScores
import dev.harkirat.hindsight.eval.EvalBaseline
import dev.harkirat.hindsight.eval.EvalReport
import dev.harkirat.hindsight.eval.RetrievalScores
import dev.harkirat.hindsight.retrieval.FusionWeights
import dev.harkirat.hindsight.retrieval.RetrievalMode
import kotlin.test.Test
import kotlin.test.assertEquals

class EvalBaselineTest {
    private val answers = AnswerScores(
        factCoverage = 0.26,
        citationPrecision = 0.68,
        citationRecall = 0.29,
        invalidCitationRate = 0.0,
        groundedSentenceRate = 1.0,
        judgedGroundedRate = null,
        judgeUnclearSentences = 0,
        judgeControlRejectRate = null,
        judgeControlCount = 0,
        abstentionAccuracy = 1.0,
        falseAbstentionRate = 0.65,
        errorCount = 0,
        meanLatencyMillis = 1,
        p95LatencyMillis = 1,
        meanFirstTokenMillis = 1,
    )

    private fun hybrid(recallAt5: Double, isSweep: Boolean = false) =
        RetrievalScores(RetrievalMode.HYBRID, FusionWeights.DEFAULT, isSweep, 0.66, 0.90, recallAt5, 0.78)

    private fun regressions(
        answers: AnswerScores? = this.answers,
        retrieval: List<RetrievalScores> = listOf(hybrid(0.90)),
    ): List<String> =
        EvalBaseline().regressions(EvalReport("d", 30, 37, "e", "m", null, retrieval, answers, emptyList()))

    @Test
    fun baselineAndBetterScoresPass() {
        assertEquals(emptyList(), regressions())
        assertEquals(
            emptyList(),
            regressions(answers.copy(factCoverage = 0.5, falseAbstentionRate = 0.3), listOf(hybrid(1.0))),
        )
    }

    @Test
    fun latencyIsNotCompared() {
        val slow = answers.copy(meanLatencyMillis = 60_000, p95LatencyMillis = 90_000, meanFirstTokenMillis = 60_000)
        assertEquals(emptyList(), regressions(slow))
    }

    @Test
    fun eachWorseScoreIsReported() {
        assertEquals(
            listOf("Hybrid recall@5 is 89%, below the baseline of 90%"),
            regressions(retrieval = listOf(hybrid(1.0, isSweep = true), hybrid(0.89))),
        )
        val cases = mapOf(
            answers.copy(factCoverage = 0.25) to "Fact coverage is 25%, below the baseline of 26%",
            answers.copy(citationPrecision = 0.67) to "Citation precision is 67%, below the baseline of 68%",
            answers.copy(citationRecall = 0.28) to "Citation recall is 28%, below the baseline of 29%",
            answers.copy(groundedSentenceRate = 0.99) to "Grounded sentences is 99%, below the baseline of 100%",
            answers.copy(abstentionAccuracy = 0.83) to "Correct abstention is 83%, below the baseline of 100%",
            answers.copy(invalidCitationRate = 0.01) to "Answers with an invalid citation is 1%, above the baseline of 0%",
            answers.copy(falseAbstentionRate = 0.66) to "False abstention is 66%, above the baseline of 65%",
            answers.copy(errorCount = 1) to "Errors: 1, above the baseline of 0",
        )
        cases.forEach { (scores, message) -> assertEquals(listOf(message), regressions(scores)) }
    }

    @Test
    fun missingScoresFail() {
        assertEquals(
            listOf("The report has no scores for the shipped hybrid retrieval", "The report has no answer scores"),
            regressions(answers = null, retrieval = listOf(hybrid(1.0, isSweep = true))),
        )
    }
}
