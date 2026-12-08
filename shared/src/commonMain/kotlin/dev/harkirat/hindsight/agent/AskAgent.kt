package dev.harkirat.hindsight.agent

import dev.harkirat.hindsight.core.Dates
import dev.harkirat.hindsight.model.AnswerModel
import dev.harkirat.hindsight.model.ModelAvailability
import dev.harkirat.hindsight.model.ModelError
import dev.harkirat.hindsight.model.ModelErrorKind
import dev.harkirat.hindsight.model.ModelEvent
import dev.harkirat.hindsight.model.responses
import dev.harkirat.hindsight.notes.NoteLibrary
import dev.harkirat.hindsight.retrieval.RetrievalMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** What happens while a question is answered, in order. */
sealed interface AskEvent {
    data object Searching : AskEvent
    data class SourcesFound(val sources: List<Source>) : AskEvent

    /** A streamed snapshot of the answer so far. */
    data class Answering(val text: String, val segments: List<AnswerSegment>) : AskEvent
    data class Answered(val answer: Answer) : AskEvent

    /** The model is unavailable: the UI shows the search results without a generated answer. */
    data class SearchOnly(val availability: ModelAvailability, val sources: List<Source>) : AskEvent
    data class Failed(val error: ModelError, val sources: List<Source>) : AskEvent
}

data class AskConfig(
    /** Passages prefetched into the prompt before the model runs. */
    val sourceLimit: Int = 5,
    /** Passages used on the retry after the context window overflows. */
    val reducedSourceLimit: Int = 2,
    val retrievalMode: RetrievalMode = RetrievalMode.HYBRID,
    /**
     * When the model abstains, ask it for related keywords, search with them and answer once more.
     * The on-device model does not call searchNotes by itself, so this is what closes paraphrase
     * gaps such as "espresso" vs a note that only says "grinder".
     */
    val rewriteOnAbstain: Boolean = true,
    /** When Apple's guardrails refuse a question, try once more with a neutral "summarize" framing. */
    val rephraseOnGuardrail: Boolean = true,
)

/**
 * The agent loop: retrieve, prompt, stream, let the model call tools, then check citations.
 *
 * Retrieval runs *before* the model so a small on-device model always starts with evidence; the
 * tools let it search again or read a whole note. The platform model drives tool calls natively,
 * but every tool executes here, so the [CitationTracker] sees every passage the model was shown.
 */
