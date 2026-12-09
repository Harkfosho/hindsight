package dev.harkirat.hindsight.eval

import dev.harkirat.hindsight.model.AnswerModel
import dev.harkirat.hindsight.model.ModelEvent
import dev.harkirat.hindsight.model.responses

enum class Verdict { SUPPORTED, UNSUPPORTED, UNCLEAR }

/**
 * Decides whether evidence supports a statement: an entailment-style check, unlike the lexical
 * [Grounding.check]. Implementations may be non-deterministic (a language model), so the eval
 * reports their verdicts next to the lexical score rather than replacing it.
 */
interface SupportJudge {
    val judgeName: String
    suspend fun judge(statement: String, evidence: String): Verdict
}

/** A [SupportJudge] that asks an [AnswerModel] yes or no (used with the on-device model in the macOS eval). */
class ModelSupportJudge(private val model: AnswerModel) : SupportJudge {
    override val judgeName: String = "${model.modelName} (yes/no judge)"

    override suspend fun judge(statement: String, evidence: String): Verdict {
        val session = model.openSession(INSTRUCTIONS, emptyList())
        var verdict = Verdict.UNCLEAR
        session.responses(prompt(statement, evidence)).collect { event ->
            when (event) {
                is ModelEvent.Complete -> verdict = parse(event.text)
                is ModelEvent.Failure -> verdict = Verdict.UNCLEAR
                is ModelEvent.Partial -> Unit
            }
        }
        return verdict
    }

    companion object {
        val INSTRUCTIONS: String = """
            You check whether a statement is supported by evidence from someone's personal notes.
            The statement speaks to the notes' author as "you".
            Reply with exactly one word: yes if the evidence states or clearly implies the statement, otherwise no.
        """.trimIndent()

        fun prompt(statement: String, evidence: String): String =
            "Evidence:\n${evidence.trim()}\n\nStatement: ${statement.trim()}\n\nIs the statement supported by the evidence?"

        fun parse(reply: String): Verdict {
            val word = reply.trim().lowercase().takeWhile { it.isLetter() }
            return when (word) {
                "yes" -> Verdict.SUPPORTED
                "no" -> Verdict.UNSUPPORTED
                else -> Verdict.UNCLEAR
            }
        }
    }
}
