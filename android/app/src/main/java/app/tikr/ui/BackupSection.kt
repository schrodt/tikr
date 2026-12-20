package app.tikr.ui

import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import app.tikr.backup.BackupCodec
import app.tikr.backup.BackupFile
import app.tikr.backup.BackupRead
import app.tikr.backup.BackupSummary
import app.tikr.backup.ImportMode
import app.tikr.i18n.tr
import app.tikr.i18n.trPlural
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Lokales Backup: erstellen und einspielen (Optionen → Daten & Export). */
@Composable
fun BackupSection() {
    val container = LocalContainer.current
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val nc by container.nextcloudStore.settings.collectAsStateWithLifecycle()

    var running by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { running = container.backup.hasRunningTimer() }

    var pendingExport by remember { mutableStateOf<ByteArray?>(null) }
    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val bytes = pendingExport
        pendingExport = null
        if (uri != null && bytes != null) scope.launch {
            val ok = runCatching { ExportActions.save(context, uri, bytes) }.isSuccess
            snackbar.showSnackbar(tr(if (ok) R.string.backup_saved else R.string.backup_save_failed))
        }
    }

    var preview by remember { mutableStateOf<BackupRead.Ok?>(null) }
    var tooNew by remember { mutableStateOf<String?>(null) }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
            }
            when (val r = text?.let { BackupCodec.read(it) } ?: BackupRead.NotABackup) {
                is BackupRead.Ok -> preview = r
                is BackupRead.TooNew -> tooNew = r.appVersion
                BackupRead.NotABackup -> snackbar.showSnackbar(tr(R.string.backup_not_a_backup))
            }
        }
    }

    Column {
        SectionHeader(stringResource(R.string.backup_title))
        Text(
            stringResource(R.string.backup_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val file = container.backup.export()
                        pendingExport = file.encode().encodeToByteArray()
                        createLauncher.launch(BackupFile.fileName(LocalDate.now()))
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Default.Download, null)
                Text(stringResource(R.string.backup_create), Modifier.padding(start = 8.dp))
            }
            OutlinedButton(
                onClick = { openLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*")) },
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Default.Upload, null)
                Text(stringResource(R.string.backup_restore), Modifier.padding(start = 8.dp))
            }
        }
        if (running) {
            Text(
                stringResource(R.string.backup_running_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    tooNew?.let { version ->
        AlertDialog(
            onDismissRequest = { tooNew = null },
            title = { Text(stringResource(R.string.backup_too_new_title)) },
            text = { Text(stringResource(R.string.backup_too_new, version.ifEmpty { "?" })) },
            confirmButton = { TextButton(onClick = { tooNew = null }) { Text(stringResource(R.string.common_ok)) } },
        )
    }

    preview?.let { read ->
        ImportDialog(
            read = read,
            syncActive = nc.account != null && nc.syncData,
            onDismiss = { preview = null },
            onImport = { mode, applySettings ->
                preview = null
                scope.launch {
                    val result = runCatching { container.backup.import(read.file, mode, applySettings) }
                    result.onSuccess { r ->
                        val parts = mutableListOf(trPlural(R.plurals.backup_done, r.changes, r.changes))
                        if (r.linksPending > 0) parts += tr(R.string.backup_links_pending)
                        running = container.backup.hasRunningTimer()
                        if (r.languageChanged && Build.VERSION.SDK_INT < 33) (context as? Activity)?.recreate()
                        snackbar.showSnackbar(parts.joinToString(" "))
                    }
                    result.onFailure { snackbar.showSnackbar(tr(R.string.backup_import_failed)) }
                }
            },
        )
    }
}

@Composable
internal fun ImportDialog(
    read: BackupRead.Ok,
    syncActive: Boolean,
    onDismiss: () -> Unit,
    onImport: (ImportMode, Boolean) -> Unit,
) {
    val summary = remember(read) { BackupSummary.of(read.file) }
    var mode by remember { mutableStateOf(ImportMode.MERGE) }
    var applySettings by remember { mutableStateOf(summary.hasSettings) }
    var confirmReplace by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    fun day(ms: Long) = Fmt.date(Instant.ofEpochMilli(ms).atZone(zone).toLocalDate())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_restore)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.backup_created, day(summary.createdAt), Fmt.time(summary.createdAt), summary.appVersion))
                Text(
                    listOf(
                        pluralStringResource(R.plurals.backup_entries, summary.entries, summary.entries),
                        pluralStringResource(R.plurals.backup_projects, summary.projects, summary.projects),
                        pluralStringResource(R.plurals.backup_clients, summary.clients, summary.clients),
                    ).joinToString(" · "),
                )
                if (summary.firstStartMs != null && summary.lastStartMs != null) {
                    Text(stringResource(R.string.backup_range, day(summary.firstStartMs), day(summary.lastStartMs)))
                }
                if (read.newerMinor) {
                    Text(stringResource(R.string.backup_newer_minor), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }

                ModeOption(mode == ImportMode.MERGE, stringResource(R.string.backup_mode_merge),
                    stringResource(R.string.backup_mode_merge_desc)) { mode = ImportMode.MERGE }
                ModeOption(mode == ImportMode.REPLACE, stringResource(R.string.backup_mode_replace),
                    stringResource(R.string.backup_mode_replace_desc)) { mode = ImportMode.REPLACE }
                if (mode == ImportMode.REPLACE && syncActive) {
                    Text(stringResource(R.string.backup_replace_sync_hint), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
                if (summary.hasSettings) {
                    Row(
                        Modifier.fillMaxWidth().toggleable(applySettings, role = Role.Checkbox) { applySettings = it },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(applySettings, null)
                        Text(stringResource(R.string.backup_apply_settings), Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (mode == ImportMode.REPLACE) confirmReplace = true else onImport(mode, applySettings)
            }) { Text(stringResource(R.string.backup_import)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )

    if (confirmReplace) {
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text(stringResource(R.string.backup_mode_replace)) },
            text = { Text(stringResource(R.string.backup_replace_confirm)) },
            confirmButton = {
                TextButton(onClick = { confirmReplace = false; onImport(ImportMode.REPLACE, applySettings) }) {
                    Text(stringResource(R.string.backup_replace_do), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

@Composable
private fun ModeOption(selected: Boolean, title: String, description: String, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(top = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioButton(selected, null)
        Column(Modifier.padding(start = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
