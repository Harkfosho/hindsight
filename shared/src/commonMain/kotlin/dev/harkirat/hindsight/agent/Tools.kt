package dev.harkirat.hindsight.agent

import dev.harkirat.hindsight.core.Dates
import dev.harkirat.hindsight.notes.NoteLibrary
import dev.harkirat.hindsight.retrieval.RetrievalMode

enum class ToolParameterType { STRING, INTEGER }

data class ToolParameter(val name: String, val summary: String, val type: ToolParameterType)

/**
 * A tool the model can call while answering. Defined and executed in Kotlin; the platform wraps it
 * in its native tool type (a Foundation Models `Tool` on Apple platforms).
 *
 * [invoke] is synchronous and thread-safe: the platform calls it from its own threads.
 * Arguments arrive as strings keyed by parameter name.
 */
interface AgentTool {
    val name: String
    val summary: String
    val parameters: List<ToolParameter>
    fun invoke(arguments: Map<String, String>): String
}

/** Searches the notes and returns new numbered sources the model can cite. */
class SearchNotesTool(
    private val library: NoteLibrary,
    private val tracker: CitationTracker,
    private val limit: Int = 3,
) : AgentTool {
    override val name: String = "searchNotes"
    override val summary: String =
        "Searches the user's notes for passages about a topic. Returns numbered sources you can cite as [n]."
    override val parameters: List<ToolParameter> = listOf(
        ToolParameter("query", "A few keywords describing what to look for.", ToolParameterType.STRING),
    )

    override fun invoke(arguments: Map<String, String>): String {
        val query = arguments["query"].orEmpty().trim()
        if (query.isEmpty()) return "No query given."
        val sources = library.search(query, RetrievalMode.HYBRID, limit).map { hit ->
            tracker.register(hit, library.note(hit.chunk.noteId)?.let { Dates.isoDate(it.createdAt) }.orEmpty())
        }
        tracker.recordToolCall(ToolCallRecord(name, arguments, sources.map { it.number }))
        if (sources.isEmpty()) return "No notes matched \"$query\"."
        return sources.joinToString("\n") { Prompts.formatSource(it) }
    }
}

/** Returns the full text of the note behind a source number, for when a passage is not enough. */
class ReadNoteTool(
    private val library: NoteLibrary,
    private val tracker: CitationTracker,
    private val maxChars: Int = 1_200,
) : AgentTool {
    override val name: String = "readNote"
    override val summary: String =
        "Reads the whole note behind a source number. Use it when a source looks relevant but is cut short."
    override val parameters: List<ToolParameter> = listOf(
        ToolParameter("source", "The source number, e.g. 2.", ToolParameterType.INTEGER),
    )

    override fun invoke(arguments: Map<String, String>): String {
        val number = arguments["source"]?.trim()?.trimStart('[')?.trimEnd(']')?.toIntOrNull()
        val source = number?.let(tracker::source)
        tracker.recordToolCall(ToolCallRecord(name, arguments, listOfNotNull(source?.number)))
        if (source == null) return "There is no source ${arguments["source"]}."
        val note = library.note(source.noteId) ?: return "That note no longer exists."
        return "[${source.number}] ${note.displayTitle} (${Dates.isoDate(note.createdAt)}):\n${note.body.take(maxChars)}"
    }
}
