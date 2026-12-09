package dev.harkirat.hindsight.android

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException.ErrorCode
import dev.harkirat.hindsight.android.model.GeminiNanoMapping
import dev.harkirat.hindsight.android.ui.Route
import dev.harkirat.hindsight.model.AvailabilityStatus
import dev.harkirat.hindsight.model.ModelAvailability
import dev.harkirat.hindsight.model.ModelErrorKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class GeminiNanoMappingTest {
    @Test
    fun featureStatusMapsToAvailability() {
        assertEquals(ModelAvailability.AVAILABLE, GeminiNanoMapping.availability(FeatureStatus.AVAILABLE))
        assertEquals(GeminiNanoMapping.DOWNLOADABLE_STATE, GeminiNanoMapping.availability(FeatureStatus.DOWNLOADABLE))
        assertEquals(GeminiNanoMapping.DOWNLOADING_STATE, GeminiNanoMapping.availability(FeatureStatus.DOWNLOADING))
        assertEquals(AvailabilityStatus.DEVICE_NOT_ELIGIBLE, GeminiNanoMapping.availability(FeatureStatus.UNAVAILABLE).status)
    }

    @Test
    fun notReadyStatesAreNotAvailable() {
        listOf(GeminiNanoMapping.CHECKING, GeminiNanoMapping.DOWNLOADABLE_STATE, GeminiNanoMapping.DOWNLOADING_STATE).forEach {
            assertFalse(it.isAvailable)
            assertEquals(AvailabilityStatus.MODEL_NOT_READY, it.status)
        }
    }

    @Test
    fun setupErrorsExplainWhatToDo() {
        assertEquals(AvailabilityStatus.DEVICE_NOT_ELIGIBLE, GeminiNanoMapping.unavailable(ErrorCode.FEATURE_NOT_FOUND).status)
        assertEquals(AvailabilityStatus.DEVICE_NOT_ELIGIBLE, GeminiNanoMapping.unavailable(ErrorCode.AICORE_INCOMPATIBLE).status)
        assertEquals(AvailabilityStatus.UNAVAILABLE, GeminiNanoMapping.unavailable(ErrorCode.NEEDS_SYSTEM_UPDATE).status)
        assertEquals(AvailabilityStatus.UNAVAILABLE, GeminiNanoMapping.unavailable(ErrorCode.UNKNOWN).status)
    }

    @Test
    fun generationErrorsMapToSharedKinds() {
        // REQUEST_TOO_LARGE must map to CONTEXT_WINDOW_EXCEEDED: that kind is what makes the agent retry with fewer sources.
        assertEquals(ModelErrorKind.CONTEXT_WINDOW_EXCEEDED, GeminiNanoMapping.error(ErrorCode.REQUEST_TOO_LARGE).kind)
        assertEquals(ModelErrorKind.RATE_LIMITED, GeminiNanoMapping.error(ErrorCode.BUSY).kind)
        assertEquals(ModelErrorKind.RATE_LIMITED, GeminiNanoMapping.error(ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED).kind)
        assertEquals(ModelErrorKind.OTHER, GeminiNanoMapping.error(ErrorCode.BACKGROUND_USE_BLOCKED).kind)
        assertEquals(ModelErrorKind.OTHER, GeminiNanoMapping.error(ErrorCode.UNKNOWN).kind)
    }
}

class RouteTest {
    @Test
    fun routesRoundTripThroughTheirSavedForm() {
        listOf(
            Route.Notes,
            Route.Ask,
            Route.Editor(null, Route.Notes),
            Route.Editor("note-1", Route.Ask),
        ).forEach { assertEquals(it, Route.decode(Route.encode(it))) }
    }

    @Test
    fun unknownSavedValueFallsBackToNotes() {
        assertEquals(Route.Notes, Route.decode("something-else"))
    }
}
