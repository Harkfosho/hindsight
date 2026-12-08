package dev.harkirat.hindsight.ui

import dev.harkirat.hindsight.agent.AnswerSegment
import dev.harkirat.hindsight.agent.AskAgent
import dev.harkirat.hindsight.agent.AskEvent
import dev.harkirat.hindsight.agent.Source
import dev.harkirat.hindsight.model.AnswerModel
import dev.harkirat.hindsight.model.ModelAvailability
import dev.harkirat.hindsight.model.ModelError
import dev.harkirat.hindsight.model.ModelErrorKind
import dev.harkirat.hindsight.notes.Note
import dev.harkirat.hindsight.notes.NoteLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/*
 * Shared, platform-neutral screen state. Each controller exposes one StateFlow the native UI renders
 * (SwiftUI today, Compose later) and plain methods for user intents. No platform types leak in.
 */

data class NoteRow(val id: String, val title: String, val preview: String, val updatedAt: Long)

data class NotesListState(
    val isLoaded: Boolean = false,
    val query: String = "",
    val rows: List<NoteRow> = emptyList(),
    val totalCount: Int = 0,
) {
    val isEmpty: Boolean get() = isLoaded && totalCount == 0
    val hasNoMatches: Boolean get() = isLoaded && totalCount > 0 && rows.isEmpty()
}

class NotesListController(private val library: NoteLibrary, private val scope: CoroutineScope) {
    private val query = MutableStateFlow("")

    val state: StateFlow<NotesListState> = combine(library.notes, library.isLoaded, query) { notes, loaded, q ->
        NotesListState(isLoaded = loaded, query = q, rows = filter(notes, q), totalCount = notes.size)
    }.stateIn(scope, SharingStarted.Eagerly, NotesListState())

    fun setQuery(value: String) {
        query.value = value
    }

    fun delete(id: String) {
        scope.launch { library.delete(id) }
    }

    /** A plain title/body filter for the list; asking questions goes through retrieval instead. */
    private fun filter(notes: List<Note>, q: String): List<NoteRow> {
        val needle = q.trim()
        return notes.filter { needle.isEmpty() || it.title.contains(needle, true) || it.body.contains(needle, true) }
            .map { NoteRow(it.id, it.displayTitle, it.preview, it.updatedAt) }
    }
}

/** Editor state for one note. Pure logic; saving goes through [NoteLibrary.save]. */
data class NoteDraft(
    val noteId: String?,
    val title: String,
    val body: String,
    private val originalTitle: String,
    private val originalBody: String,
) {
    val isNew: Boolean get() = noteId == null
    val isDirty: Boolean get() = title != originalTitle || body != originalBody
    val canSave: Boolean get() = isDirty && (title.isNotBlank() || body.isNotBlank())

    fun withTitle(value: String): NoteDraft = copy(title = value)
    fun withBody(value: String): NoteDraft = copy(body = value)

    companion object {
        fun from(note: Note?): NoteDraft = NoteDraft(
            noteId = note?.id,
            title = note?.title.orEmpty(),
            body = note?.body.orEmpty(),
            originalTitle = note?.title.orEmpty(),
            originalBody = note?.body.orEmpty(),
        )
    }
}

enum class AskPhase { IDLE, SEARCHING, ANSWERING, ANSWERED, SEARCH_ONLY, FAILED }

data class AskState(
    val question: String = "",
    val phase: AskPhase = AskPhase.IDLE,
    val segments: List<AnswerSegment> = emptyList(),
    /** Every passage retrieved for the question (shown as results in search-only mode). */
    val sources: List<Source> = emptyList(),
    /** One source per cited note, for the "Sources" list under the answer. */
    val citedSources: List<Source> = emptyList(),
    val abstained: Boolean = false,
    val availability: ModelAvailability? = null,
    val errorMessage: String? = null,
    /** Why the answer failed, so the UI can tell a guardrail refusal from a model error. */
    val errorKind: ModelErrorKind? = null,
) {
    val isBusy: Boolean get() = phase == AskPhase.SEARCHING || phase == AskPhase.ANSWERING
}

class AskController(
    private val agent: AskAgent,
    private val model: AnswerModel,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(AskState())
    private var job: Job? = null

    val state: StateFlow<AskState> = mutableState.asStateFlow()

    /** Checked when the Ask screen appears, so it can explain up front that answers are unavailable. */
    fun modelAvailability(): ModelAvailability = model.availability()

    fun submit(question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return
        job?.cancel()
        mutableState.value = AskState(question = trimmed, phase = AskPhase.SEARCHING)
        job = scope.launch {
            agent.ask(trimmed).collect { event -> mutableState.update { reduce(it, event) } }
        }
    }

    fun cancel() {
        job?.cancel()
        mutableState.update { if (it.isBusy) it.copy(phase = AskPhase.IDLE) else it }
    }

    fun reset() {
        job?.cancel()
        mutableState.value = AskState()
    }

    companion object {
        const val GUARDRAIL_MESSAGE: String =
            "Apple's on-device model declined to answer this one. Try rephrasing the question."

        /** User-facing text for a failed answer. */
        fun message(error: ModelError): String = when (error.kind) {
            ModelErrorKind.GUARDRAIL_VIOLATION -> GUARDRAIL_MESSAGE
            else -> error.message
        }

        fun reduce(state: AskState, event: AskEvent): AskState = when (event) {
            AskEvent.Searching -> state.copy(phase = AskPhase.SEARCHING)
            is AskEvent.SourcesFound -> state.copy(sources = event.sources)
            is AskEvent.Answering -> state.copy(phase = AskPhase.ANSWERING, segments = event.segments)
            is AskEvent.Answered -> state.copy(
                phase = AskPhase.ANSWERED,
                segments = event.answer.segments,
                sources = event.answer.sources,
                citedSources = event.answer.citedSources,
                abstained = event.answer.abstained,
            )
            is AskEvent.SearchOnly -> state.copy(
                phase = AskPhase.SEARCH_ONLY,
                sources = event.sources.distinctBy { it.noteId },
                availability = event.availability,
            )
            is AskEvent.Failed -> state.copy(
                phase = AskPhase.FAILED,
                sources = event.sources.distinctBy { it.noteId },
                errorMessage = message(event.error),
                errorKind = event.error.kind,
            )
        }
    }
}
