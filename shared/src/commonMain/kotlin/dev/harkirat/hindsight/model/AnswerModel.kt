package dev.harkirat.hindsight.model

import dev.harkirat.hindsight.agent.AgentTool
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

/*
 * The language-model seam. Each platform injects an [AnswerModel] (Foundation Models on Apple,
 * Gemini Nano on Android). Apple implementations use plain callbacks so Kotlin/Native exports them
 * as Objective-C protocols; [responses] adapts those callbacks into a Flow on the Kotlin side.
 *
 * [AvailabilityStatus.APPLE_INTELLIGENCE_NOT_ENABLED] means the system on-device AI setting is off
 * (Apple Intelligence on iOS; the closest Android mapping uses [MODEL_NOT_READY] / [UNAVAILABLE]).
 */

enum class AvailabilityStatus {
    AVAILABLE,
    DEVICE_NOT_ELIGIBLE,
    APPLE_INTELLIGENCE_NOT_ENABLED,
    MODEL_NOT_READY,
    UNAVAILABLE,
}

data class ModelAvailability(val status: AvailabilityStatus, val detail: String) {
    val isAvailable: Boolean get() = status == AvailabilityStatus.AVAILABLE

    companion object {
        val AVAILABLE: ModelAvailability = ModelAvailability(AvailabilityStatus.AVAILABLE, "")
    }
}

enum class ModelErrorKind {
    CONTEXT_WINDOW_EXCEEDED,
    GUARDRAIL_VIOLATION,
    UNSUPPORTED_LANGUAGE,
    RATE_LIMITED,
    OTHER,
}

data class ModelError(val kind: ModelErrorKind, val message: String)

/** A text-generation model that can call tools natively during a response. */
interface AnswerModel {
    /** Human-readable model name for logs and the eval report. */
    val modelName: String

    fun availability(): ModelAvailability

    /** Starts a fresh, stateless session. The model may call any of [tools] while it responds. */
    fun openSession(instructions: String, tools: List<AgentTool>): AnswerSession
}

interface AnswerSession {
    /** Streams a response. The observer gets cumulative snapshots, then exactly one completion or failure. */
    fun streamResponse(prompt: String, observer: ResponseObserver): CancellationHandle
}

interface ResponseObserver {
    /** The full response text so far (a snapshot, not a delta). */
    fun onPartial(text: String)
    fun onComplete(text: String)
    fun onFailure(error: ModelError)
}

fun interface CancellationHandle {
    fun cancel()
}

/** What [responses] emits. */
sealed interface ModelEvent {
    data class Partial(val text: String) : ModelEvent
    data class Complete(val text: String) : ModelEvent
    data class Failure(val error: ModelError) : ModelEvent
}

/**
 * Adapts the callback API to a cold Flow. Cancelling the collector cancels generation.
 * The buffer is unbounded so a burst of snapshots never drops the terminal event.
 */
fun AnswerSession.responses(prompt: String): Flow<ModelEvent> = callbackFlow {
    val handle = streamResponse(
        prompt,
        object : ResponseObserver {
            override fun onPartial(text: String) {
                trySend(ModelEvent.Partial(text))
            }

            override fun onComplete(text: String) {
                trySend(ModelEvent.Complete(text))
                close()
            }

            override fun onFailure(error: ModelError) {
                trySend(ModelEvent.Failure(error))
                close()
            }
        },
    )
    awaitClose { handle.cancel() }
}.buffer(Channel.UNLIMITED)
