package dev.harkirat.hindsight.android.ui

import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.harkirat.hindsight.HindsightCore
import dev.harkirat.hindsight.android.R
import dev.harkirat.hindsight.ui.NoteRow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun NotesScreen(
    core: HindsightCore,
    offersSampleNotes: Boolean,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by core.notesList.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    val samplesFailed = stringResource(R.string.notes_samples_failed)

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Text(
                stringResource(R.string.notes_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(16.dp),
            )
            if (!state.isEmpty) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = core.notesList::setQuery,
                    placeholder = { Text(stringResource(R.string.notes_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag(Tags.NOTES_SEARCH),
                )
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
            when {
                state.isEmpty -> EmptyNotes(
                    offersSampleNotes = offersSampleNotes,
                    onNew = onNew,
                    onAddSamples = {
                        scope.launch {
                            try {
                                core.addSampleNotes()
                            } catch (e: Exception) {
                                Log.e("Hindsight", "Adding sample notes failed", e)
                                error = samplesFailed
                            }
                        }
                    },
                )
                state.hasNoMatches -> Text(
                    stringResource(R.string.notes_no_matches, state.query),
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    textAlign = TextAlign.Center,
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(state.rows, key = { it.id }) { row ->
                        NoteRowItem(row, onClick = { onOpen(row.id) })
                        HorizontalDivider()
                    }
                }
            }
        }
        if (!state.isEmpty) {
            ExtendedFloatingActionButton(
                onClick = onNew,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag(Tags.NOTES_NEW),
            ) { Text(stringResource(R.string.notes_new)) }
        }
    }
}

@Composable
private fun EmptyNotes(offersSampleNotes: Boolean, onNew: () -> Unit, onAddSamples: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.notes_empty_title), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.notes_empty_body),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onNew, modifier = Modifier.testTag(Tags.NOTES_NEW)) {
            Text(stringResource(R.string.notes_new))
        }
        if (offersSampleNotes) {
            OutlinedButton(onClick = onAddSamples, modifier = Modifier.testTag(Tags.NOTES_ADD_SAMPLES)) {
                Text(stringResource(R.string.notes_add_samples))
            }
        }
    }
}

@Composable
private fun NoteRowItem(row: NoteRow, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp).testTag(Tags.NOTE_ROW),
    ) {
        Text(row.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            row.preview,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(formatDate(row.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val dateFormat: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

internal fun formatDate(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate().format(dateFormat)
