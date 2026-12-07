package dev.harkirat.hindsight.notes

/** A note or journal entry written by the user. Times are epoch milliseconds. */
data class Note(
    val id: String,
    val title: String,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
) {
    /** The title shown in lists: the explicit title, else the first non-blank body line. */
    val displayTitle: String
        get() = title.trim().ifEmpty {
            body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }?.take(MAX_DERIVED_TITLE) ?: UNTITLED
        }

    /** A one-line preview of the body for list rows. */
    val preview: String
        get() = body.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString(" ").take(MAX_PREVIEW)

    companion object {
        const val UNTITLED: String = "Untitled"
        private const val MAX_DERIVED_TITLE: Int = 60
        private const val MAX_PREVIEW: Int = 140
    }
}

/** A chunk persisted with its (optional) embedding and the id of the model that produced it. */
class StoredChunk(
    val id: String,
    val noteId: String,
    val ordinal: Int,
    val text: String,
    val embedding: FloatArray?,
    val embeddingModel: String?,
)
