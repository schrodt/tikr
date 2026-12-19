@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.tikr.ui

import app.tikr.data.ThemeMode
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.BuildConfig
import app.tikr.export.ExportFormat
import app.tikr.integration.ConnectorType
import kotlinx.coroutines.launch
import java.security.SecureRandom
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun SettingsScreen(onEditConnector: (String) -> Unit, onOpenNextcloud: () -> Unit = {}) {
    val container = LocalContainer.current
    val repo = container.repository
    val store = container.settings
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val settings by store.settings.collectAsStateWithLifecycle()
    val connectors by repo.observeConnectors().collectAsStateWithLifecycle(emptyList())
    val stats by repo.observeDeliveryStats().collectAsStateWithLifecycle(emptyList())

    var weeklyHours by remember { mutableStateOf(Fmt.decimal(settings.weeklyTargetMinutes / 60.0)) }
    var pendingSave by remember { mutableStateOf<Pair<ExportFormat, ByteArray>?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val p = pendingSave
        if (uri != null && p != null) scope.launch { ExportActions.save(context, uri, p.second) }
        pendingSave = null
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Einstellungen") }) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // ---------------------------------------------------------- Letzter Absturz
            var crash by remember { mutableStateOf(app.tikr.CrashLog.read(context)) }
            crash?.let { report ->
                Card(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Die App ist abgestürzt", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Es gibt einen Fehlerbericht vom letzten Absturz. Er enthält App-Version, Gerät und die " +
                                "technische Fehlermeldung, aber keine Einträge. Schick ihn gern mit, wenn du den Fehler meldest.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                                    .setType("text/plain")
                                    .putExtra(android.content.Intent.EXTRA_SUBJECT, "tikr Fehlerbericht")
                                    .putExtra(android.content.Intent.EXTRA_TEXT, report)
                                context.startActivity(android.content.Intent.createChooser(send, "Fehlerbericht teilen"))
                            }) { Text("Bericht teilen") }
                            TextButton(onClick = {
                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(report))
                                scope.launch { snackbar.showSnackbar("Fehlerbericht kopiert") }
                            }) { Text("Kopieren") }
                            TextButton(onClick = { app.tikr.CrashLog.clear(context); crash = null }) { Text("Verwerfen") }
                        }
                    }
                }
            }

            // ---------------------------------------------------------- Nextcloud
            val nc by container.nextcloudStore.settings.collectAsStateWithLifecycle()
            SectionHeader("Nextcloud")
            Card(Modifier.fillMaxWidth().clickable(onClick = onOpenNextcloud)) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        nc.account?.let { "Verbunden mit ${it.server.removePrefix("https://")}" } ?: "Nicht verbunden",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    val parts = buildList {
                        if (nc.calendarHref != null) add("Kalender „${nc.calendarName}“")
                        if (nc.uploadReports) add("Monatsberichte")
                        if (nc.syncData) add("Backup & Abgleich")
                    }
                    Text(
                        if (nc.account == null) "Kalender, Berichte und Backup in deiner Nextcloud einrichten"
                        else parts.joinToString(" · ").ifEmpty { "Noch nichts eingeschaltet" },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (nc.lastFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                    )
                }
            }

            // ---------------------------------------------------------- Schnittstellen
            SectionHeader("Schnittstellen")
            Text(
                "Jede Änderung an einem Eintrag wird als Ereignis an alle aktiven Schnittstellen gesendet. " +
                    "Ohne Netz wird gespeichert und später automatisch nachgeliefert.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
            Spacer(Modifier.height(8.dp))
            connectors.forEach { c ->
                val s = stats.firstOrNull { it.connectorId == c.id }
                val type = runCatching { ConnectorType.valueOf(c.type) }.getOrNull()
                Row(
                    Modifier.fillMaxWidth().clickable { onEditConnector(c.id) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.bodyLarge)
                        val status = buildList {
                            add(type?.label ?: c.type)
                            if (s != null) {
                                add("${s.done} gesendet")
                                if (s.pending > 0) add("${s.pending} offen")
                                if (s.failed > 0) add("${s.failed} fehlgeschlagen")
                            }
                        }.joinToString(" · ")
                        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        if (s != null && (s.pending > 0 || s.failed > 0) && s.lastError != null) {
                            Text(s.lastError, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error, maxLines = 2)
                        }
                    }
                    Switch(c.enabled, { on -> scope.launch { repo.saveConnector(c.copy(enabled = on)) } })
                }
                HorizontalDivider()
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ConnectorType.entries.filter { it.userCreatable }.forEach { t ->
                    OutlinedButton(onClick = { onEditConnector("new-${t.name}") }) {
                        Icon(Icons.Default.Add, null)
                        Text(t.label, Modifier.padding(start = 4.dp))
                    }
                }
            }
            if (stats.any { it.failed > 0 }) {
                TextButton(onClick = { scope.launch { repo.retryFailedDeliveries() } }) {
                    Icon(Icons.Default.Refresh, null)
                    Text("Fehlgeschlagene erneut senden", Modifier.padding(start = 4.dp))
                }
            }

            // ---------------------------------------------------------- Steuerung von außen
            SectionHeader("Steuerung durch andere Apps")
            Text(
                "Tasker, Automate & Co. können per Broadcast-Intent den Timer starten, stoppen oder Einträge anlegen. " +
                    "Paket: ${context.packageName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
            Spacer(Modifier.height(8.dp))
            Card(Modifier.fillMaxWidth()) {
                Text(
                    "app.tikr.action.START_TIMER\n" +
                        "app.tikr.action.STOP_TIMER\n" +
                        "app.tikr.action.TOGGLE_TIMER\n" +
                        "app.tikr.action.TOGGLE_PAUSE\n" +
                        "app.tikr.action.ADD_ENTRY\n\n" +
                        "Extras: project, note, tags, billable, token\n" +
                        "ADD_ENTRY: start, end, break_minutes",
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = settings.commandToken,
                onValueChange = { v -> store.update { it.copy(commandToken = v.trim()) } },
                label = { Text("Token für Befehle (leer = keine Prüfung)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row {
                TextButton(onClick = {
                    val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
                    val token = bytes.joinToString("") { "%02x".format(it) }
                    store.update { it.copy(commandToken = token) }
                }) { Text("Token erzeugen") }
                if (settings.commandToken.isNotEmpty()) {
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(settings.commandToken))
                        scope.launch { snackbar.showSnackbar("Token kopiert") }
                    }) { Text("Kopieren") }
                }
            }

            // ---------------------------------------------------------- Arbeitszeit
            SectionHeader("Arbeitszeit")
            OutlinedTextField(
                value = weeklyHours,
                onValueChange = { v ->
                    weeklyHours = v.filter { it.isDigit() || it == ',' || it == '.' }
                    weeklyHours.replace(',', '.').toDoubleOrNull()?.let { h ->
                        store.update { it.copy(weeklyTargetMinutes = (h * 60).toInt().coerceIn(0, 168 * 60)) }
                    }
                },
                label = { Text("Sollstunden pro Woche") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Arbeitstage", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DayOfWeek.entries.forEach { d ->
                    FilterChip(
                        selected = d in settings.workdays,
                        onClick = {
                            store.update {
                                it.copy(workdays = if (d in it.workdays) it.workdays - d else it.workdays + d)
                            }
                        },
                        label = { Text(d.getDisplayName(TextStyle.SHORT, Locale.GERMANY)) },
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Gesetzliche Pausen ergänzen")
                    Text("Beim Gehen: 30 min ab 6 h, 45 min ab 9 h Arbeit (ArbZG § 4)",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                }
                Switch(settings.autoLegalBreaks, { on -> store.update { it.copy(autoLegalBreaks = on) } })
            }
            OutlinedTextField(
                value = settings.reportName,
                onValueChange = { v -> store.update { it.copy(reportName = v) } },
                label = { Text("Name auf Berichten") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Laufenden Timer als Benachrichtigung zeigen", Modifier.weight(1f))
                Switch(settings.showTimerNotification, { on -> store.update { it.copy(showTimerNotification = on) } })
            }

            // ---------------------------------------------------------- Export
            SectionHeader("Darstellung")
            Text("Design", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val modes = listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Hell", ThemeMode.DARK to "Dunkel")
                modes.forEachIndexed { i, (mode, label) ->
                    SegmentedButton(
                        selected = settings.themeMode == mode,
                        onClick = { store.update { it.copy(themeMode = mode) } },
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                    ) { Text(label) }
                }
            }
            Text(
                "„System“ folgt der Einstellung des Geräts für den hellen oder dunklen Modus.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp).toggleable(
                        value = settings.dynamicColors, role = Role.Switch,
                        onValueChange = { on -> store.update { it.copy(dynamicColors = on) } },
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Systemfarben")
                        Text(
                            "Farben aus dem Hintergrundbild übernehmen statt der tikr-Farben.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    Switch(settings.dynamicColors, onCheckedChange = null)
                }
            }

            SectionHeader("Alle Daten exportieren")
            ExportFormat.entries.forEach { format ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(format.label, Modifier.weight(1f))
                    OutlinedButton(onClick = {
                        scope.launch {
                            ExportActions.share(context, container.exporter.render(format, null, null), format, "tikr")
                        }
                    }) { Icon(Icons.Default.Share, "Teilen") }
                    OutlinedButton(onClick = {
                        scope.launch {
                            pendingSave = format to container.exporter.render(format, null, null)
                            saveLauncher.launch("tikr.${format.extension}")
                        }
                    }) { Icon(Icons.Default.Save, "Speichern") }
                }
            }

            SectionHeader("Info")
            Text(
                "Version ${BuildConfig.VERSION_NAME}\nGeräte-ID: ${settings.deviceId}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}
