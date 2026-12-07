package dev.harkirat.hindsight.retrieval

/**
 * Lowercases, splits on anything that is not a letter or digit, drops stop words and applies a
 * light suffix stemmer. Shared by BM25, the hashing embedder and the grounding check so they all
 * agree on what a "term" is.
 */
object Tokenizer {
    fun terms(text: String): List<String> {
        val terms = ArrayList<String>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotEmpty()) {
                val word = current.toString()
                current.clear()
                if (word.length >= MIN_LENGTH || word.first().isDigit()) {
                    if (word !in STOP_WORDS) terms.add(stem(word))
                }
            }
        }
        for (char in text) {
            if (char.isLetterOrDigit()) current.append(char.lowercaseChar()) else if (char != '\'' && char != '’') flush()
        }
        flush()
        return terms
    }

    /** A deliberately small stemmer: enough to match "decided"/"decide" and "moves"/"move". */
    fun stem(word: String): String {
        var w = word
        if (w.endsWith("s") && w.length > 3 && w.endsWith("'s").not()) {
            w = when {
                w.endsWith("ies") && w.length > 4 -> w.dropLast(3) + "y"
                w.endsWith("sses") -> w.dropLast(2)
                w.endsWith("ss") || w.endsWith("us") || w.endsWith("is") -> w
                else -> w.dropLast(1)
            }
        }
        w = when {
            w.endsWith("ing") && w.length > 5 -> undouble(w.dropLast(3))
            w.endsWith("ed") && w.length > 4 -> undouble(w.dropLast(2))
            else -> w
        }
        if (w.endsWith("e") && w.length > 3) w = w.dropLast(1)
        return w
    }

    private fun undouble(w: String): String =
        if (w.length > 2 && w[w.length - 1] == w[w.length - 2] && w.last() !in "lsz") w.dropLast(1) else w

    private const val MIN_LENGTH: Int = 2

    val STOP_WORDS: Set<String> = setOf(
        "a", "about", "after", "all", "also", "am", "an", "and", "any", "are", "as", "at", "be", "been",
        "before", "being", "but", "by", "can", "could", "did", "do", "does", "doing", "for", "from", "had",
        "has", "have", "he", "her", "here", "hers", "him", "his", "how", "i", "if", "in", "into", "is", "it",
        "its", "just", "me", "my", "myself", "no", "nor", "not", "of", "on", "or", "our", "ours", "out", "over",
        "she", "should", "so", "some", "than", "that", "the", "their", "them", "then", "there", "these", "they",
        "this", "those", "to", "too", "up", "us", "very", "was", "we", "were", "what", "when", "where", "which",
        "while", "who", "whom", "why", "will", "with", "would", "you", "your", "yours", "ve", "ll", "re",
        "im", "dont", "didnt", "doesnt", "isnt", "wasnt", "tell", "know", "remind", "anything", "notes", "note",
    )
}
