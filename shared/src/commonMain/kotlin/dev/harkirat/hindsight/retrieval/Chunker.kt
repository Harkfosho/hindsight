package dev.harkirat.hindsight.retrieval

import dev.harkirat.hindsight.notes.Note

/** A passage of a note that is indexed and cited on its own. */
data class Chunk(
    val id: String,
    val noteId: String,
    val ordinal: Int,
    val text: String,
)

/**
 * Splits a note into passages of at most [maxChars] characters. Paragraphs are kept whole when they
 * fit; long paragraphs are split on sentence boundaries; short neighbours are merged. Personal notes
 * are short, so chunks stay small enough that five of them fit the on-device model's context.
 */
class Chunker(private val maxChars: Int = DEFAULT_MAX_CHARS) {
    init {
        require(maxChars >= MIN_MAX_CHARS) { "maxChars must be at least $MIN_MAX_CHARS" }
    }

    fun chunk(note: Note): List<Chunk> {
        val pieces = note.body.split(PARAGRAPH_BREAK)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .flatMap(::splitLongParagraph)

        val passages = ArrayList<String>()
        val current = StringBuilder()
        for (piece in pieces) {
            if (current.isNotEmpty() && current.length + 1 + piece.length > maxChars) {
                passages.add(current.toString())
                current.clear()
            }
            if (current.isNotEmpty()) current.append('\n')
            current.append(piece)
        }
        if (current.isNotEmpty()) passages.add(current.toString())
        if (passages.isEmpty()) passages.add(note.displayTitle)

        return passages.mapIndexed { index, text -> Chunk(id = "${note.id}#$index", noteId = note.id, ordinal = index, text = text) }
    }

    private fun splitLongParagraph(paragraph: String): List<String> {
        if (paragraph.length <= maxChars) return listOf(paragraph)
        val sentences = SENTENCE_END.split(paragraph).map { it.trim() }.filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        val current = StringBuilder()
        for (sentence in sentences.flatMap(::hardWrap)) {
            if (current.isNotEmpty() && current.length + 1 + sentence.length > maxChars) {
                out.add(current.toString())
                current.clear()
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(sentence)
        }
        if (current.isNotEmpty()) out.add(current.toString())
        return out
    }

    /** Last resort for a single "sentence" longer than the limit (e.g. a pasted list without punctuation). */
    private fun hardWrap(sentence: String): List<String> =
        if (sentence.length <= maxChars) listOf(sentence) else sentence.chunked(maxChars)

    companion object {
        const val DEFAULT_MAX_CHARS: Int = 600
        private const val MIN_MAX_CHARS: Int = 40
        private val PARAGRAPH_BREAK = Regex("\\n\\s*\\n")
        private val SENTENCE_END = Regex("(?<=[.!?])\\s+")
    }
}
