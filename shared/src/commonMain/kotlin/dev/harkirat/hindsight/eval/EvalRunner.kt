package dev.harkirat.hindsight.eval

import dev.harkirat.hindsight.agent.Answer
import dev.harkirat.hindsight.agent.AskAgent
import dev.harkirat.hindsight.agent.AskEvent
import dev.harkirat.hindsight.agent.CitationParser
import dev.harkirat.hindsight.core.SystemClock
import dev.harkirat.hindsight.core.UuidGenerator
import dev.harkirat.hindsight.model.AnswerModel
import dev.harkirat.hindsight.notes.InMemoryNoteStore
import dev.harkirat.hindsight.notes.NoteLibrary
import dev.harkirat.hindsight.retrieval.EmbeddingProvider
import dev.harkirat.hindsight.retrieval.FusionWeights
import dev.harkirat.hindsight.retrieval.RetrievalMode
import kotlin.math.roundToLong
import kotlin.time.TimeSource

fun interface EvalProgress {
    fun onQuestion(index: Int, total: Int, questionId: String)
}

data class RetrievalScores(
    val mode: RetrievalMode,
    /** Fusion weights used for HYBRID rows; null for single-ranker modes. */
    val weights: FusionWeights?,
    /** True for the extra hybrid rows of the fusion-weight sweep (not what the app ships). */
    val isSweep: Boolean,
    val recallAt1: Double,
    val recallAt3: Double,
    val recallAt5: Double,
    val mrr: Double,
)

data class QuestionResult(
    val question: EvalQuestion,
    val answerText: String,
    val citedNoteIds: List<String>,
    val invalidCitations: List<Int>,
    val abstained: Boolean,
    val factCoverage: Double,
    val supportedSentences: Int,
    val contentSentences: Int,
    val toolCalls: Int,
    val latencyMillis: Long,
    val firstTokenMillis: Long?,
    val error: String?,
    /** Per-sentence lexical checks, with the judge's verdicts when a judge ran. */
    val sentences: List<Grounding.JudgedSentence> = emptyList(),
    /** The judge's verdict on a cited sentence paired with an unrelated note (should be UNSUPPORTED). */
    val controlVerdict: Verdict? = null,
    /** Notes the model was given as sources for the final answer, in rank order, without duplicates. */
    val sourceNoteIds: List<String> = emptyList(),
)

data class AnswerScores(
    /** Answerable questions: mean fraction of expected facts present in the answer. */
    val factCoverage: Double,
    /** Answers with citations: mean fraction of cited notes that are actually relevant. */
    val citationPrecision: Double,
    /** Answerable questions: mean fraction of relevant notes that the answer cites. */
    val citationRecall: Double,
    /** Answers (not abstentions) that cite a source number that was never shown. */
    val invalidCitationRate: Double,
    /** Non-abstention answers: fraction of content sentences supported by their citations. */
    val groundedSentenceRate: Double,
    /** Like [groundedSentenceRate] but by the [SupportJudge], over sentences it gave a clear verdict on; null without a judge. */
    val judgedGroundedRate: Double?,
    /** Sentences the judge could not decide (failure or an answer other than yes/no). */
    val judgeUnclearSentences: Int,
    /** Negative control: share of mismatched sentence/note pairs the judge rejected; null without a judge. */
    val judgeControlRejectRate: Double?,
    val judgeControlCount: Int,
    /** Unanswerable questions where the model correctly said it could not find the answer. */
    val abstentionAccuracy: Double,
    /** Answerable questions where the model wrongly abstained. */
    val falseAbstentionRate: Double,
    val errorCount: Int,
    val meanLatencyMillis: Long,
    val p95LatencyMillis: Long,
    val meanFirstTokenMillis: Long?,
)

data class EvalReport(
    val datasetName: String,
    val noteCount: Int,
    val questionCount: Int,
    val embedderId: String,
    val modelName: String,
    /** The entailment-style judge used for grounding, or null when only the lexical check ran. */
    val judgeName: String?,
    val retrieval: List<RetrievalScores>,
    val answers: AnswerScores?,
    val results: List<QuestionResult>,
)