class AskAgent(
    private val library: NoteLibrary,
    private val model: AnswerModel,
    private val config: AskConfig = AskConfig(),
) {
    fun ask(question: String): Flow<AskEvent> = flow {
        val trimmed = question.trim()
        emit(AskEvent.Searching)
        val tracker = CitationTracker()
        val hits = library.search(trimmed, config.retrievalMode, config.sourceLimit)
        hits.forEach { hit -> tracker.register(hit, noteDate(hit.chunk.noteId)) }
        val sources = tracker.sources
        emit(AskEvent.SourcesFound(sources))

        if (sources.isEmpty()) {
            val text = if (library.notes.value.isEmpty()) AnswerPolicy.NO_NOTES else AnswerPolicy.NOT_FOUND
            emit(AskEvent.Answered(tracker.finish(text)))
            return@flow
        }

        val availability = model.availability()
        if (!availability.isAvailable) {
            emit(AskEvent.SearchOnly(availability, sources))
            return@flow
        }

        val initial = answerWithSources(trimmed, sources, tracker, holdAbstention = config.rewriteOnAbstain) { emit(it) }
        val first = if (initial is Outcome.Error && initial.error.kind == ModelErrorKind.GUARDRAIL_VIOLATION && config.rephraseOnGuardrail) {
            answerWithSources(Prompts.neutralReframe(trimmed), sources, tracker, holdAbstention = config.rewriteOnAbstain) { emit(it) }
        } else {
            initial
        }
        val final = if (first is Outcome.Done && first.answer.abstained && config.rewriteOnAbstain) {
            // Rebuild the kept abstention so its sources and tool calls include the rewrite attempt.
            rewriteAndRetry(trimmed, tracker) { emit(it) } ?: Outcome.Done(tracker.finish(first.answer.text))
        } else {
            first
        }
        when (final) {
            is Outcome.Done -> emit(AskEvent.Answered(final.answer))
            is Outcome.Error -> emit(AskEvent.Failed(final.error, sources))
        }
    }.flowOn(Dispatchers.Default)

    private sealed interface Outcome {
        data class Done(val answer: Answer) : Outcome
        data class Error(val error: ModelError) : Outcome
    }

    /** Runs the model on [sources], retrying once with fewer sources if the context window overflows. */
    private suspend fun answerWithSources(
        question: String,
        sources: List<Source>,
        tracker: CitationTracker,
        holdAbstention: Boolean,
        emit: suspend (AskEvent) -> Unit,
    ): Outcome {
        var attemptSources = sources
        var retried = false
        while (true) {
            val outcome = runModel(question, attemptSources, tracker, holdAbstention, emit)
            if (outcome is Outcome.Error && outcome.error.kind == ModelErrorKind.CONTEXT_WINDOW_EXCEEDED &&
                !retried && attemptSources.size > config.reducedSourceLimit
            ) {
                retried = true
                attemptSources = attemptSources.take(config.reducedSourceLimit)
                continue
            }
            return outcome
        }
    }

    /**
     * Second chance after an abstention: related keywords from the model, a search with them, and
     * one more answer over the passages that search adds. Returns null (keep the abstention) when
     * there are no keywords, no new passages, or the second attempt fails.
     */
    private suspend fun rewriteAndRetry(
        question: String,
        tracker: CitationTracker,
        emit: suspend (AskEvent) -> Unit,
    ): Outcome.Done? {
        val keywords = relatedKeywords(question) ?: return null
        val known = tracker.sources.size
        val fresh = library.search(keywords, config.retrievalMode, config.sourceLimit)
            .map { hit -> tracker.register(hit, noteDate(hit.chunk.noteId)) }
            .filter { it.number > known }
        tracker.recordToolCall(ToolCallRecord(REWRITE_TOOL, mapOf("query" to keywords), fresh.map { it.number }))
        if (fresh.isEmpty()) return null
        emit(AskEvent.Searching)
        emit(AskEvent.SourcesFound(tracker.sources))
        return answerWithSources(question, fresh, tracker, holdAbstention = false, emit) as? Outcome.Done
    }

    private suspend fun relatedKeywords(question: String): String? {
        val session = model.openSession(Prompts.keywordInstructions, emptyList())
        var text: String? = null
        session.responses(Prompts.keywordRequest(question)).collect { event ->
            if (event is ModelEvent.Complete) text = event.text
        }
        // A model that can't suggest keywords (or declines) answers like an abstention: not a query.
        return text?.takeUnless(AnswerPolicy::isAbstention)?.let(Prompts::parseKeywords)
    }

    private suspend fun runModel(
        question: String,
        sources: List<Source>,
        tracker: CitationTracker,
        holdAbstention: Boolean,
        emit: suspend (AskEvent) -> Unit,
    ): Outcome {
        val tools = listOf(SearchNotesTool(library, tracker), ReadNoteTool(library, tracker))
        val session = model.openSession(Prompts.instructions, tools)
        var outcome: Outcome = Outcome.Error(ModelError(ModelErrorKind.OTHER, "The model stopped without an answer."))
        session.responses(Prompts.question(question, sources)).collect { event ->
            when (event) {
                is ModelEvent.Partial -> {
                    // Don't flash "I couldn't find that" when a rewrite retry may replace it.
                    val mayBeAbstaining = holdAbstention && AnswerPolicy.NOT_FOUND.startsWith(event.text.trim())
                    if (!mayBeAbstaining) emit(AskEvent.Answering(event.text, tracker.segments(event.text, isPartial = true)))
                }
                is ModelEvent.Complete -> outcome = Outcome.Done(tracker.finish(event.text.trim()))
                is ModelEvent.Failure -> outcome = Outcome.Error(event.error)
            }
        }
        return outcome
    }

    private fun noteDate(noteId: String): String = library.note(noteId)?.let { Dates.isoDate(it.createdAt) }.orEmpty()

    companion object {
        /** Tool-call record name for the agent's own keyword-rewrite search. */
        const val REWRITE_TOOL: String = "rewriteSearch"
    }
}
