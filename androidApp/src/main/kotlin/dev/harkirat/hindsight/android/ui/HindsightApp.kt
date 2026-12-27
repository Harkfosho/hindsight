package dev.harkirat.hindsight.android.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import android.os.Build
import dev.harkirat.hindsight.android.AppEnvironment
import dev.harkirat.hindsight.android.R
import dev.harkirat.hindsight.android.report.ReportReason

/** Where the app is. Stored as a string so it survives rotation and process death. */
sealed interface Route {
    data object Notes : Route
    data object Ask : Route
    /** Editing a note; a null id is a new note. [from] is the tab to return to. */
    data class Editor(val noteId: String?, val from: Route) : Route

    companion object {
        fun encode(route: Route): String = when (route) {
            Notes -> "notes"
            Ask -> "ask"
            is Editor -> "editor|${encode(route.from)}|${route.noteId.orEmpty()}"
        }

        fun decode(value: String): Route = when {
            value == "ask" -> Ask
            value.startsWith("editor|") -> {
                val parts = value.split("|", limit = 3)
                Editor(parts[2].ifEmpty { null }, decode(parts[1]))
            }
            else -> Notes
        }
    }
}

@Composable
fun HindsightApp(environment: AppEnvironment) {
    HindsightTheme {
        var encoded by rememberSaveable { mutableStateOf(Route.encode(Route.Notes)) }
        val route = Route.decode(encoded)
        val go: (Route) -> Unit = { encoded = Route.encode(it) }

        when (route) {
            // The editor handles Back itself, so it can confirm discarding unsaved changes.
            is Route.Editor -> NoteEditorScreen(
                core = environment.core,
                noteId = route.noteId,
                onClose = { go(route.from) },
            )
            Route.Notes, Route.Ask -> Scaffold(
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(
                            selected = route == Route.Notes,
                            onClick = { go(Route.Notes) },
                            icon = { Icon(Icons.Filled.EditNote, contentDescription = stringResource(R.string.tab_notes)) },
                            label = { Text(stringResource(R.string.tab_notes)) },
                            modifier = Modifier.testTag(Tags.TAB_NOTES),
                        )
                        NavigationBarItem(
                            selected = route == Route.Ask,
                            onClick = { go(Route.Ask) },
                            icon = {
                                Icon(
                                    Icons.AutoMirrored.Filled.HelpOutline,
                                    contentDescription = stringResource(R.string.tab_ask),
                                )
                            },
                            label = { Text(stringResource(R.string.tab_ask)) },
                            modifier = Modifier.testTag(Tags.TAB_ASK),
                        )
                    }
                },
            ) { padding ->
                val content = Modifier.padding(padding)
                if (route == Route.Notes) {
                    NotesScreen(
                        core = environment.core,
                        offersSampleNotes = environment.offersSampleNotes,
                        onOpen = { go(Route.Editor(it, Route.Notes)) },
                        onNew = { go(Route.Editor(null, Route.Notes)) },
                        modifier = content,
                    )
                } else {
                    AskScreen(
                        core = environment.core,
                        availability = environment.availability,
                        onOpenNote = { go(Route.Editor(it, Route.Ask)) },
                        modifier = content,
                    )
                }
            }
        }
    }
}

@Composable
private fun HindsightTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Test tags shared by the screens and the instrumented UI tests. */
object Tags {
    const val TAB_NOTES: String = "tab.notes"
    const val TAB_ASK: String = "tab.ask"
    const val NOTES_SEARCH: String = "notes.search"
    const val NOTES_NEW: String = "notes.new"
    const val NOTES_ADD_SAMPLES: String = "notes.addSamples"
    const val NOTE_ROW: String = "notes.row"
    const val EDITOR_TITLE: String = "editor.title"
    const val EDITOR_BODY: String = "editor.body"
    const val EDITOR_SAVE: String = "editor.save"
    const val EDITOR_DELETE: String = "editor.delete"
    const val ASK_FIELD: String = "ask.field"
    const val ASK_SUBMIT: String = "ask.submit"
    const val ASK_STOP: String = "ask.stop"
    const val ASK_ANSWER: String = "ask.answer"
    const val ASK_SOURCE: String = "ask.source"
    const val ASK_SEARCH_ONLY: String = "ask.searchOnly"
    const val ASK_UNAVAILABLE: String = "ask.unavailable"
    const val ASK_REPORT: String = "ask.report"
    const val REPORT_COMMENT: String = "report.comment"
    const val REPORT_INCLUDE: String = "report.include"
    const val REPORT_SEND: String = "report.send"

    fun reportReason(reason: ReportReason): String = "report.reason.${reason.name}"
}
