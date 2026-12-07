package dev.harkirat.hindsight.model

import dev.harkirat.hindsight.agent.AgentTool
import dev.harkirat.hindsight.agent.AnswerPolicy
import dev.harkirat.hindsight.retrieval.Tokenizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A deterministic, non-neural [AnswerModel]: it quotes the source sentences that best overlap the
 * question and cites them, or abstains. It is the baseline the eval suite runs in CI, the model the
 * UI tests drive, and a reference point for the real model's numbers. It does not call tools.
 *
 * @param tokenDelayMillis delay between streamed words (0 in tests and evals; small in UI tests so
 *   streaming is visible).
 */
class ExtractiveModel(
    private val tokenDelayMillis: Long = 0,
    private val minCoverage: Double = 0.5,
    private val availability: ModelAvailability = ModelAvailability.AVAILABLE,
) : AnswerModel {
    override val modelName: String = "extractive-baseline"

    override fun availability(): ModelAvailability = availability

    override fun openSession(instructions: String, tools: List<AgentTool>): AnswerSession = Session()

    private inner class Session : AnswerSession {
        override fun streamResponse(prompt: String, observer: ResponseObserver): CancellationHandle {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            scope.launch {
                val answer = answer(prompt)
                val words = answer.split(' ')
                val built = StringBuilder()
                words.forEachIndexed { index, word ->
                    if (index > 0) built.append(' ')
                    built.append(word)
                    if (tokenDelayMillis > 0) delay(tokenDelayMillis)
                    observer.onPartial(built.toString())
                }
                observer.onComplete(built.toString())
            }
            return CancellationHandle { scope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
        }
    }

    internal fun answer(prompt: String): String {
        val parsed = PromptParser.parse(prompt)
        val questionTerms = Tokenizer.terms(parsed.question).toSet()
        if (questionTerms.isEmpty()) return AnswerPolicy.NOT_FOUND

        data class Candidate(val number: Int, val sentence: String, val coverage: Double)

        val candidates = parsed.sources.flatMap { (number, text) ->
            SENTENCE_END.split(text).map { it.trim() }.filter { it.isNotEmpty() }.map { sentence ->
                val terms = Tokenizer.terms(sentence).toSet()
                Candidate(number, sentence.trimEnd('…'), questionTerms.count { it in terms }.toDouble() / questionTerms.size)
            }
        }.filter { it.coverage >= minCoverage }
            .sortedWith(compareByDescending<Candidate> { it.coverage }.thenBy { it.number })

        val picked = candidates.distinctBy { it.number }.take(2)
        if (picked.isEmpty()) return AnswerPolicy.NOT_FOUND
        return picked.joinToString(" ") { candidate ->
            val sentence = candidate.sentence.trimEnd('.', '!', '?')
            "$sentence [${candidate.number}]."
        }
    }

    private companion object {
        val SENTENCE_END = Regex("(?<=[.!?])\\s+")
    }
}

/** Reads back the structure [dev.harkirat.hindsight.agent.Prompts.question] writes. */
internal object PromptParser {
    data class Parsed(val sources: List<Pair<Int, String>>, val question: String)

    private val SOURCE_LINE = Regex("""^\[(\d+)] [^:]*?(?: \(\d{4}-\d{2}-\d{2}\))?: (.*)$""")

    fun parse(prompt: String): Parsed {
        val sources = ArrayList<Pair<Int, String>>()
        var question = ""
        for (line in prompt.lineSequence()) {
            val match = SOURCE_LINE.find(line)
            when {
                line.startsWith("Question: ") -> question = line.removePrefix("Question: ")
                match != null -> sources.add(match.groupValues[1].toInt() to match.groupValues[2])
            }
        }
        return Parsed(sources, question)
    }
}
