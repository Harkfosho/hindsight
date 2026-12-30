package dev.harkirat.hindsight.android.ui

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.harkirat.hindsight.HindsightCore
import dev.harkirat.hindsight.android.R
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(core: HindsightCore, noteId: String?, onClose: () -> Unit) {
    val original = remember(noteId) { core.draft(noteId) }
    var title by rememberSaveable(noteId) { mutableStateOf(original.title) }
    var body by rememberSaveable(noteId) { mutableStateOf(original.body) }
    val draft = original.withTitle(title).withBody(body)
    var confirmDiscard by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val saveFailed = stringResource(R.string.editor_save_failed)
    val deleteFailed = stringResource(R.string.editor_delete_failed)

    val close: () -> Unit = { if (draft.isDirty) confirmDiscard = true else onClose() }
    BackHandler(onBack = close)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (draft.isNew) stringResource(R.string.editor_new) else stringResource(R.string.editor_edit),
                    )
                },
                navigationIcon = {
                    TextButton(onClick = close) { Text(stringResource(R.string.editor_back)) }
                },
                actions = {
                    if (!draft.isNew) {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    try {
                                        core.delete(requireNotNull(draft.noteId))
                                        onClose()
                                    } catch (e: Exception) {
                                        Log.e("Hindsight", "Deleting a note failed", e)
                                        error = deleteFailed
                                    }
                                }
                            },
                            modifier = Modifier.testTag(Tags.EDITOR_DELETE),
                        ) {
                            Text(stringResource(R.string.editor_delete), color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(
                        enabled = draft.canSave,
                        onClick = {
                            scope.launch {
                                try {
                                    core.save(draft)
                                    onClose()
                                } catch (e: Exception) {
                                    Log.e("Hindsight", "Saving a note failed", e)
                                    error = saveFailed
                                }
                            }
                        },
                        modifier = Modifier.testTag(Tags.EDITOR_SAVE),
                    ) { Text(stringResource(R.string.editor_save)) }
                },
            )
        },
    ) { padding ->
        // The keyboard's inset includes the navigation bar, which the scaffold's padding already covers.
        Column(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize().imePadding().padding(16.dp)) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.editor_title)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag(Tags.EDITOR_TITLE),
            )
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text(stringResource(R.string.editor_body)) },
                modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp).testTag(Tags.EDITOR_BODY),
            )
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.editor_discard_title)) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onClose() }) {
                    Text(stringResource(R.string.editor_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) {
                    Text(stringResource(R.string.editor_keep_editing))
                }
            },
        )
    }
}
