package app.tikr.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.tikr.BuildConfig
import app.tikr.CrashLog
import app.tikr.R
import app.tikr.report.SUPPORT_EMAIL
import app.tikr.report.diagnostics
import app.tikr.report.sendReportMail

/** Text der Mail: Platz für die Beschreibung, darunter auf Wunsch Diagnose und Absturzbericht. */
fun reportBody(prompt: String, basics: String, diagnostics: String?, crash: String?): String =
    listOfNotNull("$prompt\n\n\n", "---", diagnostics ?: basics, crash?.let { "---\n$it" }).joinToString("\n")

/** „Fehler melden“ (#87, #88): zeigt vorab alles, was in die Mail kommt. Gesendet wird nichts von selbst. */
@Composable
fun ReportDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val container = LocalContainer.current
    val clipboard = LocalClipboardManager.current
    var attach by rememberSaveable { mutableStateOf(true) }
    var noMail by rememberSaveable { mutableStateOf(false) }
    val full by produceState<String?>(null) { value = diagnostics(context, container) }
    val crash = remember { CrashLog.read(context) }
    val prompt = stringResource(R.string.report_prompt)
    val subject = stringResource(R.string.report_subject, BuildConfig.VERSION_NAME)
    val basics = remember(full) { full?.lineSequence()?.take(2)?.joinToString("\n").orEmpty() }
    val body = reportBody(prompt, basics, full?.takeIf { attach }, crash)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.report_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.report_intro, SUPPORT_EMAIL))
                Row(
                    Modifier.fillMaxWidth().toggleable(attach, role = Role.Checkbox) { attach = it }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(attach, onCheckedChange = null)
                    Text(stringResource(R.string.report_attach), Modifier.padding(start = 8.dp))
                }
                if (noMail) Text(stringResource(R.string.report_no_mail, SUPPORT_EMAIL), color = MaterialTheme.colorScheme.error)
                SelectionContainer { Text(body.trim(), style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = full != null,
                onClick = {
                    if (sendReportMail(context, subject, body)) onDismiss()
                    else {
                        clipboard.setText(AnnotatedString(body))
                        noMail = true
                    }
                },
            ) { Text(stringResource(R.string.report_send)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
                TextButton(enabled = full != null, onClick = { clipboard.setText(AnnotatedString(body)) }) {
                    Text(stringResource(R.string.settings_copy))
                }
            }
        },
    )
}
