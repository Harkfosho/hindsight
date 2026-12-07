package dev.harkirat.hindsight.eval

import dev.harkirat.hindsight.agent.CitationParser
import dev.harkirat.hindsight.agent.Source
import dev.harkirat.hindsight.retrieval.Tokenizer

/**
 * A lexical grounding check: is each sentence of the answer supported by the passages it cites?
 *
 * A sentence counts as supported when it has at least one valid citation and at least
 * [threshold] of its content terms (stemmed, stop words removed) appear in the cited passages.
 * It is a cheap, deterministic proxy, not an entailment model: it catches invented facts and
 * wrong citations, but a paraphrase with new words can be marked unsupported. The README says so.
 */
object Grounding {
    private val SENTENCE_BREAK = Regex("""(?<=[.!?])\s+(?!\[)""")

    data class SentenceCheck(val sentence: String, val cited: List<Int>, val support: Double, val supported: Boolean)

    fun check(answer: String, sources: List<Source>, threshold: Double = 0.5): List<SentenceCheck> =
        answer.split(SENTENCE_BREAK).map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { sentence ->
            val terms = Tokenizer.terms(CitationParser.stripMarkers(sentence)).toSet()
            if (terms.isEmpty()) return@mapNotNull null
            val cited = CitationParser.citedNumbers(sentence).distinct()
            val citedText = cited.mapNotNull { n -> sources.firstOrNull { it.number == n } }
                .joinToString(" ") { "${it.noteTitle} ${it.text}" }
            val sourceTerms = Tokenizer.terms(citedText).toSet()
            val support = if (sourceTerms.isEmpty()) 0.0 else terms.count { it in sourceTerms }.toDouble() / terms.size
            SentenceCheck(sentence, cited, support, cited.isNotEmpty() && support >= threshold)
        }
}
