package dev.harkirat.hindsight.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.harkirat.hindsight.AndroidStores
import dev.harkirat.hindsight.model.ExtractiveModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the production store path: SQLite on disk, not the in-memory store the UI tests use.
 *
 * Each environment opens its own driver on the same file, the way a relaunched app does, so a
 * note saved by one must load in the other. Uses a dedicated file so the app's own notes are not
 * touched.
 */
@RunWith(AndroidJUnit4::class)
class PersistenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun clearTestDatabase() {
        context.deleteDatabase(DATABASE_FILE)
    }

    @After
    fun removeTestDatabase() {
        context.deleteDatabase(DATABASE_FILE)
    }

    private fun environment(): AppEnvironment {
        val model = ExtractiveModel()
        return AppEnvironment(
            store = AndroidStores.persistent(context, DATABASE_FILE),
            model = model,
            availability = MutableStateFlow(model.availability()),
        )
    }

    @Test
    fun notesSavedBeforeARestartAreLoadedAfterIt() = runBlocking {
        val before = environment()
        before.start()
        before.core.library.save(null, "Persisted title", "Persisted body about the move.")

        val after = environment()
        after.start()

        val notes = after.core.library.notes.value
        assertEquals(1, notes.size)
        assertEquals("Persisted title", notes.single().title)
        assertEquals("Persisted body about the move.", notes.single().body)
    }

    private companion object {
        const val DATABASE_FILE: String = "persistence-test.db"
    }
}