/** Runs the dataset through the same [NoteLibrary] and [AskAgent] the apps use. */
class EvalRunner(
    private val dataset: EvalDataset,
    private val embedder: EmbeddingProvider,
    private val model: AnswerModel?,
    /** Optional entailment-style grounding judge; the lexical check always runs. */
    private val judge: SupportJudge? = null,
) {
    suspend fun run(progress: EvalProgress?): EvalReport {
        val problems = dataset.validate()
        require(problems.isEmpty()) { "Invalid dataset: ${problems.joinToString("; ")}" }

        val library = NoteLibrary(InMemoryNoteStore(), embedder, SystemClock, UuidGenerator)
        library.import(dataset.notes.map { it.toNote() })

        val answerable = dataset.questions.filter { it.answerable }
        val retrieval = RetrievalMode.entries.map { mode ->
            scoreRetrieval(library, answerable, mode, FusionWeights.DEFAULT, isSweep = false)
        } + SEMANTIC_WEIGHT_SWEEP
            .map { FusionWeights(lexical = 1.0, semantic = it) }
            .filter { it != FusionWeights.DEFAULT }
            .map { scoreRetrieval(library, answerable, RetrievalMode.HYBRID, it, isSweep = true) }

        val results = if (model != null) {
            val agent = AskAgent(library, model)
            dataset.questions.mapIndexed { index, question ->
                progress?.onQuestion(index + 1, dataset.questions.size, question.id)
                answer(agent, question)
            }
        } else {
            emptyList()
        }

        return EvalReport(
            datasetName = dataset.name,
            noteCount = dataset.notes.size,
            questionCount = dataset.questions.size,
            embedderId = embedder.modelId,
            modelName = model?.modelName ?: "none",
            judgeName = judge?.judgeName,
            retrieval = retrieval,
            answers = if (results.isEmpty()) null else scoreAnswers(results),
            results = results,
        )
    }

    private fun scoreRetrieval(
        library: NoteLibrary,
        questions: List<EvalQuestion>,
        mode: RetrievalMode,
        weights: FusionWeights,
        isSweep: Boolean,
    ): RetrievalScores {
        var r1 = 0.0
        var r3 = 0.0
        var r5 = 0.0
        var mrr = 0.0
        questions.forEach { q ->
            val ranked = library.searchNotes(q.question, mode, limit = 10, weights = weights).map { it.chunk.noteId }
            val relevant = q.relevant.toSet()
            fun recallAt(k: Int): Double = ranked.take(k).count { it in relevant }.toDouble() / relevant.size
            r1 += recallAt(1)
            r3 += recallAt(3)
            r5 += recallAt(5)
            val firstHit = ranked.indexOfFirst { it in relevant }
            if (firstHit >= 0) mrr += 1.0 / (firstHit + 1)
        }
        val n = questions.size.coerceAtLeast(1)
        val reportedWeights = if (mode == RetrievalMode.HYBRID) weights else null
        return RetrievalScores(mode, reportedWeights, isSweep, r1 / n, r3 / n, r5 / n, mrr / n)
    }

    private suspend fun answer(agent: AskAgent, question: EvalQuestion): QuestionResult {
        val start = TimeSource.Monotonic.markNow()
        var firstToken: Long? = null
        var answer: Answer? = null
        var error: String? = null
        agent.ask(question.question).collect { event ->
            when (event) {
                is AskEvent.Answering -> if (firstToken == null) firstToken = start.elapsedNow().inWholeMilliseconds
                is AskEvent.Answered -> answer = event.answer
                is AskEvent.Failed -> error = "${event.error.kind}: ${event.error.message}"
                is AskEvent.SearchOnly -> error = "Model unavailable: ${event.availability.status}"
                else -> Unit
            }
        }
        val latency = start.elapsedNow().inWholeMilliseconds
        val final = answer
        if (final == null) {
            return QuestionResult(question, "", emptyList(), emptyList(), false, 0.0, 0, 0, 0, latency, firstToken, error ?: "No answer")
        }
        val lower = final.text.lowercase().replace('’', '\'')
        val coverage = if (question.facts.isEmpty()) 0.0 else
            question.facts.count { alternatives -> alternatives.any { it.lowercase() in lower } }.toDouble() / question.facts.size
        val judge = judge
        val sentences = when {
            final.abstained -> emptyList()
            judge != null -> Grounding.judge(final.text, final.sources, judge)
            else -> Grounding.check(final.text, final.sources).map { Grounding.JudgedSentence(it, null) }
        }
        val checks = sentences.map { it.check }
        val controlVerdict = if (judge == null) null else controlVerdict(judge, question, sentences, final.citedSources.map { it.noteId })
        return QuestionResult(
            question = question,
            answerText = final.text,
            citedNoteIds = final.citedSources.map { it.noteId },
            invalidCitations = final.invalidCitations,
            abstained = final.abstained,
            factCoverage = coverage,
            supportedSentences = checks.count { it.supported },
            contentSentences = checks.size,
            toolCalls = final.toolCalls.size,
            latencyMillis = latency,
            firstTokenMillis = firstToken,
            error = null,
            sentences = sentences,
            controlVerdict = controlVerdict,
            sourceNoteIds = final.sources.map { it.noteId }.distinct(),
        )
    }

    /**
     * Negative control for the judge: the first cited sentence, checked against a note that is
     * neither relevant to the question nor cited. A judge that says "yes" to everything fails it.
     */
    private suspend fun controlVerdict(
        judge: SupportJudge,
        question: EvalQuestion,
        sentences: List<Grounding.JudgedSentence>,
        citedNoteIds: List<String>,
    ): Verdict? {
        val sentence = sentences.firstOrNull { it.check.cited.isNotEmpty() }?.check?.sentence ?: return null
        val unrelated = dataset.notes.firstOrNull { it.id !in question.relevant && it.id !in citedNoteIds } ?: return null
        return judge.judge(CitationParser.stripMarkers(sentence), "${unrelated.title}: ${unrelated.body}")
    }

    companion object {
        /** Semantic weights (lexical fixed at 1.0) scored as extra hybrid rows in every report. */
        val SEMANTIC_WEIGHT_SWEEP: List<Double> = listOf(1.0, 0.75, 0.5, 0.25, 0.1)
    }

    private fun scoreAnswers(results: List<QuestionResult>): AnswerScores {
        val ok = results.filter { it.error == null }
        val answerable = ok.filter { it.question.answerable }
        val unanswerable = ok.filter { !it.question.answerable }
        val answered = ok.filter { !it.abstained }
        val withCitations = answered.filter { it.citedNoteIds.isNotEmpty() }
        val latencies = results.map { it.latencyMillis }.sorted()
        val firstTokens = results.mapNotNull { it.firstTokenMillis }

        fun mean(values: List<Double>): Double = if (values.isEmpty()) 0.0 else values.sum() / values.size

        val verdicts = answered.flatMap { r -> r.sentences.mapNotNull { it.judged } }
        val decided = verdicts.filter { it != Verdict.UNCLEAR }
        val controls = answered.mapNotNull { it.controlVerdict }

        return AnswerScores(
            factCoverage = mean(answerable.map { it.factCoverage }),
            citationPrecision = mean(withCitations.map { r -> r.citedNoteIds.count { it in r.question.relevant }.toDouble() / r.citedNoteIds.size }),
            citationRecall = mean(answerable.map { r -> r.question.relevant.count { it in r.citedNoteIds }.toDouble() / r.question.relevant.size }),
            invalidCitationRate = if (answered.isEmpty()) 0.0 else answered.count { it.invalidCitations.isNotEmpty() }.toDouble() / answered.size,
            groundedSentenceRate = answered.sumOf { it.supportedSentences }.toDouble() / answered.sumOf { it.contentSentences }.coerceAtLeast(1),
            judgedGroundedRate = if (judge == null) null else decided.count { it == Verdict.SUPPORTED }.toDouble() / decided.size.coerceAtLeast(1),
            judgeUnclearSentences = verdicts.count { it == Verdict.UNCLEAR },
            judgeControlRejectRate = controls.takeIf { judge != null }?.let { c -> c.count { it == Verdict.UNSUPPORTED }.toDouble() / c.size.coerceAtLeast(1) },
            judgeControlCount = controls.size,
            abstentionAccuracy = if (unanswerable.isEmpty()) 0.0 else unanswerable.count { it.abstained }.toDouble() / unanswerable.size,
            falseAbstentionRate = if (answerable.isEmpty()) 0.0 else answerable.count { it.abstained }.toDouble() / answerable.size,
            errorCount = results.count { it.error != null },
            meanLatencyMillis = if (latencies.isEmpty()) 0 else latencies.average().roundToLong(),
            p95LatencyMillis = if (latencies.isEmpty()) 0 else latencies[((latencies.size - 1) * 0.95).toInt()],
            meanFirstTokenMillis = if (firstTokens.isEmpty()) null else firstTokens.average().roundToLong(),
        )
    }
}
