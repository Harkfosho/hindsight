package dev.harkirat.hindsight.agent

import dev.harkirat.hindsight.retrieval.SearchHit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** A numbered passage the model was shown. Numbers are what the model cites, e.g. "[2]". */
data class Source(
    val number: Int,
    val noteId: String,
    val noteTitle: String,
    val chunkId: String,
    val text: String,
    val noteDate: String,
)

/** A piece of rendered answer text: plain text, or a tappable citation of a note. */
sealed interface AnswerSegment {
    data class Text(val text: String) : AnswerSegment
    data class Citation(val number: Int, val noteId: String, val noteTitle: String) : AnswerSegment
}

/** One model call the agent made a tool call for, kept for debugging and the eval report. */
data class ToolCallRecord(val tool: String, val arguments: Map<String, String>, val sourceNumbers: List<Int>)

/** The final, citation-checked answer. */
data class Answer(
    /** Raw model text, including citation markers. */
    val text: String,
    val segments: List<AnswerSegment>,
    /** Every source the model saw (prefetched and tool results), in number order. */
    val sources: List<Source>,
    /** Sources the answer actually cites, one per note, in order of first citation. */
    val citedSources: List<Source>,
    /** Numbers the model cited that do not exist: hallucinated citations, dropped from [segments]. */
    val invalidCitations: List<Int>,
    val abstained: Boolean,
    val toolCalls: List<ToolCallRecord>,
)

/**
 * Assigns stable numbers to passages and resolves "[n]" markers back to notes.
 *
 * Tools run on whatever thread the platform model calls them from, so all state lives in one
 * immutable value swapped atomically with [MutableStateFlow.update].
 */
class CitationTracker {
    private data class State(val sources: List<Source> = emptyList(), val toolCalls: List<ToolCallRecord> = emptyList())

    private val state = MutableStateFlow(State())

    val sources: List<Source> get() = state.value.sources
    val toolCalls: List<ToolCallRecord> get() = state.value.toolCalls

    fun source(number: Int): Source? = state.value.sources.firstOrNull { it.number == number }

    /** Registers a hit, returning its source (an existing number when the same chunk was seen before). */
    fun register(hit: SearchHit, noteDate: String): Source {
        var result: Source? = null
        state.update { current ->
            val existing = current.sources.firstOrNull { it.chunkId == hit.chunk.id }
            if (existing != null) {
                result = existing
                current
            } else {
                val source = Source(
                    number = current.sources.size + 1,
                    noteId = hit.chunk.noteId,
                    noteTitle = hit.noteTitle,
                    chunkId = hit.chunk.id,
                    text = hit.chunk.text,
                    noteDate = noteDate,
                )
                result = source
                current.copy(sources = current.sources + source)
            }
        }
        return checkNotNull(result)
    }

    fun recordToolCall(record: ToolCallRecord) {
        state.update { it.copy(toolCalls = it.toolCalls + record) }
    }

    /** Renders (possibly partial) text into segments, hiding a half-written trailing marker like "[1". */
    fun segments(text: String, isPartial: Boolean): List<AnswerSegment> =
        CitationParser.segments(if (isPartial) CitationParser.trimPartialMarker(text) else text, sources)

    fun finish(text: String): Answer {
        val sources = this.sources
        val cited = CitationParser.citedNumbers(text)
        val valid = cited.mapNotNull { number -> sources.firstOrNull { it.number == number } }
        return Answer(
            text = text,
            segments = CitationParser.segments(text, sources),
            sources = sources,
            citedSources = valid.distinctBy { it.noteId },
            invalidCitations = cited.filter { number -> sources.none { it.number == number } }.distinct(),
            abstained = AnswerPolicy.isAbstention(text),
            toolCalls = toolCalls,
        )
    }
}

object CitationParser {
    private val MARKER = Regex("""\s?\[(\d+(?:\s*,\s*\d+)*)]""")
    private val PARTIAL_MARKER = Regex("""\s?\[[\d,\s]*$""")

    /** Cited numbers in order of appearance, including repeats. */
    fun citedNumbers(text: String): List<Int> =
        MARKER.findAll(text).flatMap { match -> match.groupValues[1].split(',').map { it.trim().toInt() } }.toList()

    fun trimPartialMarker(text: String): String = PARTIAL_MARKER.replace(text, "")

    /** Splits text on markers. Unknown numbers are dropped; adjacent citations of one note collapse. */
    fun segments(text: String, sources: List<Source>): List<AnswerSegment> {
        val out = ArrayList<AnswerSegment>()
        var cursor = 0
        for (match in MARKER.findAll(text)) {
            if (match.range.first > cursor) out.add(AnswerSegment.Text(text.substring(cursor, match.range.first)))
            val numbers = match.groupValues[1].split(',').map { it.trim().toInt() }
            for (number in numbers) {
                val source = sources.firstOrNull { it.number == number } ?: continue
                val previous = out.lastOrNull()
                if (previous is AnswerSegment.Citation && previous.noteId == source.noteId) continue
                out.add(AnswerSegment.Citation(number, source.noteId, source.noteTitle))
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) out.add(AnswerSegment.Text(text.substring(cursor)))
        return mergeText(out)
    }

    /** Strips markers for plain-text uses (accessibility labels, grounding checks). */
    fun stripMarkers(text: String): String = MARKER.replace(text, "")

    private fun mergeText(segments: List<AnswerSegment>): List<AnswerSegment> {
        val out = ArrayList<AnswerSegment>()
        for (segment in segments) {
            val last = out.lastOrNull()
            if (segment is AnswerSegment.Text && last is AnswerSegment.Text) {
                out[out.lastIndex] = AnswerSegment.Text(last.text + segment.text)
            } else {
                out.add(segment)
            }
        }
        return out
    }
}

object AnswerPolicy {
    /** The sentence the instructions ask the model to use when the notes do not contain the answer. */
    const val NOT_FOUND: String = "I couldn't find that in your notes."
    const val NO_NOTES: String = "You don't have any notes to search yet."

    private val ABSTENTION_PHRASES = listOf(
        "couldn't find", "could not find", "can't find", "cannot find", "couldnt find",
        "no information", "not mentioned", "don't have any", "do not have any", "no notes",
        "doesn't mention", "does not mention", "don't mention", "do not mention",
    )

    fun isAbstention(text: String): Boolean {
        val normalized = text.lowercase().replace('’', '\'')
        return ABSTENTION_PHRASES.any { it in normalized }
    }
}
