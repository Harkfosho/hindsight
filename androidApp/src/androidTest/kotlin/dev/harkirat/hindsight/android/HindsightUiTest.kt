package dev.harkirat.hindsight.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.harkirat.hindsight.android.ui.HindsightApp
import dev.harkirat.hindsight.android.ui.Tags
import dev.harkirat.hindsight.model.AvailabilityStatus
import dev.harkirat.hindsight.model.ExtractiveModel
import dev.harkirat.hindsight.model.ModelAvailability
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drives the app with an in-memory store and the shared extractive model, so it runs on any
 * emulator, Gemini Nano or not (the same approach as the iOS UI tests).
 */
@RunWith(AndroidJUnit4::class)
class HindsightUiTest {
    @get:Rule
    val compose = createComposeRule()

    private fun launch(model: ExtractiveModel = ExtractiveModel(), seed: Boolean = true): AppEnvironment {
        val environment = AppEnvironment.inMemory(model)
        runBlocking {
            environment.start()
            if (seed) environment.core.addSampleNotes()
        }
        compose.setContent { HindsightApp(environment) }
        return environment
    }

    private fun waitFor(tag: String) {
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun emptyLibraryOffersSampleNotes() {
        launch(seed = false)
        compose.onNodeWithText("No Notes Yet").assertIsDisplayed()
        compose.onNodeWithTag(Tags.NOTES_ADD_SAMPLES).performClick()
        waitFor(Tags.NOTE_ROW)
    }

    @Test
    fun createsSearchesAndDeletesANote() {
        launch()
        waitFor(Tags.NOTE_ROW)
        compose.onNodeWithTag(Tags.NOTES_NEW).performClick()
        compose.onNodeWithTag(Tags.EDITOR_TITLE).performTextInput("Bike service")
        compose.onNodeWithTag(Tags.EDITOR_BODY).performTextInput("Chain replaced, brakes bled.")
        compose.onNodeWithTag(Tags.EDITOR_SAVE).performClick()

        // Saving returns to the list asynchronously; the search field only exists there.
        waitFor(Tags.NOTES_SEARCH)
        compose.onNodeWithTag(Tags.NOTES_SEARCH).performTextInput("brakes")
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithTag(Tags.NOTE_ROW).fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText("Bike service").performClick()
        compose.onNodeWithTag(Tags.EDITOR_DELETE).performClick()
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithText("No notes match", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun answersWithCitedSources() {
        launch()
        compose.onNodeWithTag(Tags.TAB_ASK).performClick()
        compose.onNodeWithTag(Tags.ASK_FIELD).performTextInput("When is my half marathon?")
        compose.onNodeWithTag(Tags.ASK_SUBMIT).performClick()
        waitFor(Tags.ASK_ANSWER)
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasText("Sources")).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithTag(Tags.ASK_SOURCE)[0].performClick()
        waitFor(Tags.EDITOR_BODY)
    }

    @Test
    fun fallsBackToSearchWhenTheModelIsUnavailable() {
        val off = ModelAvailability(AvailabilityStatus.DEVICE_NOT_ELIGIBLE, "This device doesn't support Gemini Nano.")
        launch(ExtractiveModel(availability = off))
        compose.onNodeWithTag(Tags.TAB_ASK).performClick()
        compose.onNodeWithTag(Tags.ASK_UNAVAILABLE).assertIsDisplayed()
        // Regression: the leading space of the suffix was trimmed, giving "Nano.Search".
        compose.onNodeWithText("Gemini Nano. Search still works", substring = true).assertIsDisplayed()
        compose.onNodeWithTag(Tags.ASK_FIELD).performTextInput("What did the physio say about my knee?")
        compose.onNodeWithTag(Tags.ASK_SUBMIT).performClick()
        waitFor(Tags.ASK_SEARCH_ONLY)
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(hasTestTag(Tags.ASK_SOURCE)).fetchSemanticsNodes().isNotEmpty() }
    }

    private companion object {
        const val TIMEOUT_MS: Long = 20_000
    }
}
