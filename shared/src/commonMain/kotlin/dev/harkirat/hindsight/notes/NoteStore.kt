package dev.harkirat.hindsight.notes

import kotlin.concurrent.Volatile

/**
 * Persistence for notes and their search chunks. [NoteLibrary] serialises all writes; reads may
 * happen on any thread.
 */
interface NoteStore {
    fun allNotes(): List<Note>
    fun note(id: String): Note?
    fun allChunks(): List<StoredChunk>

    /** Saves the note and replaces all of its chunks in one transaction. */
    fun saveNote(note: Note, chunks: List<StoredChunk>)
    fun replaceChunks(noteId: String, chunks: List<StoredChunk>)
    fun deleteNote(id: String)
}

/**
 * In-memory store for tests, previews, UI tests and the eval suite. State is held in immutable
 * maps swapped on write, so a concurrent read always sees a consistent snapshot.
 */
class InMemoryNoteStore : NoteStore {
    @Volatile private var notes: Map<String, Note> = emptyMap()

    @Volatile private var chunksByNote: Map<String, List<StoredChunk>> = emptyMap()

    override fun allNotes(): List<Note> = notes.values.sortedByDescending { it.updatedAt }
    override fun note(id: String): Note? = notes[id]
    override fun allChunks(): List<StoredChunk> = chunksByNote.values.flatten()

    override fun saveNote(note: Note, chunks: List<StoredChunk>) {
        notes = notes + (note.id to note)
        chunksByNote = chunksByNote + (note.id to chunks)
    }

    override fun replaceChunks(noteId: String, chunks: List<StoredChunk>) {
        chunksByNote = chunksByNote + (noteId to chunks)
    }

    override fun deleteNote(id: String) {
        notes = notes - id
        chunksByNote = chunksByNote - id
    }
}
