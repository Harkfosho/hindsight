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

        var attemptSources = sources
        var retried = false
        while (true) {
            val outcome = runModel(trimmed, attemptSources, tracker) { emit(it) }
            if (outcome is Outcome.Done) return@flow
            val error = (outcome as Outcome.Error).error
            if (error.kind == ModelErrorKind.CONTEXT_WINDOW_EXCEEDED && !retried && attemptSources.size > config.reducedSourceLimit) {
                retried = true
                attemptSources = attemptSources.take(config.reducedSourceLimit)
                continue
            }
            emit(AskEvent.Failed(error, sources))
            return@flow
        }
    }.flowOn(Dispatchers.Default)

    private sealed interface Outcome {
        data object Done : Outcome
        data class Error(val error: ModelError) : Outcome
    }

    private suspend fun runModel(
        question: String,
        sources: List<Source>,
        tracker: CitationTracker,
        emit: suspend (AskEvent) -> Unit,
    ): Outcome {
        val tools = listOf(SearchNotesTool(library, tracker), ReadNoteTool(library, tracker))
        val session = model.openSession(Prompts.instructions, tools)
        var outcome: Outcome = Outcome.Error(ModelError(ModelErrorKind.OTHER, "The model stopped without an answer."))
        session.responses(Prompts.question(question, sources)).collect { event ->
            when (event) {
                is ModelEvent.Partial -> emit(AskEvent.Answering(event.text, tracker.segments(event.text, isPartial = true)))
                is ModelEvent.Complete -> {
                    emit(AskEvent.Answered(tracker.finish(event.text.trim())))
                    outcome = Outcome.Done
                }
                is ModelEvent.Failure -> outcome = Outcome.Error(event.error)
            }
        }
        return outcome
    }

    private fun noteDate(noteId: String): String = library.note(noteId)?.let { Dates.isoDate(it.createdAt) }.orEmpty()
}
