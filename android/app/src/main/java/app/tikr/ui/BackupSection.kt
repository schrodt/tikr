package app.tikr.ui

import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import app.tikr.backup.BackupCodec
import app.tikr.backup.BackupConnections
import app.tikr.backup.BackupCrypto
import app.tikr.backup.BackupFile
import app.tikr.backup.BackupRead
import app.tikr.backup.BackupSummary
import app.tikr.backup.ConnectionsBackup
import app.tikr.backup.ImportMode
import app.tikr.backup.RestoreItem
import app.tikr.i18n.tr
import app.tikr.i18n.trPlural
import app.tikr.integration.ConnectorType
import app.tikr.nextcloud.NextcloudScheduler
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

    var hasConnections by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { hasConnections = container.connectionsBackup.any() }
    var withConnections by rememberSaveable { mutableStateOf(false) }
    var askPassword by remember { mutableStateOf(false) }

    fun create(password: String?) = scope.launch {
        val bytes = runCatching {
            val secure = password?.let { container.connectionsBackup.encrypt(it) }
            container.backup.export().copy(secure = secure).encode().encodeToByteArray()
        }.getOrNull()
        askPassword = false
        if (bytes == null) {
            snackbar.showSnackbar(tr(R.string.backup_save_failed))
        } else {
            pendingExport = bytes
            createLauncher.launch(BackupFile.fileName(LocalDate.now()))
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
        if (hasConnections) {
            CheckRow(
                withConnections, stringResource(R.string.backup_secure_option),
                stringResource(R.string.backup_secure_option_desc), Modifier.padding(top = 8.dp),
            ) { withConnections = it }
        }
        Box(Modifier.padding(top = 8.dp)) { ButtonPair(spacing = 8.dp, first = { width ->
            OutlinedButton(
                onClick = { if (hasConnections && withConnections) askPassword = true else create(null) },
                modifier = width,
            ) {
                Icon(Icons.Default.Download, null)
                Text(stringResource(R.string.backup_create), Modifier.padding(start = 8.dp))
            }
        }, second = { width ->
            OutlinedButton(
                onClick = { openLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*")) },
                modifier = width,
            ) {
                Icon(Icons.Default.Upload, null)
                Text(stringResource(R.string.backup_restore), Modifier.padding(start = 8.dp))
            }
        }) }
        if (running) {
            Text(
                stringResource(R.string.backup_running_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    if (askPassword) PasswordDialog(onDismiss = { askPassword = false }, onPassword = { create(it) })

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
            onUnlock = { password ->
                read.file.secure?.let { container.connectionsBackup.unlock(it, password) }
                    ?.let { UnlockedConnections(it, container.connectionsBackup.items(it)) }
            },
            onDismiss = { preview = null },
            onImport = { mode, applySettings, connections, keys ->
                preview = null
                scope.launch {
                    var restored = 0
                    val result = runCatching {
                        container.backup.import(read.file, mode, applySettings).also {
                            if (connections != null) restored = container.connectionsBackup.restore(connections, keys)
                        }
                    }
                    if (restored > 0 && container.nextcloudStore.current.syncData) NextcloudScheduler.soon(context)
                    result.onSuccess { r ->
                        val parts = mutableListOf(trPlural(R.plurals.backup_done, r.changes, r.changes))
                        if (restored > 0) parts += trPlural(R.plurals.backup_connections_done, restored, restored)
                        val attached = connections?.connectors.orEmpty()
                            .any { it.type == ConnectorType.TMETRIC.name && ConnectionsBackup.connectorKey(it.id) in keys }
                        if (r.linksPending > 0 && !attached) parts += tr(R.string.backup_links_pending)
                        hasConnections = container.connectionsBackup.any()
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

/** Entschlüsselte Verbindungen einer Backup-Datei samt Auswahl für die Vorschau. */
internal class UnlockedConnections(val connections: BackupConnections, val items: List<RestoreItem>)

@Composable
internal fun ImportDialog(
    read: BackupRead.Ok,
    syncActive: Boolean,
    onUnlock: suspend (String) -> UnlockedConnections? = { null },
    onDismiss: () -> Unit,
    onImport: (ImportMode, Boolean, BackupConnections?, Set<String>) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val secure = read.file.secure
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    var unlocked by remember { mutableStateOf<UnlockedConnections?>(null) }
    var keys by remember { mutableStateOf(emptySet<String>()) }
    fun unlock() {
        busy = true
        scope.launch {
            val result = onUnlock(password)
            busy = false
            wrong = result == null
            if (result != null) {
                password = ""
                unlocked = result
                keys = result.items.filter { !it.exists }.map { it.key }.toSet()
            }
        }
    }
    fun import(mode: ImportMode, applySettings: Boolean) = onImport(mode, applySettings, unlocked?.connections, keys)
    val summary = remember(read) { BackupSummary.of(read.file) }
    var mode by remember { mutableStateOf(ImportMode.MERGE) }
    var applySettings by remember { mutableStateOf(summary.hasSettings) }
    var confirmReplace by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    fun day(ms: Long) = Fmt.date(Instant.ofEpochMilli(ms).atZone(zone).toLocalDate())

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = if (secure != null) SecureDialog else DialogProperties(),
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
                if (mode == ImportMode.REPLACE && (syncActive || (unlocked?.connections?.nextcloud?.syncData == true && ConnectionsBackup.NEXTCLOUD in keys))) {
                    Text(stringResource(R.string.backup_replace_sync_hint), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
                if (summary.hasSettings) {
                    CheckRow(applySettings, stringResource(R.string.backup_apply_settings)) { applySettings = it }
                }
                if (secure != null) {
                    val u = unlocked
                    if (u != null) {
                        ConnectionChoice(u.items, keys) { keys = it }
                    } else {
                        UnlockConnections(
                            supported = remember(secure) { BackupCrypto.supported(secure) },
                            password = password, onPassword = { password = it; wrong = false },
                            wrong = wrong, busy = busy, onUnlock = ::unlock,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    when {
                        // Passwort eingetippt, aber nicht bestätigt: nicht stillschweigend ohne Verbindungen einspielen.
                        unlocked == null && password.isNotEmpty() -> unlock()
                        mode == ImportMode.REPLACE -> confirmReplace = true
                        else -> import(mode, applySettings)
                    }
                },
            ) { Text(stringResource(R.string.backup_import)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )

    if (confirmReplace) {
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text(stringResource(R.string.backup_mode_replace)) },
            text = { Text(stringResource(R.string.backup_replace_confirm)) },
            confirmButton = {
                TextButton(onClick = { confirmReplace = false; import(ImportMode.REPLACE, applySettings) }) {
                    Text(stringResource(R.string.backup_replace_do), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

/** Passwortdialoge gegen Bildschirmfotos und die Vorschau in der App-Übersicht schützen. */
private val SecureDialog = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)

@Composable
private fun PasswordDialog(onDismiss: () -> Unit, onPassword: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = SecureDialog,
        title = { Text(stringResource(R.string.backup_password_title)) },
        text = { NewPassword(password, { password = it }, repeat, { repeat = it }, busy) },
        confirmButton = {
            TextButton(
                enabled = !busy && password.length >= BackupCrypto.MIN_PASSWORD && password == repeat,
                onClick = { busy = true; onPassword(password) },
            ) { Text(stringResource(R.string.backup_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.common_cancel)) } },
    )
}

/** Neues Passwort mit Wiederholung. */
@Composable
internal fun NewPassword(password: String, onPassword: (String) -> Unit, repeat: String, onRepeat: (String) -> Unit, busy: Boolean) {
    var show by remember { mutableStateOf(false) }
    val short = password.isNotEmpty() && password.length < BackupCrypto.MIN_PASSWORD
    val different = repeat.isNotEmpty() && repeat != password
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.backup_password_hint))
        PasswordField(
            password, onPassword, stringResource(R.string.backup_password), show, !busy, short,
            stringResource(R.string.backup_password_min, BackupCrypto.MIN_PASSWORD),
        )
        PasswordField(
            repeat, onRepeat, stringResource(R.string.backup_password_repeat), show, !busy, different,
            if (different) stringResource(R.string.backup_password_mismatch) else null,
        )
        CheckRow(show, stringResource(R.string.backup_password_show)) { show = it }
        if (busy) Text(stringResource(R.string.backup_encrypting), style = MaterialTheme.typography.bodySmall)
    }
}

/** Passwort für die Verbindungen in einer Backup-Datei abfragen. */
@Composable
internal fun UnlockConnections(
    supported: Boolean, password: String, onPassword: (String) -> Unit, wrong: Boolean, busy: Boolean, onUnlock: () -> Unit,
) {
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.backup_connections), style = MaterialTheme.typography.titleSmall)
        if (!supported) {
            Text(stringResource(R.string.backup_secure_unsupported), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        Text(stringResource(R.string.backup_secure_found), style = MaterialTheme.typography.bodySmall)
        var show by remember { mutableStateOf(false) }
        PasswordField(
            password, onPassword, stringResource(R.string.backup_password), show, !busy, wrong,
            if (wrong) stringResource(R.string.backup_password_wrong) else null,
        )
        CheckRow(show, stringResource(R.string.backup_password_show)) { show = it }
        OutlinedButton(onClick = onUnlock, enabled = !busy && password.isNotEmpty()) {
            Text(stringResource(if (busy) R.string.backup_decrypting else R.string.backup_unlock))
        }
    }
}

/** Auswahl der Verbindungen mit Zieladresse, damit eine untergeschobene Datei auffällt. */
@Composable
internal fun ConnectionChoice(items: List<RestoreItem>, keys: Set<String>, onKeys: (Set<String>) -> Unit) {
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.backup_connections), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.backup_connections_check), style = MaterialTheme.typography.bodySmall)
        items.forEach { item ->
            val name = if (item.kind == RestoreItem.Kind.COMMAND_TOKEN) stringResource(R.string.backup_command_token) else item.name
            val desc = listOfNotNull(
                item.target.ifEmpty { null },
                if (item.exists) stringResource(R.string.backup_connection_exists) else null,
            ).joinToString("\n")
            CheckRow(item.key in keys, name, desc.ifEmpty { null }, enabled = !item.exists) { on ->
                onKeys(if (on) keys + item.key else keys - item.key)
            }
        }
        if (keys.isNotEmpty()) {
            Text(stringResource(R.string.backup_connections_both), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PasswordField(
    value: String, onValue: (String) -> Unit, label: String, show: Boolean, enabled: Boolean, error: Boolean, hint: String?,
) {
    OutlinedTextField(
        value, onValue, label = { Text(label) }, singleLine = true, enabled = enabled, isError = error,
        supportingText = hint?.let { { Text(it) } },
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CheckRow(
    checked: Boolean, title: String, description: String? = null, modifier: Modifier = Modifier, enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, null, enabled = enabled)
        Column(Modifier.padding(start = 8.dp)) {
            Text(title)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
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
