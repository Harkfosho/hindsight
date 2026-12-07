package dev.harkirat.hindsight.notes

import app.cash.sqldelight.db.SqlDriver
import dev.harkirat.hindsight.db.HindsightDatabase

/** SQLDelight-backed store. Embeddings are stored as little-endian float32 blobs. */
class SqlNoteStore(driver: SqlDriver) : NoteStore {
    private val database: HindsightDatabase = HindsightDatabase(driver)
    private val queries = database.hindsightQueries

    override fun allNotes(): List<Note> =
        queries.selectAllNotes { id, title, body, createdAt, updatedAt -> Note(id, title, body, createdAt, updatedAt) }
            .executeAsList()

    override fun note(id: String): Note? =
        queries.selectNote(id) { noteId, title, body, createdAt, updatedAt ->
            Note(noteId, title, body, createdAt, updatedAt)
        }.executeAsOneOrNull()

    override fun allChunks(): List<StoredChunk> =
        queries.selectAllChunks { id, noteId, ordinal, text, embedding, embeddingModel ->
            StoredChunk(id, noteId, ordinal.toInt(), text, embedding?.let(EmbeddingCodec::decode), embeddingModel)
        }.executeAsList()

    override fun saveNote(note: Note, chunks: List<StoredChunk>) {
        database.transaction {
            queries.upsertNote(note.id, note.title, note.body, note.createdAt, note.updatedAt)
            writeChunks(note.id, chunks)
        }
    }

    override fun replaceChunks(noteId: String, chunks: List<StoredChunk>) {
        database.transaction { writeChunks(noteId, chunks) }
    }

    override fun deleteNote(id: String) {
        database.transaction {
            queries.deleteChunksForNote(id)
            queries.deleteNote(id)
        }
    }

    private fun writeChunks(noteId: String, chunks: List<StoredChunk>) {
        queries.deleteChunksForNote(noteId)
        chunks.forEach { chunk ->
            queries.insertChunk(
                chunk.id,
                chunk.noteId,
                chunk.ordinal.toLong(),
                chunk.text,
                chunk.embedding?.let(EmbeddingCodec::encode),
                chunk.embeddingModel,
            )
        }
    }
}

/** Encodes float vectors as little-endian IEEE-754 float32 bytes. */
object EmbeddingCodec {
    fun encode(vector: FloatArray): ByteArray {
        val bytes = ByteArray(vector.size * Float.SIZE_BYTES)
        vector.forEachIndexed { index, value ->
            val bits = value.toRawBits()
            val offset = index * Float.SIZE_BYTES
            bytes[offset] = bits.toByte()
            bytes[offset + 1] = (bits ushr 8).toByte()
            bytes[offset + 2] = (bits ushr 16).toByte()
            bytes[offset + 3] = (bits ushr 24).toByte()
        }
        return bytes
    }

    fun decode(bytes: ByteArray): FloatArray {
        require(bytes.size % Float.SIZE_BYTES == 0) { "Embedding blob has ${bytes.size} bytes, not a multiple of 4" }
        return FloatArray(bytes.size / Float.SIZE_BYTES) { index ->
            val offset = index * Float.SIZE_BYTES
            val bits = (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 3].toInt() and 0xFF) shl 24)
            Float.fromBits(bits)
        }
    }
}
