package dev.harkirat.hindsight.notes

import dev.harkirat.hindsight.core.Clock
import dev.harkirat.hindsight.core.IdGenerator
import dev.harkirat.hindsight.retrieval.Chunk
import dev.harkirat.hindsight.retrieval.Chunker
import dev.harkirat.hindsight.retrieval.EmbeddingProvider
import dev.harkirat.hindsight.retrieval.FusionWeights
import dev.harkirat.hindsight.retrieval.IndexedChunk
import dev.harkirat.hindsight.retrieval.RetrievalMode
import dev.harkirat.hindsight.retrieval.SearchHit
import dev.harkirat.hindsight.retrieval.SearchIndex
import dev.harkirat.hindsight.retrieval.Tokenizer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The notes domain: CRUD, chunking, embedding and the in-memory search snapshot.
 *
 * Writes are serialised by a mutex and run on [ioDispatcher]. Search reads an immutable
 * [SearchIndex] snapshot from a StateFlow, so it never blocks on (or races with) a write.
 */
class NoteLibrary(
    private val store: NoteStore,
    private val embedder: EmbeddingProvider,
    private val clock: Clock,
    private val ids: IdGenerator,
    private val chunker: Chunker = Chunker(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val writeLock = Mutex()
    private val notesState = MutableStateFlow<List<Note>>(emptyList())
    private val indexState = MutableStateFlow(SearchIndex.EMPTY)
    private val loadedState = MutableStateFlow(false)

    /** All notes, most recently updated first. */
    val notes: StateFlow<List<Note>> = notesState.asStateFlow()

    /** True after [load] has read the store at least once. */
    val isLoaded: StateFlow<Boolean> = loadedState.asStateFlow()

    val embeddingModelId: String get() = embedder.modelId

    /**
     * Reads the store and rebuilds the search snapshot. Chunks embedded by a different model (or
     * not at all, while a model is now available) are re-embedded and written back.
     */
    suspend fun load(): Unit = withContext(ioDispatcher) {
        writeLock.withLock {
            val notes = store.allNotes()
            val stored = store.allChunks().groupBy { it.noteId }
            notes.forEach { note ->
                val chunks = stored[note.id].orEmpty()
                if (chunks.isEmpty() || chunks.any { needsEmbedding(it) }) {
                    store.replaceChunks(note.id, buildChunks(note))
                }
            }
            publish(notes)
            loadedState.value = true
        }
    }

    fun note(id: String): Note? = notesState.value.firstOrNull { it.id == id } ?: store.note(id)

    /** Creates a note (when [id] is null or unknown) or updates an existing one. Returns the saved note. */
    suspend fun save(id: String?, title: String, body: String): Note = withContext(ioDispatcher) {
        writeLock.withLock {
            val now = clock.nowEpochMillis()
            val existing = id?.let { store.note(it) }
            val note = Note(
                id = existing?.id ?: id ?: ids.newId(),
                title = title.trim(),
                body = body.trim(),
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            )
            store.saveNote(note, buildChunks(note))
            publish(store.allNotes())
            note
        }
    }

    /** Inserts notes with fixed ids and timestamps (sample data, eval datasets, imports). */
    suspend fun import(notes: List<Note>): Unit = withContext(ioDispatcher) {
        writeLock.withLock {
            notes.forEach { store.saveNote(it, buildChunks(it)) }
            publish(store.allNotes())
            loadedState.value = true
        }
    }

    suspend fun delete(id: String): Unit = withContext(ioDispatcher) {
        writeLock.withLock {
            store.deleteNote(id)
            publish(store.allNotes())
        }
    }

    /** Chunk-level search. Thread-safe and non-suspending: it reads the current snapshot. */
    fun search(
        query: String,
        mode: RetrievalMode = RetrievalMode.HYBRID,
        limit: Int = DEFAULT_LIMIT,
        weights: FusionWeights = FusionWeights.DEFAULT,
    ): List<SearchHit> {
        val index = indexState.value
        return index.search(query, queryEmbedding(query, mode, index), mode, limit, weights)
    }

    /** Note-level search (best chunk per note). */
    fun searchNotes(
        query: String,
        mode: RetrievalMode = RetrievalMode.HYBRID,
        limit: Int = DEFAULT_LIMIT,
        weights: FusionWeights = FusionWeights.DEFAULT,
    ): List<SearchHit> {
        val index = indexState.value
        return index.searchNotes(query, queryEmbedding(query, mode, index), mode, limit, weights)
    }

    private fun queryEmbedding(query: String, mode: RetrievalMode, index: SearchIndex): FloatArray? =
        if (mode == RetrievalMode.LEXICAL || !index.hasEmbeddings) null else embedder.embed(query)

    private fun needsEmbedding(chunk: StoredChunk): Boolean =
        chunk.embeddingModel != embedder.modelId

    private fun buildChunks(note: Note): List<StoredChunk> =
        chunker.chunk(note).map { chunk ->
            StoredChunk(
                id = chunk.id,
                noteId = chunk.noteId,
                ordinal = chunk.ordinal,
                text = chunk.text,
                embedding = embedder.embed(embeddingText(note, chunk)),
                embeddingModel = embedder.modelId,
            )
        }

    private fun publish(notes: List<Note>) {
        val titles = notes.associate { it.id to it.displayTitle }
        val indexed = store.allChunks()
            .filter { it.noteId in titles }
            .sortedWith(compareBy<StoredChunk> { it.noteId }.thenBy { it.ordinal })
            .map { stored ->
                val title = titles.getValue(stored.noteId)
                IndexedChunk(
                    chunk = Chunk(stored.id, stored.noteId, stored.ordinal, stored.text),
                    noteTitle = title,
                    terms = Tokenizer.terms("$title\n${stored.text}"),
                    embedding = stored.embedding,
                )
            }
        indexState.value = SearchIndex(indexed)
        notesState.value = notes
    }

    companion object {
        const val DEFAULT_LIMIT: Int = 5

        /** The title gives each passage context ("Moving" + "We chose the smaller place"). */
        fun embeddingText(note: Note, chunk: Chunk): String = "${note.displayTitle}\n${chunk.text}"
    }
}
