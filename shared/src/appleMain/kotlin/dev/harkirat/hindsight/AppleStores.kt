package dev.harkirat.hindsight

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import dev.harkirat.hindsight.db.HindsightDatabase
import dev.harkirat.hindsight.notes.InMemoryNoteStore
import dev.harkirat.hindsight.notes.NoteStore
import dev.harkirat.hindsight.notes.SqlNoteStore

/** Store factories for Swift, which cannot reach SQLDelight's driver types directly. */
object AppleStores {
    /** A SQLite database in the app's Application Support directory (managed by the native driver). */
    fun persistent(fileName: String): NoteStore =
        SqlNoteStore(NativeSqliteDriver(HindsightDatabase.Schema, fileName))

    fun inMemory(): NoteStore = InMemoryNoteStore()
}
