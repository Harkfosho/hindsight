package dev.harkirat.hindsight.android

import android.content.Intent
import dev.harkirat.hindsight.model.AvailabilityStatus
import dev.harkirat.hindsight.model.ExtractiveModel
import dev.harkirat.hindsight.model.ModelAvailability

/**
 * How the app was launched. UI tests and screenshot runs pass intent extras for a deterministic,
 * in-memory graph (same idea as the iOS `-ui-testing` launch arguments).
 */
data class LaunchConfiguration(
    val inMemory: Boolean = false,
    val seedSampleNotes: Boolean = false,
    val modelUnavailable: Boolean = false,
) {
    companion object {
        const val EXTRA_UI_TESTING: String = "ui-testing"
        const val EXTRA_MODEL_UNAVAILABLE: String = "model-unavailable"
        const val EXTRA_EMPTY: String = "empty"

        fun from(intent: Intent?): LaunchConfiguration {
            if (intent?.getBooleanExtra(EXTRA_UI_TESTING, false) != true) return LaunchConfiguration()
            return LaunchConfiguration(
                inMemory = true,
                seedSampleNotes = intent.getBooleanExtra(EXTRA_EMPTY, false).not(),
                modelUnavailable = intent.getBooleanExtra(EXTRA_MODEL_UNAVAILABLE, false),
            )
        }
    }

    fun answerModel(): ExtractiveModel {
        val availability = if (modelUnavailable) {
            ModelAvailability(
                AvailabilityStatus.UNAVAILABLE,
                "Gemini Nano isn't available on this device.",
            )
        } else {
            ModelAvailability.AVAILABLE
        }
        return ExtractiveModel(
            tokenDelayMillis = if (modelUnavailable) 0 else 40,
            availability = availability,
        )
    }
}
