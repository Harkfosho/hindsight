package dev.harkirat.hindsight.android

import android.content.Intent
import android.util.Log
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import dev.harkirat.hindsight.AndroidStores
import dev.harkirat.hindsight.android.report.AnswerReport
import dev.harkirat.hindsight.android.report.ReportEmail
import dev.harkirat.hindsight.android.report.ReportReason
import dev.harkirat.hindsight.android.ui.HindsightApp
import dev.harkirat.hindsight.android.ui.Tags
import dev.harkirat.hindsight.model.AvailabilityStatus
import dev.harkirat.hindsight.model.ExtractiveModel
import dev.harkirat.hindsight.model.ModelAvailability
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun releaseBuildsDoNotOfferSampleNotes() {
        val model = ExtractiveModel()
        val environment = AppEnvironment(
            store = AndroidStores.inMemory(),
            model = model,
            availability = MutableStateFlow(model.availability()),
        )
        runBlocking { environment.start() }
        compose.setContent { HindsightApp(environment) }
        compose.onNodeWithText("No Notes Yet").assertIsDisplayed()
        compose.onNodeWithTag(Tags.NOTES_NEW).assertIsDisplayed()
        compose.onAllNodesWithTag(Tags.NOTES_ADD_SAMPLES).assertCountEquals(0)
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

    // Before Android 11 the simulated keyboard inset is dropped.
    @SdkSuppress(minSdkVersion = 30)
    @Test
    fun editorSitsDirectlyAboveTheKeyboard() {
        val environment = AppEnvironment.inMemory(ExtractiveModel())
        runBlocking { environment.start() }
        val keyboard = 300.dp
        val insets = with(compose.density) {
            WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48.dp.roundToPx()))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard.roundToPx()))
                .build()
        }
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) { HindsightApp(environment) }
        }
        compose.onNodeWithTag(Tags.NOTES_NEW).performClick()

        // The keyboard covers the navigation bar, so only the editor's own 16 dp padding is left between them.
        val screen = compose.onAllNodes(isRoot()).onFirst().getUnclippedBoundsInRoot()
        val body = compose.onNodeWithTag(Tags.EDITOR_BODY).getUnclippedBoundsInRoot()
        assertEquals(16f, (screen.bottom - keyboard - body.bottom).value, 1f)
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
    fun anAnswerCanBeReportedFromTheAskScreen() {
        launch()
        compose.onNodeWithTag(Tags.TAB_ASK).performClick()
        compose.onNodeWithTag(Tags.ASK_FIELD).performTextInput("When is my half marathon?")
        compose.onNodeWithTag(Tags.ASK_SUBMIT).performClick()
        waitFor(Tags.ASK_REPORT)
        compose.onNodeWithTag(Tags.ASK_REPORT).performScrollTo().performClick()

        // The question and answer can quote private notes, so they must start left out.
        compose.onNodeWithTag(Tags.REPORT_INCLUDE).assertIsOff()
        compose.onNodeWithTag(Tags.REPORT_SEND).assertIsNotEnabled()
        compose.onNodeWithTag(Tags.reportReason(ReportReason.OFFENSIVE)).performClick()
        compose.onNodeWithTag(Tags.REPORT_SEND).assertIsEnabled()
    }

    @Test
    fun reportEmailIsAddressedAndFilledIn() {
        val report = AnswerReport(ReportReason.OTHER, "Odd tone.", null, "1.0.0 (4)", "16")
        val intent = ReportEmail.intent("reports@example.com", report)
        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals("mailto", intent.data?.scheme)
        assertArrayEquals(arrayOf("reports@example.com"), intent.getStringArrayExtra(Intent.EXTRA_EMAIL))
        assertEquals(report.subject, intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(report.body, intent.getStringExtra(Intent.EXTRA_TEXT))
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

    @Test
    fun searchFindsEmojiAndRightToLeftNotes() {
        val environment = launch(seed = false)
        runBlocking {
            environment.core.library.save(null, "Café 🍵 notes", "Tea tasting 🍵🎉. Arabic: مرحبا بالعالم.")
            environment.core.library.save(null, "مرحبا", "A note with a right-to-left title.")
        }
        waitFor(Tags.NOTE_ROW)
        compose.onNodeWithTag(Tags.NOTES_SEARCH).performTextInput("مرحبا")
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithTag(Tags.NOTE_ROW).fetchSemanticsNodes().size == 2 }
        compose.onNodeWithTag(Tags.NOTES_SEARCH).performTextReplacement("🍵")
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithTag(Tags.NOTE_ROW).fetchSemanticsNodes().size == 1 }
    }

    @Test
    fun searchFindsTheEndOfAVeryLongNote() {
        val environment = launch(seed = false)
        // About 56,000 characters: the search must read the whole body, not a preview.
        val body = "lorem ipsum dolor sit amet ".repeat(2_000) + "ENDMARKER"
        runBlocking { environment.core.library.save(null, "Long note", body) }
        waitFor(Tags.NOTE_ROW)
        compose.onNodeWithTag(Tags.NOTES_SEARCH).performTextInput("ENDMARKER")
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithTag(Tags.NOTE_ROW).fetchSemanticsNodes().size == 1 }
    }

    @Test
    fun stopCancelsAnAnswerInProgress() {
        launch(model = ExtractiveModel(tokenDelayMillis = 300))
        compose.onNodeWithTag(Tags.TAB_ASK).performClick()
        compose.onNodeWithTag(Tags.ASK_FIELD).performTextInput("What did I decide about the move?")
        compose.onNodeWithTag(Tags.ASK_SUBMIT).performClick()
        waitFor(Tags.ASK_STOP)
        compose.onNodeWithTag(Tags.ASK_STOP).performClick()
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithTag(Tags.ASK_SUBMIT).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(Tags.ASK_SUBMIT).assertIsEnabled()
        compose.onAllNodesWithText("Sources").assertCountEquals(0)
    }

    @Test
    fun searchOverAThousandNotesStaysFast() {
        val environment = launch(seed = false)
        runBlocking {
            repeat(THOUSAND_NOTES) { i ->
                environment.core.library.save(null, "Note %04d".format(i), "Entry $i about topic ${i % 7}.")
            }
        }
        waitFor(Tags.NOTE_ROW)
        // Time the shared search directly: the list's query and filter, without IME or UI typing.
        val listState = environment.core.notesList.state
        val started = System.nanoTime()
        environment.core.notesList.setQuery("Note 0421")
        runBlocking {
            withTimeout(TIMEOUT_MS) { listState.first { it.query == "Note 0421" && it.rows.size == 1 } }
        }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        Log.i(PERF_TAG, "search over $THOUSAND_NOTES notes: $elapsedMs ms")
        assertTrue("search took $elapsedMs ms", elapsedMs < SEARCH_BUDGET_MS)
    }

    private companion object {
        const val TIMEOUT_MS: Long = 20_000
        const val THOUSAND_NOTES: Int = 1_000
        const val SEARCH_BUDGET_MS: Long = 5_000
        const val PERF_TAG: String = "HindsightPerf"
    }
}
