package dev.harkirat.hindsight.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import android.os.Build
import dev.harkirat.hindsight.android.R
import dev.harkirat.hindsight.android.report.AnswerReport
import dev.harkirat.hindsight.android.report.ReportEmail
import dev.harkirat.hindsight.android.report.ReportReason
import dev.harkirat.hindsight.android.report.ReportedContent

/** Collects a report about [content] in the app, then opens the user's email app to send it. */
@Composable
fun ReportAnswerDialog(content: ReportedContent, onClose: () -> Unit) {
    val context = LocalContext.current
    var reason by rememberSaveable { mutableStateOf<ReportReason?>(null) }
    var comment by rememberSaveable { mutableStateOf("") }
    var includeContent by rememberSaveable { mutableStateOf(false) }
    var noEmailApp by rememberSaveable { mutableStateOf(false) }

    val send: (ReportReason) -> Unit = { chosen ->
        val report = AnswerReport(
            reason = chosen,
            comment = comment,
            content = content.takeIf { includeContent },
            appVersion = ReportEmail.appVersion(context),
            androidVersion = Build.VERSION.RELEASE,
        )
        if (ReportEmail.open(context, report)) onClose() else noEmailApp = true
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.report_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.selectableGroup()) {
                    ReportReason.entries.forEach { option ->
                        OptionRow(
                            Modifier.testTag(Tags.reportReason(option)).selectable(
                                selected = reason == option,
                                role = Role.RadioButton,
                                onClick = { reason = option },
                            ),
                        ) {
                            RadioButton(selected = reason == option, onClick = null)
                            Text(stringResource(option.label))
                        }
                    }
                }
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it.take(AnswerReport.MAX_COMMENT_CHARS) },
                    label = { Text(stringResource(R.string.report_comment)) },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag(Tags.REPORT_COMMENT),
                )
                OptionRow(
                    Modifier.testTag(Tags.REPORT_INCLUDE).toggleable(
                        value = includeContent,
                        role = Role.Checkbox,
                        onValueChange = { includeContent = it },
                    ),
                ) {
                    Checkbox(checked = includeContent, onCheckedChange = null)
                    Column {
                        Text(stringResource(R.string.report_include))
                        Text(stringResource(R.string.report_include_detail), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(stringResource(R.string.report_email_note), style = MaterialTheme.typography.bodySmall)
                if (noEmailApp) {
                    SelectionContainer {
                        Text(
                            stringResource(R.string.report_no_email_app, stringResource(R.string.report_email)),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = reason != null,
                onClick = { reason?.let(send) },
                modifier = Modifier.testTag(Tags.REPORT_SEND),
            ) { Text(stringResource(R.string.report_send)) }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.report_cancel)) }
        },
    )
}

/** A full-width row that is one touch target, at least 48 dp tall. */
@Composable
private fun OptionRow(modifier: Modifier, content: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}
