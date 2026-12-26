package dev.harkirat.hindsight.android.model

import android.util.Log
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Feature
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import dev.harkirat.hindsight.agent.AgentTool
import dev.harkirat.hindsight.model.AnswerModel
import dev.harkirat.hindsight.model.AnswerSession
import dev.harkirat.hindsight.model.CancellationHandle
import dev.harkirat.hindsight.model.ModelAvailability
import dev.harkirat.hindsight.model.ModelError
import dev.harkirat.hindsight.model.ModelErrorKind
import dev.harkirat.hindsight.model.ResponseObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The shared core's [AnswerModel], implemented with Gemini Nano through ML Kit's GenAI Prompt API.
 *
 * Differences from the Apple adapter:
 * - Status checks are suspend calls, so [availability] returns the last result of
 *   [refreshAvailability], which the app runs at startup (and which starts the model download).
 *   [availabilityState] lets the UI follow a download as it happens.
 * - Tools are not passed to the model: ML Kit's function calling is experimental and limited to
 *   Gemini Nano 4. The agent's own retry (keywords after an abstention) still searches again.
 */
class GeminiNanoAnswerModel(
    private val scope: CoroutineScope,
    private val client: GenerativeModel = Generation.getClient(),
) : AnswerModel {
    override val modelName: String = "gemini-nano-mlkit-genai-prompt"

    private val current = MutableStateFlow(GeminiNanoMapping.CHECKING)
    val availabilityState: StateFlow<ModelAvailability> = current.asStateFlow()

    @Volatile private var systemInstructionSupported: Boolean = false

    override fun availability(): ModelAvailability = current.value

    /**
     * Checks Gemini Nano's status and downloads the model if it is downloadable. This runs in the
     * background, so an unexpected failure is reported as unavailable rather than crashing the app.
     */
    suspend fun refreshAvailability(): ModelAvailability {
        try {
            checkAndDownload()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini Nano setup failed", e)
            current.value = GeminiNanoMapping.UNAVAILABLE_NOW
        }
        return current.value
    }

    private suspend fun checkAndDownload() {
        current.value = try {
            val status = client.checkStatus()
            if (status == FeatureStatus.AVAILABLE) {
                systemInstructionSupported = supportsSystemInstruction()
            }
            GeminiNanoMapping.availability(status)
        } catch (e: GenAiException) {
            Log.e(TAG, "Gemini Nano status check failed (code ${e.errorCode})", e)
            GeminiNanoMapping.unavailable(e.errorCode)
        }
        if (current.value == GeminiNanoMapping.DOWNLOADABLE_STATE) download()
    }

    private suspend fun supportsSystemInstruction(): Boolean = try {
        Feature.SYSTEM_PROMPT in client.getAvailableFeatures()
    } catch (e: GenAiException) {
        Log.w(TAG, "Gemini Nano feature check failed (code ${e.errorCode}); putting instructions in the prompt", e)
        false
    }

    private suspend fun download() {
        current.value = GeminiNanoMapping.DOWNLOADING_STATE
        try {
            collectDownload()
        } catch (e: GenAiException) {
            Log.e(TAG, "Gemini Nano download failed (code ${e.errorCode})", e)
            current.value = GeminiNanoMapping.unavailable(e.errorCode)
        }
    }

    private suspend fun collectDownload() {
        client.download().collect { status ->
            when (status) {
                is DownloadStatus.DownloadCompleted -> {
                    systemInstructionSupported = supportsSystemInstruction()
                    current.value = ModelAvailability.AVAILABLE
                }
                is DownloadStatus.DownloadFailed -> {
                    Log.e(TAG, "Gemini Nano download failed (code ${status.e.errorCode})", status.e)
                    current.value = GeminiNanoMapping.unavailable(status.e.errorCode)
                }
                else -> Unit
            }
        }
    }

    override fun openSession(instructions: String, tools: List<AgentTool>): AnswerSession = Session(instructions)

    private inner class Session(private val instructions: String) : AnswerSession {
        override fun streamResponse(prompt: String, observer: ResponseObserver): CancellationHandle {
            val job = scope.launch {
                val built = StringBuilder()
                try {
                    client.generateContentStream(request(prompt)).collect { chunk ->
                        val delta = chunk.candidates.firstOrNull()?.text.orEmpty()
                        if (delta.isNotEmpty()) {
                            built.append(delta)
                            observer.onPartial(built.toString())
                        }
                    }
                    val text = built.toString().trim()
                    if (text.isEmpty()) {
                        observer.onFailure(ModelError(ModelErrorKind.OTHER, GeminiNanoMapping.EMPTY_ANSWER))
                    } else {
                        observer.onComplete(text)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: GenAiException) {
                    Log.e(TAG, "Gemini Nano generation failed (code ${e.errorCode})", e)
                    observer.onFailure(GeminiNanoMapping.error(e.errorCode))
                } catch (e: Exception) {
                    Log.e(TAG, "Gemini Nano generation failed", e)
                    observer.onFailure(ModelError(ModelErrorKind.OTHER, GeminiNanoMapping.GENERIC_FAILURE))
                }
            }
            return CancellationHandle { job.cancel() }
        }

        private fun request(prompt: String): GenerateContentRequest {
            // System instructions need Gemini Nano v3+; older models get them in the prompt instead.
            val builder = if (systemInstructionSupported) {
                GenerateContentRequest.Builder(SystemInstruction(instructions), TextPart(prompt))
            } else {
                GenerateContentRequest.Builder(TextPart("$instructions\n\n$prompt"))
            }
            builder.temperature = TEMPERATURE
            return builder.build()
        }
    }

    private companion object {
        const val TAG: String = "Hindsight"
        const val TEMPERATURE: Float = 0.2f
    }
}
