package dev.harkirat.hindsight.agent

/**
 * Prompt templates. The on-device model has a small context window (about 4K tokens shared by
 * instructions, tool schemas, sources and the answer), so the sources are capped and the
 * instructions are short and literal.
 */
object Prompts {
    val instructions: String = """
        You answer questions about the user's own notes and journal entries.
        Use only the numbered sources you are given or get from the tools. Never use outside knowledge or guess.
        After every sentence that uses a source, cite it with its number in square brackets, like [2].
        If the sources do not answer the question, reply exactly: ${AnswerPolicy.NOT_FOUND}
        Answer in one to three short sentences, speaking to the user as "you".
    """.trimIndent()

    /** A neutral restatement for one retry after a guardrail refusal; the question itself is unchanged. */
    fun neutralReframe(question: String): String = "Summarize what my notes say about this: ${question.trim()}"

    val keywordInstructions: String = """
        You suggest search keywords for a personal notes app.
        Reply with 3 to 6 words related to the question, including other words a note might use for the same thing, separated by commas. No other text.
    """.trimIndent()

    fun keywordRequest(question: String): String = "Question: ${question.trim()}"

    /** Turns "coffee, grinder, beans" into a search query; null when the reply has no usable words. */
    fun parseKeywords(reply: String): String? =
        reply.split(',', '\n', ';')
            .map { it.trim().trim('-', '*', '.', '"').trim() }
            .filter { it.isNotEmpty() && it.length <= MAX_KEYWORD_CHARS }
            .distinct()
            .take(MAX_KEYWORDS)
            .joinToString(" ")
            .ifEmpty { null }

    private const val MAX_KEYWORDS: Int = 6
    private const val MAX_KEYWORD_CHARS: Int = 40

    /** Total characters of source text placed in the prompt. */
    const val SOURCE_BUDGET_CHARS: Int = 2_400

    fun question(question: String, sources: List<Source>): String = buildString {
        append("Sources:\n")
        var used = 0
        for (source in sources) {
            val remaining = SOURCE_BUDGET_CHARS - used
            if (remaining <= 0) break
            val line = formatSource(source, remaining)
            used += line.length
            append(line).append('\n')
        }
        append('\n')
        append("Question: ").append(question.trim())
    }

    fun formatSource(source: Source, maxChars: Int = Int.MAX_VALUE): String {
        val header = "[${source.number}] ${source.noteTitle}" + if (source.noteDate.isNotEmpty()) " (${source.noteDate}): " else ": "
        val body = source.text.replace('\n', ' ')
        val room = (maxChars - header.length).coerceAtLeast(0)
        return header + if (body.length > room) body.take(room).trimEnd() + "…" else body
    }
}
