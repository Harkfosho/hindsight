package dev.harkirat.hindsight.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.harkirat.hindsight.HindsightCore
import dev.harkirat.hindsight.agent.AnswerSegment
import dev.harkirat.hindsight.agent.Source
import dev.harkirat.hindsight.android.R
import dev.harkirat.hindsight.android.report.ReportedContent
import dev.harkirat.hindsight.android.report.plainText
import dev.harkirat.hindsight.model.ModelAvailability
import dev.harkirat.hindsight.ui.AskPhase
import dev.harkirat.hindsight.ui.AskState
import kotlinx.coroutines.flow.StateFlow

val ASK_SUGGESTIONS: List<String> = listOf(
    "What did I decide about the move?",
    "What did the physio say about my knee?",
    "When is my half marathon?",
)

@Composable
fun AskScreen(
    core: HindsightCore,
    availability: StateFlow<ModelAvailability>,
    onOpenNote: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by core.ask.state.collectAsStateWithLifecycle()
    val model by availability.collectAsStateWithLifecycle()
    var question by rememberSaveable { mutableStateOf("") }
    val submit: (String) -> Unit = { text ->
        question = text
        core.ask.submit(text)
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.ask_title), style = MaterialTheme.typography.headlineMedium)
        if (!model.isAvailable) {
            Text(
                model.detail + stringResource(R.string.ask_unavailable_suffix),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(Tags.ASK_UNAVAILABLE),
            )
        }
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            placeholder = { Text(stringResource(R.string.ask_field_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit(question) }),
            modifier = Modifier.fillMaxWidth().testTag(Tags.ASK_FIELD),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { submit(question) },
                enabled = question.isNotBlank() && !state.isBusy,
                modifier = Modifier.testTag(Tags.ASK_SUBMIT),
            ) { Text(stringResource(R.string.ask_submit)) }
            if (state.isBusy) {
                OutlinedButton(onClick = core.ask::cancel, modifier = Modifier.testTag(Tags.ASK_STOP)) {
                    Text(stringResource(R.string.ask_stop))
                }
            }
        }
        AskBody(state, onPick = submit, onOpenNote = onOpenNote)
    }
}

@Composable
private fun AskBody(state: AskState, onPick: (String) -> Unit, onOpenNote: (String) -> Unit) {
    when (state.phase) {
        AskPhase.IDLE -> {
            Text(
                stringResource(R.string.ask_idle_hint),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ASK_SUGGESTIONS.forEach { suggestion ->
                OutlinedButton(onClick = { onPick(suggestion) }, modifier = Modifier.fillMaxWidth()) { Text(suggestion) }
            }
        }
        AskPhase.SEARCHING -> Busy(stringResource(R.string.ask_searching))
        AskPhase.ANSWERING, AskPhase.ANSWERED -> {
            if (state.segments.isEmpty()) {
                Busy(stringResource(R.string.ask_writing))
            } else {
                Text(
                    answerText(state.segments, onOpenNote),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.testTag(Tags.ASK_ANSWER),
                )
            }
            if (state.phase == AskPhase.ANSWERED) {
                ReportAnswer(state)
                val shown = state.citedSources.ifEmpty { if (state.abstained) state.sources.distinctBy { it.noteId } else emptyList() }
                SourceList(
                    if (state.citedSources.isEmpty()) {
                        stringResource(R.string.ask_notes_that_might_help)
                    } else {
                        stringResource(R.string.ask_sources)
                    },
                    shown,
                    onOpenNote,
                )
            }
        }
        AskPhase.SEARCH_ONLY -> {
            Text(
                stringResource(R.string.ask_search_only),
                modifier = Modifier.testTag(Tags.ASK_SEARCH_ONLY),
            )
            if (state.sources.isEmpty()) {
                Text(stringResource(R.string.ask_no_matches))
            } else {
                SourceList(stringResource(R.string.ask_matching_notes), state.sources, onOpenNote)
            }
        }
        AskPhase.FAILED -> {
            Text(
                state.errorMessage ?: stringResource(R.string.ask_failed_generic),
                color = MaterialTheme.colorScheme.error,
            )
            SourceList(stringResource(R.string.ask_notes_that_might_help), state.sources, onOpenNote)
        }
    }
}

/** Google Play requires a way to report AI answers from inside the app. */
@Composable
private fun ReportAnswer(state: AskState) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = true }, modifier = Modifier.testTag(Tags.ASK_REPORT)) {
        Text(stringResource(R.string.ask_report))
    }
    if (open) {
        ReportAnswerDialog(
            content = ReportedContent(state.question, plainText(state.segments)),
            onClose = { open = false },
        )
    }
}

@Composable
private fun Busy(label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.padding(4.dp))
        Text(label)
    }
}

/** The answer with each citation as a tappable "[n]" link to its note. */
private fun answerText(segments: List<AnswerSegment>, onOpenNote: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    val linkStyle = TextLinkStyles(SpanStyle(fontWeight = FontWeight.SemiBold))
    segments.forEach { segment ->
        when (segment) {
            is AnswerSegment.Text -> append(segment.text)
            is AnswerSegment.Citation -> withLink(
                LinkAnnotation.Clickable("note:${segment.noteId}", linkStyle) { onOpenNote(segment.noteId) },
            ) { append("[${segment.number}]") }
        }
    }
}

@Composable
private fun SourceList(heading: String, sources: List<Source>, onOpenNote: (String) -> Unit) {
    if (sources.isEmpty()) return
    Text(heading, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
    sources.forEach { source ->
        Card(
            colors = CardDefaults.cardColors(),
            modifier = Modifier.fillMaxWidth().clickable { onOpenNote(source.noteId) }.testTag(Tags.ASK_SOURCE),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("[${source.number}] ${source.noteTitle}", style = MaterialTheme.typography.titleSmall)
                Text(source.noteDate, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(source.text, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
