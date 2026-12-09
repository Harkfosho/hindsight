package dev.harkirat.hindsight.android

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import dev.harkirat.hindsight.android.ui.HindsightApp
import dev.harkirat.hindsight.android.ui.Tags
import dev.harkirat.hindsight.model.AvailabilityStatus
import dev.harkirat.hindsight.model.ExtractiveModel
import dev.harkirat.hindsight.model.ModelAvailability
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Captures README gallery PNGs to /data/local/tmp/hindsight-screenshots for easy adb pull.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class ScreenshotGalleryTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun captureAskCitedAnswer() {
        launch(ExtractiveModel(tokenDelayMillis = 0))
        compose.onNodeWithTag(Tags.TAB_ASK).performClick()
        compose.onNodeWithTag(Tags.ASK_FIELD).performTextInput("When is my half marathon?")
        compose.onNodeWithTag(Tags.ASK_SUBMIT).performClick()
        compose.waitUntil(TIMEOUT_MS) {
            compose.onAllNodesWithTag(Tags.ASK_ANSWER).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(TIMEOUT_MS) {
            compose.onAllNodesWithTag(Tags.ASK_SOURCE).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        save("android-ask-answer.png")
    }

    @Test
    fun captureAskFallbackMatchingNotes() {
        val off = ModelAvailability(
            AvailabilityStatus.UNAVAILABLE,
            "Gemini Nano isn't available on this device.",
        )
        launch(ExtractiveModel(availability = off))
        compose.onNodeWithTag(Tags.TAB_ASK).performClick()
        compose.onNodeWithTag(Tags.ASK_FIELD).performTextInput("What did I decide about the move?")
        compose.onNodeWithTag(Tags.ASK_SUBMIT).performClick()
        compose.waitUntil(TIMEOUT_MS) {
            compose.onAllNodesWithTag(Tags.ASK_SEARCH_ONLY).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(TIMEOUT_MS) {
            compose.onAllNodesWithTag(Tags.ASK_SOURCE).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        save("android-ask-fallback.png")
    }

    @Test
    fun captureAskUnavailableIdle() {
        val off = ModelAvailability(
            AvailabilityStatus.UNAVAILABLE,
            "Gemini Nano isn't available on this device.",
        )
        launch(ExtractiveModel(availability = off))
        compose.onNodeWithTag(Tags.TAB_ASK).performClick()
        compose.onNodeWithTag(Tags.ASK_UNAVAILABLE).assertIsDisplayed()
        compose.waitForIdle()
        save("android-ask.png")
    }

    @Test
    fun captureNotesList() {
        launch(ExtractiveModel())
        compose.waitUntil(TIMEOUT_MS) {
            compose.onAllNodesWithTag(Tags.NOTE_ROW).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        save("android-notes.png")
    }

    private fun launch(model: ExtractiveModel) {
        val environment = AppEnvironment.inMemory(model)
        runBlocking {
            environment.start()
            environment.core.addSampleNotes()
        }
        compose.setContent {
            HindsightApp(environment)
        }
    }

    private fun save(name: String) {
        val dir = File("/data/local/tmp/hindsight-screenshots").apply { mkdirs() }
        // World-readable path for adb pull; fall back to instrumentation target files.
        val file = if (dir.exists() || dir.mkdirs()) {
            File(dir, name)
        } else {
            File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, name)
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(file).use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        }
        check(file.length() > 10_000L) { "Screenshot too small: $file (${file.length()} bytes)" }
        // Also mirror into a path adb can always read.
        val mirror = File("/sdcard/Download", name)
        runCatching {
            file.copyTo(mirror, overwrite = true)
        }
    }

    private companion object {
        const val TIMEOUT_MS: Long = 30_000
    }
}
