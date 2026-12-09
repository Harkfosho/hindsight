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

    /** A lexical check plus, when a judge ran, its verdict. [judged] is null when no judge was asked. */
    data class JudgedSentence(val check: SentenceCheck, val judged: Verdict?)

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

    /**
     * Runs [check], then asks [judge] about every sentence that cites at least one known source.
     * Sentences without a valid citation are unsupported by definition and never sent to the judge.
     */
    suspend fun judge(answer: String, sources: List<Source>, judge: SupportJudge): List<JudgedSentence> =
        check(answer, sources).map { check ->
            val evidence = check.cited.mapNotNull { n -> sources.firstOrNull { it.number == n } }
            val verdict = if (evidence.isEmpty()) {
                Verdict.UNSUPPORTED
            } else {
                judge.judge(
                    statement = CitationParser.stripMarkers(check.sentence),
                    evidence = evidence.joinToString("\n") { "${it.noteTitle}: ${it.text}" },
                )
            }
            JudgedSentence(check, verdict)
        }
}
