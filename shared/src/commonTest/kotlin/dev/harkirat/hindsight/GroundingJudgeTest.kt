package dev.harkirat.hindsight

import dev.harkirat.hindsight.agent.Source
import dev.harkirat.hindsight.eval.EvalDataset
import dev.harkirat.hindsight.eval.EvalNote
import dev.harkirat.hindsight.eval.EvalQuestion
import dev.harkirat.hindsight.eval.EvalRunner
import dev.harkirat.hindsight.eval.Grounding
import dev.harkirat.hindsight.eval.ModelSupportJudge
import dev.harkirat.hindsight.eval.ReportFormatter
import dev.harkirat.hindsight.eval.SupportJudge
import dev.harkirat.hindsight.eval.Verdict
import dev.harkirat.hindsight.model.ExtractiveModel
import dev.harkirat.hindsight.model.ModelError
import dev.harkirat.hindsight.model.ModelErrorKind
import dev.harkirat.hindsight.retrieval.HashingEmbedder
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Records what it was asked and answers from a fixed rule. */
private class RecordingJudge(private val rule: (String) -> Verdict) : SupportJudge {
    override val judgeName: String = "recording"
    val statements: MutableList<String> = mutableListOf()
    val evidence: MutableList<String> = mutableListOf()

    override suspend fun judge(statement: String, evidence: String): Verdict {
        statements.add(statement)
        this.evidence.add(evidence)
        return rule(statement)
    }
}

class GroundingJudgeTest {
    private val sources = listOf(
        Source(1, "sleep", "Sleep experiment", "sleep#0", "Two weeks of no screens after 10pm.", "2026-05-02"),
    )

    @Test
    fun parsesYesNoReplies() {
        assertEquals(Verdict.SUPPORTED, ModelSupportJudge.parse("Yes."))
        assertEquals(Verdict.SUPPORTED, ModelSupportJudge.parse("  yes, it says so"))
        assertEquals(Verdict.UNSUPPORTED, ModelSupportJudge.parse("No"))
        assertEquals(Verdict.UNCLEAR, ModelSupportJudge.parse("Yesterday it said"))
        assertEquals(Verdict.UNCLEAR, ModelSupportJudge.parse("It depends."))
    }

    @Test
    fun modelJudgeAsksWithEvidenceAndTreatsFailuresAsUnclear() = runTest {
        val model = ScriptedModel(listOf(listOf(Step.Complete("Yes.")), listOf(Step.Fail(ModelError(ModelErrorKind.GUARDRAIL_VIOLATION, "no")))))
        val judge = ModelSupportJudge(model)

        assertEquals(Verdict.SUPPORTED, judge.judge("You avoid screens at night.", "Sleep experiment: no screens after 10pm."))
        assertTrue(model.prompts[0].startsWith("Evidence:\nSleep experiment: no screens after 10pm."), model.prompts[0])
        assertTrue(model.prompts[0].contains("Statement: You avoid screens at night."))
        assertEquals(Verdict.UNCLEAR, judge.judge("x", "y"))
    }

    @Test
    fun paraphraseTheLexicalCheckMissesCanBeJudgedSupported() = runTest {
        val judge = RecordingJudge { Verdict.SUPPORTED }
        val judged = Grounding.judge("You stopped using devices before bed [1].", sources, judge).single()

        assertTrue(!judged.check.supported, "few shared words, so the lexical check says unsupported")
        assertEquals(Verdict.SUPPORTED, judged.judged)
        assertEquals(listOf("You stopped using devices before bed."), judge.statements, "citation markers are stripped")
        assertEquals("Sleep experiment: Two weeks of no screens after 10pm.", judge.evidence.single())
    }

    @Test
    fun uncitedSentencesAreUnsupportedWithoutAskingTheJudge() = runTest {
        val judge = RecordingJudge { Verdict.SUPPORTED }
        val judged = Grounding.judge("You stopped screens after 10pm. It worked [9].", sources, judge)

        assertEquals(listOf(Verdict.UNSUPPORTED, Verdict.UNSUPPORTED), judged.map { it.judged })
        assertTrue(judge.statements.isEmpty(), "no citation, or an unknown one, means nothing to check against")
    }

    @Test
    fun runnerReportsJudgedGroundingAndDisagreements() = runTest {
        val dataset = EvalDataset(
            name = "tiny",
            notes = listOf(
                EvalNote("b", "Garden", "2026-04-20", "Planted Sungold tomatoes and basil."),
                EvalNote("c", "Dentist", "2026-03-03", "No cavities."),
            ),
            questions = listOf(EvalQuestion("q1", "Which tomatoes did I plant?", listOf("b"), listOf(listOf("Sungold")))),
        )
        val withJudge = EvalRunner(dataset, HashingEmbedder(), ExtractiveModel(), RecordingJudge { Verdict.UNSUPPORTED }).run(null)
        val answers = withJudge.answers!!
        assertEquals(1.0, answers.groundedSentenceRate, "the extractive answer quotes its source")
        assertEquals(0.0, answers.judgedGroundedRate)
        assertEquals(0, answers.judgeUnclearSentences)

        val markdown = ReportFormatter.markdown(withJudge, "t")
        assertTrue(markdown.contains("- Grounding judge: `recording`"))
        assertTrue(markdown.contains("| Grounded sentences (judge) | 0% (0 unclear) |"))
        assertTrue(markdown.contains("| q1 | supported | unsupported |"), markdown)
        assertEquals(1.0, answers.judgeControlRejectRate, "the always-no judge rejects the mismatched pair")
        assertEquals(1, answers.judgeControlCount)
        assertTrue(markdown.contains("| Judge control: rejects a sentence against an unrelated note | 100% (1 pairs) |"))

        val yesMan = EvalRunner(dataset, HashingEmbedder(), ExtractiveModel(), RecordingJudge { Verdict.SUPPORTED }).run(null)
        assertEquals(0.0, yesMan.answers!!.judgeControlRejectRate, "a judge that always says yes fails the control")

        val withoutJudge = EvalRunner(dataset, HashingEmbedder(), ExtractiveModel()).run(null)
        assertNull(withoutJudge.answers!!.judgedGroundedRate)
        assertTrue(!ReportFormatter.markdown(withoutJudge, "t").contains("judge"))
    }
}
