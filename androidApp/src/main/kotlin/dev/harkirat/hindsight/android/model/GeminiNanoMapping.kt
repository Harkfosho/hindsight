package dev.harkirat.hindsight.android.model

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException.ErrorCode
import dev.harkirat.hindsight.model.AvailabilityStatus
import dev.harkirat.hindsight.model.ModelAvailability
import dev.harkirat.hindsight.model.ModelError
import dev.harkirat.hindsight.model.ModelErrorKind

/** Pure mappings from ML Kit GenAI status and error codes to the shared core's types. */
object GeminiNanoMapping {
    val CHECKING: ModelAvailability = ModelAvailability(AvailabilityStatus.MODEL_NOT_READY, "Checking for Gemini Nano on this device.")
    val DOWNLOADABLE_STATE: ModelAvailability = ModelAvailability(AvailabilityStatus.MODEL_NOT_READY, "Gemini Nano needs to download.")
    val DOWNLOADING_STATE: ModelAvailability = ModelAvailability(AvailabilityStatus.MODEL_NOT_READY, "Gemini Nano is downloading.")
    val NOT_SUPPORTED: ModelAvailability =
        ModelAvailability(AvailabilityStatus.DEVICE_NOT_ELIGIBLE, "This device doesn't support Gemini Nano.")

    val UNAVAILABLE_NOW: ModelAvailability = ModelAvailability(AvailabilityStatus.UNAVAILABLE, "Gemini Nano is unavailable right now.")

    const val EMPTY_ANSWER: String = "Gemini Nano returned no answer."
    const val GENERIC_FAILURE: String = "Gemini Nano couldn't answer this question."

    fun availability(status: Int): ModelAvailability = when (status) {
        FeatureStatus.AVAILABLE -> ModelAvailability.AVAILABLE
        FeatureStatus.DOWNLOADABLE -> DOWNLOADABLE_STATE
        FeatureStatus.DOWNLOADING -> DOWNLOADING_STATE
        else -> NOT_SUPPORTED
    }

    /** Availability after a failed status check or download. */
    fun unavailable(errorCode: Int): ModelAvailability = when (errorCode) {
        ErrorCode.NEEDS_SYSTEM_UPDATE -> ModelAvailability(AvailabilityStatus.UNAVAILABLE, "Update Android system components to use Gemini Nano.")
        ErrorCode.NOT_ENOUGH_DISK_SPACE -> ModelAvailability(AvailabilityStatus.UNAVAILABLE, "Free up storage to download Gemini Nano.")
        ErrorCode.FEATURE_NOT_FOUND, ErrorCode.AICORE_INCOMPATIBLE, ErrorCode.NOT_SUPPORTED -> NOT_SUPPORTED
        else -> UNAVAILABLE_NOW
    }

    /**
     * Maps a generation error. ML Kit names no error code for safety blocks, so those surface as
     * OTHER; only codes whose meaning is documented get a specific kind.
     */
    fun error(errorCode: Int): ModelError = when (errorCode) {
        ErrorCode.REQUEST_TOO_LARGE -> ModelError(ModelErrorKind.CONTEXT_WINDOW_EXCEEDED, "The question and notes were too long for Gemini Nano.")
        ErrorCode.BUSY, ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED ->
            ModelError(ModelErrorKind.RATE_LIMITED, "Gemini Nano is busy. Try again in a moment.")
        ErrorCode.BACKGROUND_USE_BLOCKED -> ModelError(ModelErrorKind.OTHER, "Answers only run while Hindsight is open.")
        else -> ModelError(ModelErrorKind.OTHER, GENERIC_FAILURE)
    }
}
