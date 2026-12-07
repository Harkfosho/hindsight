package dev.harkirat.hindsight

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.harkirat.hindsight.db.HindsightDatabase
import dev.harkirat.hindsight.eval.EvalDataset
import dev.harkirat.hindsight.notes.Note
import dev.harkirat.hindsight.notes.SqlNoteStore
import dev.harkirat.hindsight.notes.StoredChunk
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SqlNoteStoreTest {
    private fun store(): SqlNoteStore {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        HindsightDatabase.Schema.create(driver)
        return SqlNoteStore(driver)
    }

    @Test
    fun persistsNotesAndChunksWithEmbeddings() {
        val store = store()
        val older = Note("a", "Old", "body", 1, 1)
        val newer = Note("b", "New", "body", 2, 5)
        store.saveNote(older, listOf(StoredChunk("a#0", "a", 0, "body", floatArrayOf(0.5f, -0.25f), "m1")))
        store.saveNote(newer, listOf(StoredChunk("b#0", "b", 0, "body", null, null)))

        assertEquals(listOf("b", "a"), store.allNotes().map { it.id }, "most recently updated first")
        assertEquals(older, store.note("a"))
        val chunk = store.allChunks().first { it.id == "a#0" }
        assertContentEquals(floatArrayOf(0.5f, -0.25f), chunk.embedding)
        assertEquals("m1", chunk.embeddingModel)
        assertNull(store.allChunks().first { it.id == "b#0" }.embedding)
    }

    @Test
    fun resavingReplacesChunksAndDeleteRemovesThem() {
        val store = store()
        val note = Note("a", "T", "body", 1, 1)
        store.saveNote(note, listOf(StoredChunk("a#0", "a", 0, "x", null, null), StoredChunk("a#1", "a", 1, "y", null, null)))
        store.saveNote(note.copy(body = "short"), listOf(StoredChunk("a#0", "a", 0, "short", null, null)))
        assertEquals(listOf("short"), store.allChunks().map { it.text })
        store.deleteNote("a")
        assertTrue(store.allNotes().isEmpty())
        assertTrue(store.allChunks().isEmpty())
    }
}

class DatasetFileTest {
    @Test
    fun repositoryDatasetIsValid() {
        val file = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "eval/dataset.json") }
            .first { it.exists() }
        val dataset = EvalDataset.parse(file.readText())
        assertEquals(emptyList(), dataset.validate())
        assertTrue(dataset.questions.size >= 30)
        assertTrue(dataset.questions.count { !it.answerable } >= 5)
    }
}
