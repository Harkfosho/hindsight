package dev.harkirat.hindsight

import dev.harkirat.hindsight.agent.AgentTool
import dev.harkirat.hindsight.core.Clock
import dev.harkirat.hindsight.core.IdGenerator
import dev.harkirat.hindsight.model.AnswerModel
import dev.harkirat.hindsight.model.AnswerSession
import dev.harkirat.hindsight.model.CancellationHandle
import dev.harkirat.hindsight.model.ModelAvailability
import dev.harkirat.hindsight.model.ModelError
import dev.harkirat.hindsight.model.ResponseObserver
import dev.harkirat.hindsight.notes.InMemoryNoteStore
import dev.harkirat.hindsight.notes.NoteLibrary
import dev.harkirat.hindsight.retrieval.EmbeddingProvider
import dev.harkirat.hindsight.retrieval.HashingEmbedder
import kotlinx.coroutines.Dispatchers

class FixedClock(var now: Long = 1_000L) : Clock {
    override fun nowEpochMillis(): Long = now
}

class SequentialIds(private val prefix: String = "id") : IdGenerator {
    private var next = 1
    override fun newId(): String = "$prefix-${next++}"
}

/** Counts calls and can switch model ids to test re-embedding. */
class CountingEmbedder(override var modelId: String = "fake-embed-v1") : EmbeddingProvider {
    private val delegate = HashingEmbedder(64)
    var calls: Int = 0
        private set

    override fun embed(text: String): FloatArray? {
        calls++
        return delegate.embed(text)
    }
}

/** One step a [ScriptedModel] performs, in order, when asked to respond. */
sealed interface Step {
    data class Partial(val text: String) : Step
    data class CallTool(val name: String, val arguments: Map<String, String>) : Step
    data class Complete(val text: String) : Step
    data class Fail(val error: ModelError) : Step
}

/**
 * A fake model that plays a script. Each call to streamResponse takes the next script from
 * [scripts], so retries can be scripted differently. Records prompts, tool results and cancels.
 */
class ScriptedModel(
    private val scripts: List<List<Step>>,
    private val availability: ModelAvailability = ModelAvailability.AVAILABLE,
) : AnswerModel {
    override val modelName: String = "scripted"
    val prompts: MutableList<String> = mutableListOf()
    val toolResults: MutableList<String> = mutableListOf()
    var cancelCount: Int = 0
        private set
    private var call = 0

    override fun availability(): ModelAvailability = availability

    override fun openSession(instructions: String, tools: List<AgentTool>): AnswerSession = object : AnswerSession {
        override fun streamResponse(prompt: String, observer: ResponseObserver): CancellationHandle {
            prompts.add(prompt)
            val script = scripts[minOf(call++, scripts.lastIndex)]
            for (step in script) {
                when (step) {
                    is Step.Partial -> observer.onPartial(step.text)
                    is Step.CallTool -> toolResults.add(tools.first { it.name == step.name }.invoke(step.arguments))
                    is Step.Complete -> observer.onComplete(step.text)
                    is Step.Fail -> observer.onFailure(step.error)
                }
            }
            return CancellationHandle { cancelCount++ }
        }
    }
}

fun testLibrary(embedder: EmbeddingProvider = HashingEmbedder(64), clock: Clock = FixedClock()): NoteLibrary =
    NoteLibrary(InMemoryNoteStore(), embedder, clock, SequentialIds(), ioDispatcher = Dispatchers.Default)
