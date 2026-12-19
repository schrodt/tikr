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
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Schedule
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

/** Bereiche der Optionen; jeder öffnet eine eigene Seite. */
enum class SettingsSection(val route: String, val title: String) {
    WORK("arbeitszeit", "Arbeitszeit"),
    LOOK("darstellung", "Darstellung"),
    DATA("daten", "Daten & Export"),
    ADVANCED("erweitert", "Erweitert"),
    INFO("info", "Info"),
    ;

    companion object {
        fun of(route: String?) = entries.firstOrNull { it.route == route }
    }
}

/** Übersicht der Optionen: kurze Liste mit dem aktuellen Stand, ein Tipp öffnet die Unterseite. */
@Composable
fun SettingsScreen(
    onOpenSection: (SettingsSection) -> Unit = {},
    onOpenNextcloud: () -> Unit = {},
    onEditConnector: (String) -> Unit = {},
) {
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
    val nc by container.nextcloudStore.settings.collectAsStateWithLifecycle()

    Scaffold(topBar = { TopAppBar(title = { Text("Einstellungen") }) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            Column(Modifier.padding(horizontal = 16.dp)) {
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

            }
            Spacer(Modifier.height(8.dp))

            // Arbeitszeit
            val days = DayOfWeek.entries.filter { it in settings.workdays }
            SettingsRow(
                Icons.Default.Schedule, "Arbeitszeit",
                listOfNotNull(
                    "${Fmt.decimal(settings.weeklyTargetMinutes / 60.0).removeSuffix(",00").removeSuffix(".00")} h pro Woche",
                    workdayLabel(days),
                    if (settings.autoLegalBreaks) "gesetzliche Pausen" else null,
                    if (settings.minEntryMinutes != 1) {
                        if (settings.minEntryMinutes == 0) "kurze Einträge behalten" else "mind. ${settings.minEntryMinutes} min"
                    } else null,
                ).joinToString(" · "),
            ) { onOpenSection(SettingsSection.WORK) }

            // Nextcloud
            SettingsRow(
                Icons.Default.Cloud, "Nextcloud",
                nc.account?.let { "Verbunden · ${it.server.removePrefix("https://")}" } ?: "Nicht verbunden",
                error = nc.account != null && nc.lastFailed,
                onClick = onOpenNextcloud,
            )

            // TMetric
            val tmetric = connectors.firstOrNull { it.type == ConnectorType.TMETRIC.name }
            val tmStats = tmetric?.let { c -> stats.firstOrNull { it.connectorId == c.id } }
            val tmActive = rememberTMetricConfig()
            val tmConfig = tmetric?.let { runCatching { app.tikr.integration.PayloadJson.decodeFromString(app.tikr.tmetric.TMetricConfig.serializer(), it.configJson) }.getOrNull() }
            SettingsRow(
                Icons.Default.Timer, "TMetric",
                when {
                    tmetric == null -> "Nicht eingerichtet"
                    !tmetric.enabled -> "Ausgeschaltet"
                    tmStats != null && tmStats.failed > 0 -> "${tmStats.failed} Übertragungen fehlgeschlagen"
                    else -> listOfNotNull(
                        "Verbunden",
                        if (tmConfig?.pullTimer == true) "Timer wird übernommen" else null,
                        when (val n = tmActive?.unmatched?.size ?: 0) {
                            0 -> null
                            1 -> "1 Projekt ohne Zuordnung"
                            else -> "$n Projekte ohne Zuordnung"
                        },
                    ).joinToString(" · ")
                },
                error = tmStats != null && tmStats.failed > 0,
            ) { onEditConnector(tmetric?.id ?: "new-${ConnectorType.TMETRIC.name}") }

            // Darstellung
            SettingsRow(
                Icons.Default.Palette, "Darstellung",
                listOf(
                    when (settings.themeMode) { ThemeMode.SYSTEM -> "System"; ThemeMode.LIGHT -> "Hell"; ThemeMode.DARK -> "Dunkel" },
                    if (settings.dynamicColors && android.os.Build.VERSION.SDK_INT >= 31) "Systemfarben" else "tikr-Farben",
                ).joinToString(" · "),
            ) { onOpenSection(SettingsSection.LOOK) }

            SettingsRow(Icons.Default.Download, "Daten & Export", "CSV, JSON, iCal · Name auf Berichten") {
                onOpenSection(SettingsSection.DATA)
            }

            // Erweitert
            val others = connectors.filter { it.type != ConnectorType.TMETRIC.name }
            val failed = stats.filter { st -> others.any { it.id == st.connectorId } }.sumOf { it.failed }
            SettingsRow(
                Icons.Default.Tune, "Erweitert",
                listOf(
                    when (others.size) { 0 -> "Keine Webhooks"; 1 -> "1 Schnittstelle"; else -> "${others.size} Schnittstellen" },
                    if (settings.commandToken.isNotEmpty()) "Befehle mit Token" else "Steuerung durch andere Apps",
                ).joinToString(" · ") + if (failed > 0) " · $failed fehlgeschlagen" else "",
                error = failed > 0,
            ) { onOpenSection(SettingsSection.ADVANCED) }

            SettingsRow(Icons.Default.Info, "Info", "Version ${BuildConfig.VERSION_NAME}") {
                onOpenSection(SettingsSection.INFO)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun workdayLabel(days: List<DayOfWeek>): String {
    if (days.isEmpty()) return "keine Arbeitstage"
    val short = { d: DayOfWeek -> d.getDisplayName(TextStyle.SHORT, Locale.GERMANY).removeSuffix(".") }
    val contiguous = days.zipWithNext().all { (a, b) -> b.value == a.value + 1 }
    return if (contiguous && days.size > 2) "${short(days.first())}–${short(days.last())}" else days.joinToString(", ") { short(it) }
}

@Composable
private fun SettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    summary: String,
    error: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                maxLines = 2,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
    }
}

/** Unterseite der Optionen. */
@Composable
fun SettingsSectionScreen(
    section: SettingsSection,
    onBack: () -> Unit,
    onEditConnector: (String) -> Unit = {},
) {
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
    var minEntry by remember { mutableStateOf(settings.minEntryMinutes.toString()) }
    var pendingSave by remember { mutableStateOf<Pair<ExportFormat, ByteArray>?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val p = pendingSave
        if (uri != null && p != null) scope.launch { ExportActions.save(context, uri, p.second) }
        pendingSave = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(section.title) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            when (section) {
                SettingsSection.WORK -> {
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
                            value = minEntry,
                            onValueChange = { v ->
                                minEntry = v.filter { it.isDigit() }.take(3)
                                minEntry.toIntOrNull()?.let { m ->
                                    store.update { it.copy(minEntryMinutes = m.coerceIn(0, MaxMinEntryMinutes)) }
                                }
                            },
                            label = { Text("Mindestdauer für Timer-Einträge") },
                            suffix = { Text("min") },
                            supportingText = {
                                val m = minEntry.toIntOrNull()
                                Text(
                                    when {
                                        m == null -> "Bitte eine Zahl eingeben"
                                        m > MaxMinEntryMinutes -> "Höchstens $MaxMinEntryMinutes Minuten"
                                        m == 0 -> "Kurze Einträge werden nie verworfen."
                                        else -> "Kürzere Einträge aus dem Timer werden beim Stoppen oder Wechseln verworfen " +
                                            "(Arbeitszeit ohne Pausen). Von Hand angelegte Einträge sind nicht betroffen. 0 = aus."
                                    },
                                )
                            },
                            isError = minEntry.toIntOrNull().let { it == null || it > MaxMinEntryMinutes },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                }

                SettingsSection.LOOK -> {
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

                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Laufenden Timer als Benachrichtigung zeigen", Modifier.weight(1f))
                            Switch(settings.showTimerNotification, { on -> store.update { it.copy(showTimerNotification = on) } })
                        }

                }

                SettingsSection.DATA -> {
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

                        OutlinedTextField(
                            value = settings.reportName,
                            onValueChange = { v -> store.update { it.copy(reportName = v) } },
                            label = { Text("Name auf Berichten") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                }

                SettingsSection.ADVANCED -> {
                    SectionHeader("Webhooks und Broadcasts")
                        Text(
                            "Webhooks und Broadcasts bekommen jede Änderung an einem Eintrag als Ereignis, z. B. für den eigenen Server, " +
                                "n8n oder Tasker. Ohne Netz wird gespeichert und später automatisch nachgeliefert.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        Spacer(Modifier.height(8.dp))
                        connectors.filter { it.type != ConnectorType.TMETRIC.name }.forEach { c ->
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
                            ConnectorType.entries.filter { it.userCreatable && it != ConnectorType.TMETRIC }.forEach { t ->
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

                }

                SettingsSection.INFO -> {
                    Spacer(Modifier.height(16.dp))
                    Text("tikr ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Geräte-ID: ${settings.deviceId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/** Obergrenze für die Mindestdauer von Timer-Einträgen. */
private const val MaxMinEntryMinutes = 60
