package dev.harkirat.hindsight.android

import dev.harkirat.hindsight.android.model.GeminiNanoMapping
import dev.harkirat.hindsight.model.ExtractiveModel
import dev.harkirat.hindsight.notes.InMemoryNoteStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class AppEnvironmentTest {
    private fun environment(prepareModel: suspend () -> Unit): AppEnvironment = AppEnvironment(
        store = InMemoryNoteStore(),
        model = ExtractiveModel(),
        availability = MutableStateFlow(GeminiNanoMapping.CHECKING),
        prepareModel = prepareModel,
        // Unconfined runs the launched preparation up to its first suspension before start() returns.
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
    )

    /** The UI is drawn once start() returns, so waiting for a model download here is a blank screen. */
    @Test
    fun startDoesNotWaitForTheModel() = runBlocking {
        val preparing = CompletableDeferred<Unit>()
        val environment = environment {
            preparing.complete(Unit)
            awaitCancellation()
        }
        withTimeout(TIMEOUT_MS) {
            environment.start()
            preparing.await()
        }
    }

    /** Every activity recreation calls start() again; that must not start a second download. */
    @Test
    fun startingAgainDoesNotPrepareTheModelTwiceAtOnce() = runBlocking {
        val preparing = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val environment = environment {
            calls.incrementAndGet()
            preparing.complete(Unit)
            awaitCancellation()
        }
        withTimeout(TIMEOUT_MS) {
            environment.start()
            preparing.await()
            environment.start()
        }
        assertEquals(1, calls.get())
    }

    private companion object {
        const val TIMEOUT_MS: Long = 5_000
    }
}
