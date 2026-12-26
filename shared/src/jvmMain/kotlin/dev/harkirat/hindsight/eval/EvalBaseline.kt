package dev.harkirat.hindsight.eval

import dev.harkirat.hindsight.retrieval.RetrievalMode
import kotlin.math.roundToInt

/**
 * The scores the CI eval must not fall below, in whole percent as the report shows them.
 * The defaults are the committed `eval/results/ci-fakes.md`; when a change moves a score on purpose,
 * update them together with that report. Latency is left out because it varies between runs.
 */
data class EvalBaseline(
    val minHybridRecallAt5: Int = 90,
    val minFactCoverage: Int = 26,
    val minCitationPrecision: Int = 68,
    val minCitationRecall: Int = 29,
    val minGroundedSentences: Int = 100,
    val minCorrectAbstention: Int = 100,
    val maxInvalidCitations: Int = 0,
    val maxFalseAbstention: Int = 65,
    val maxErrors: Int = 0,
) {
    /** One message per score in [report] that is worse than this baseline; empty when none is. */
    fun regressions(report: EvalReport): List<String> {
        val problems = ArrayList<String>()
        fun atLeast(name: String, value: Double, min: Int) {
            val percent = (value * 100).roundToInt()
            if (percent < min) problems.add("$name is $percent%, below the baseline of $min%")
        }
        fun atMost(name: String, value: Double, max: Int) {
            val percent = (value * 100).roundToInt()
            if (percent > max) problems.add("$name is $percent%, above the baseline of $max%")
        }

        val hybrid = report.retrieval.firstOrNull { it.mode == RetrievalMode.HYBRID && !it.isSweep }
        if (hybrid == null) {
            problems.add("The report has no scores for the shipped hybrid retrieval")
        } else {
            atLeast("Hybrid recall@5", hybrid.recallAt5, minHybridRecallAt5)
        }

        val answers = report.answers
        if (answers == null) {
            problems.add("The report has no answer scores")
        } else {
            atLeast("Fact coverage", answers.factCoverage, minFactCoverage)
            atLeast("Citation precision", answers.citationPrecision, minCitationPrecision)
            atLeast("Citation recall", answers.citationRecall, minCitationRecall)
            atLeast("Grounded sentences", answers.groundedSentenceRate, minGroundedSentences)
            atLeast("Correct abstention", answers.abstentionAccuracy, minCorrectAbstention)
            atMost("Answers with an invalid citation", answers.invalidCitationRate, maxInvalidCitations)
            atMost("False abstention", answers.falseAbstentionRate, maxFalseAbstention)
            if (answers.errorCount > maxErrors) {
                problems.add("Errors: ${answers.errorCount}, above the baseline of $maxErrors")
            }
        }
        return problems
    }
}
