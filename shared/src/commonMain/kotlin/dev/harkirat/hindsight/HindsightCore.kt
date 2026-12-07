package dev.harkirat.hindsight

import dev.harkirat.hindsight.agent.AskAgent
import dev.harkirat.hindsight.agent.AskConfig
import dev.harkirat.hindsight.core.Clock
import dev.harkirat.hindsight.core.IdGenerator
import dev.harkirat.hindsight.core.SystemClock
import dev.harkirat.hindsight.core.UuidGenerator
import dev.harkirat.hindsight.model.AnswerModel
import dev.harkirat.hindsight.notes.Note
import dev.harkirat.hindsight.notes.NoteLibrary
import dev.harkirat.hindsight.notes.NoteStore
import dev.harkirat.hindsight.retrieval.EmbeddingProvider
import dev.harkirat.hindsight.ui.AskController
import dev.harkirat.hindsight.ui.NoteDraft
import dev.harkirat.hindsight.ui.NotesListController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * The composition root for the shared core. A platform builds one with its own store, embedding
 * provider and model, then hands its controllers to the native UI.
 */
class HindsightCore(
    store: NoteStore,
    embedder: EmbeddingProvider,
    val model: AnswerModel,
    clock: Clock = SystemClock,
    ids: IdGenerator = UuidGenerator,
    askConfig: AskConfig = AskConfig(),
) {
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val library: NoteLibrary = NoteLibrary(store, embedder, clock, ids)
    val agent: AskAgent = AskAgent(library, model, askConfig)
    val notesList: NotesListController = NotesListController(library, scope)
    val ask: AskController = AskController(agent, model, scope)

    suspend fun load() {
        library.load()
    }

    fun note(id: String): Note? = library.note(id)

    fun draft(noteId: String?): NoteDraft = NoteDraft.from(noteId?.let(library::note))

    /** Saves a draft; returns the saved note id. */
    suspend fun save(draft: NoteDraft): String = library.save(draft.noteId, draft.title, draft.body).id

    suspend fun delete(noteId: String) {
        library.delete(noteId)
    }

    suspend fun addSampleNotes() {
        library.import(SampleNotes.all)
    }

    fun close() {
        scope.cancel()
    }
}
