package dev.harkirat.hindsight

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import dev.harkirat.hindsight.db.HindsightDatabase
import dev.harkirat.hindsight.notes.InMemoryNoteStore
import dev.harkirat.hindsight.notes.NoteStore
import dev.harkirat.hindsight.notes.SqlNoteStore

/** Store factories for the Android app, mirroring [AppleStores]. */
object AndroidStores {
    /** A SQLite database in the app's private databases directory. */
    fun persistent(context: Context, fileName: String): NoteStore =
        SqlNoteStore(AndroidSqliteDriver(HindsightDatabase.Schema, context.applicationContext, fileName))

    fun inMemory(): NoteStore = InMemoryNoteStore()
}
