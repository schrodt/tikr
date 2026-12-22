@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.tikr.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Hub
import app.tikr.health.Problems
import app.tikr.health.ProblemTarget
import app.tikr.health.Problem
import app.tikr.data.ColorVision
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
import androidx.compose.foundation.layout.width
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.BuildConfig
import app.tikr.R
import app.tikr.i18n.Lang
import app.tikr.i18n.tr
import app.tikr.export.ExportFormat
import app.tikr.integration.ConnectorType
import kotlinx.coroutines.launch
import java.security.SecureRandom
import java.time.DayOfWeek
import java.time.format.TextStyle

/** Bereiche der Optionen; jeder öffnet eine eigene Seite. */
enum class SettingsSection(val route: String, @StringRes val title: Int) {
    WORK("arbeitszeit", R.string.settings_section_work),
    CONNECTIONS("verbindungen", R.string.settings_section_connections),
    SERVERS("eigener-server", R.string.srv_title),
    CALENDARS("kalender", R.string.cal_title),
    CONTROL("steuerung", R.string.settings_adv_control),
    LOOK("darstellung", R.string.settings_section_look),
    DATA("daten", R.string.settings_section_data),
    INFO("info", R.string.settings_section_info),
    ;

    companion object {
        /** „erweitert“ war bis 0.6 die Seite mit Webhooks und Steuerung. */
        fun of(route: String?) = if (route == "erweitert") CONNECTIONS else entries.firstOrNull { it.route == route }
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
    val problems by remember { Problems.observe(context, container) }.collectAsStateWithLifecycle(emptyList())

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.settings_title), Modifier.heading()) }) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                ProblemsCard(
                    problems = problems,
                    onOpen = { p ->
                        when (p.target) {
                            ProblemTarget.NEXTCLOUD -> onOpenNextcloud()
                            ProblemTarget.TMETRIC, ProblemTarget.CONNECTOR -> p.connectorId?.let(onEditConnector)
                            ProblemTarget.CRASH -> Unit
                        }
                    },
                )
            }
            Spacer(Modifier.height(8.dp))

            // Arbeitszeit
            val days = DayOfWeek.entries.filter { it in settings.workdays }
            SettingsRow(
                Icons.Default.Schedule, stringResource(R.string.settings_section_work),
                listOfNotNull(
                    stringResource(
                        R.string.settings_work_hours_per_week,
                        Fmt.decimal(settings.weeklyTargetMinutes / 60.0).removeSuffix(",00").removeSuffix(".00"),
                    ),
                    workdayLabel(days),
                    if (settings.autoLegalBreaks) stringResource(R.string.settings_work_legal_breaks) else null,
                    if (settings.minEntryMinutes != 1) {
                        if (settings.minEntryMinutes == 0) stringResource(R.string.settings_work_keep_short)
                        else stringResource(R.string.settings_work_min_entry, settings.minEntryMinutes)
                    } else null,
                ).joinToString(" · "),
            ) { onOpenSection(SettingsSection.WORK) }

            // Verbindungen
            val connectionProblems = problems.filter { it.target != ProblemTarget.CRASH }
            val others = connectors.filter { it.type != ConnectorType.TMETRIC.name && it.type != ConnectorType.NEXTCLOUD_CALENDAR.name }
            SettingsRow(
                Icons.Default.Hub, stringResource(R.string.settings_section_connections),
                listOfNotNull(
                    if (connectionProblems.isNotEmpty()) pluralStringResource(R.plurals.problems_title, connectionProblems.size, connectionProblems.size) else null,
                    if (nc.connected) "Nextcloud" else null,
                    if (connectors.any { it.type == ConnectorType.TMETRIC.name && it.enabled }) "TMetric" else null,
                    if (others.isNotEmpty()) pluralStringResource(R.plurals.settings_adv_integrations, others.size, others.size) else null,
                ).ifEmpty { listOf(stringResource(R.string.settings_conn_none)) }.joinToString(" · "),
                error = connectionProblems.isNotEmpty(),
            ) { onOpenSection(SettingsSection.CONNECTIONS) }

            // Darstellung
            SettingsRow(
                Icons.Default.Palette, stringResource(R.string.settings_section_look),
                listOfNotNull(
                    stringResource(themeLabel(settings.themeMode)),
                    stringResource(
                        if (settings.dynamicColors && android.os.Build.VERSION.SDK_INT >= 31) R.string.settings_dynamic_colors
                        else R.string.settings_tikr_colors,
                    ),
                    stringResource(R.string.a11y_summary).takeIf {
                        settings.colorVision != ColorVision.STANDARD || settings.highContrast || settings.vibrate
                    },
                    // Sprache nur nennen, wenn sie vom Gerät abweicht.
                    app.tikr.i18n.Lang.chosen(context).takeIf { it.isNotEmpty() }?.let { languageName(it) },
                ).joinToString(" · "),
            ) { onOpenSection(SettingsSection.LOOK) }

            SettingsRow(
                Icons.Default.Download, stringResource(R.string.settings_section_data), stringResource(R.string.settings_data_summary),
            ) {
                onOpenSection(SettingsSection.DATA)
            }

            SettingsRow(
                Icons.Default.Info, stringResource(R.string.settings_section_info),
                stringResource(R.string.settings_info_version, BuildConfig.VERSION_NAME),
            ) {
                onOpenSection(SettingsSection.INFO)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun workdayLabel(days: List<DayOfWeek>): String {
    if (days.isEmpty()) return tr(R.string.settings_no_workdays)
    val short = { d: DayOfWeek -> Fmt.weekdayShort(d) }
    val contiguous = days.zipWithNext().all { (a, b) -> b.value == a.value + 1 }
    return if (contiguous && days.size > 2) "${short(days.first())}–${short(days.last())}" else days.joinToString(", ") { short(it) }
}

@Composable
private fun SettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    summary: String,
    error: Boolean = false,
    inset: androidx.compose.ui.unit.Dp = 16.dp,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = inset, vertical = 14.dp),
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
    onOpenNextcloud: () -> Unit = {},
    onOpenSection: (SettingsSection) -> Unit = {},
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
    val problems by remember { Problems.observe(context, container) }.collectAsStateWithLifecycle(emptyList())
    var showAdd by remember { mutableStateOf(false) }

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
                title = { Text(stringResource(section.title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) } },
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
                            label = { Text(stringResource(R.string.settings_weekly_target)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(stringResource(R.string.settings_workdays), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DayOfWeek.entries.forEach { d ->
                                FilterChip(
                                    selected = d in settings.workdays,
                                    onClick = {
                                        store.update {
                                            it.copy(workdays = if (d in it.workdays) it.workdays - d else it.workdays + d)
                                        }
                                    },
                                    label = { Text(d.getDisplayName(TextStyle.SHORT, Fmt.locale)) },
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.settings_legal_breaks))
                                Text(stringResource(R.string.settings_legal_breaks_hint),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                            }
                            Switch(settings.autoLegalBreaks, { on -> store.update { it.copy(autoLegalBreaks = on) } })
                        }
                        DaysOffSetting()
                        OutlinedTextField(
                            value = minEntry,
                            onValueChange = { v ->
                                minEntry = v.filter { it.isDigit() }.take(3)
                                minEntry.toIntOrNull()?.let { m ->
                                    store.update { it.copy(minEntryMinutes = m.coerceIn(0, MaxMinEntryMinutes)) }
                                }
                            },
                            label = { Text(stringResource(R.string.settings_min_entry)) },
                            suffix = { Text(stringResource(R.string.settings_min_unit)) },
                            supportingText = {
                                val m = minEntry.toIntOrNull()
                                Text(
                                    when {
                                        m == null -> stringResource(R.string.settings_enter_number)
                                        m > MaxMinEntryMinutes -> stringResource(R.string.settings_min_entry_max, MaxMinEntryMinutes)
                                        m == 0 -> stringResource(R.string.settings_min_entry_zero)
                                        else -> stringResource(R.string.settings_min_entry_hint)
                                    },
                                )
                            },
                            isError = minEntry.toIntOrNull().let { it == null || it > MaxMinEntryMinutes },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                        ReminderSettings()
                }

                SettingsSection.LOOK -> {
                        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            val modes = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)
                            modes.forEachIndexed { i, mode ->
                                SegmentedButton(
                                    selected = settings.themeMode == mode,
                                    onClick = { store.update { it.copy(themeMode = mode) } },
                                    shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                                ) { Text(stringResource(themeLabel(mode))) }
                            }
                        }
                        Text(
                            stringResource(R.string.settings_theme_hint),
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
                                    Text(stringResource(R.string.settings_dynamic_colors))
                                    Text(
                                        stringResource(R.string.settings_dynamic_colors_hint),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                                    )
                                }
                                Switch(settings.dynamicColors, onCheckedChange = null)
                            }
                        }

                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.settings_timer_notification), Modifier.weight(1f))
                            Switch(settings.showTimerNotification, { on -> store.update { it.copy(showTimerNotification = on) } })
                        }

                        Row(
                            Modifier.fillMaxWidth()
                                .toggleable(settings.decimalHours, role = Role.Switch) { on -> store.update { it.copy(decimalHours = on) } }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.settings_decimal_hours))
                                Text(
                                    stringResource(R.string.settings_decimal_hours_hint),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Switch(settings.decimalHours, onCheckedChange = null)
                        }

                        LanguageSetting()

                        AccessibilitySetting(settings.colorVision, settings.highContrast, settings.vibrate,
                            onVision = { v -> store.update { it.copy(colorVision = v) } },
                            onContrast = { on -> store.update { it.copy(highContrast = on) } },
                            onVibrate = { on -> store.update { it.copy(vibrate = on) } })

                }

                SettingsSection.DATA -> {
                    SectionHeader(stringResource(R.string.settings_export_all))
                        ExportFormat.entries.forEach { format ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(format.label, Modifier.weight(1f))
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        ExportActions.share(context, container.exporter.render(format, null, null, includePrivate = true), format, "tikr")
                                    }
                                }) { Icon(Icons.Default.Share, stringResource(R.string.export_share)) }
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        pendingSave = format to container.exporter.render(format, null, null, includePrivate = true)
                                        saveLauncher.launch("tikr.${format.extension}")
                                    }
                                }) { Icon(Icons.Default.Save, stringResource(R.string.common_save)) }
                            }
                        }

                        OutlinedTextField(
                            value = settings.reportName,
                            onValueChange = { v -> store.update { it.copy(reportName = v) } },
                            label = { Text(stringResource(R.string.settings_report_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )

                        Spacer(Modifier.height(16.dp))
                        BackupSection()
                }

                SettingsSection.CONNECTIONS -> {
                    val servers = connectors.filter(app.tikr.integration.OwnServer::isOwnServer)
                    val others = connectors.filter {
                        it.type != ConnectorType.TMETRIC.name && it.type != ConnectorType.NEXTCLOUD_CALENDAR.name &&
                            it !in servers
                    }
                    // Nextcloud
                    SettingsRow(
                        Icons.Default.Cloud, "Nextcloud",
                        problems.filter { it.target == ProblemTarget.NEXTCLOUD }.takeIf { it.isNotEmpty() }?.joinToString(" · ") { it.text }
                            ?: nc.account?.let { stringResource(R.string.settings_nc_connected, it.server.removePrefix("https://")) }
                            ?: stringResource(R.string.settings_nc_not_connected),
                        error = nc.account != null && (nc.lastFailed || problems.any { it.target == ProblemTarget.NEXTCLOUD }),
                        inset = 0.dp,
                        onClick = onOpenNextcloud,
                    )

                    // TMetric
                    val tmetric = connectors.firstOrNull { it.type == ConnectorType.TMETRIC.name }
                    val tmStats = tmetric?.let { c -> stats.firstOrNull { it.connectorId == c.id } }
                    val tmActive = rememberTMetricConfig()
                    val tmConfig = tmetric?.let { runCatching { app.tikr.integration.PayloadJson.decodeFromString(app.tikr.tmetric.TMetricConfig.serializer(), it.configJson) }.getOrNull() }
                    val tmProblems = problems.filter { it.target == ProblemTarget.TMETRIC && it.notify }
                    SettingsRow(
                        Icons.Default.Timer, "TMetric",
                        when {
                            tmetric == null -> stringResource(R.string.settings_tm_not_set_up)
                            !tmetric.enabled -> stringResource(R.string.settings_tm_off)
                            tmProblems.isNotEmpty() -> tmProblems.joinToString(" · ") { it.text }
                            tmStats != null && tmStats.failed > 0 ->
                                pluralStringResource(R.plurals.settings_tm_failed, tmStats.failed, tmStats.failed)
                            else -> listOfNotNull(
                                stringResource(R.string.settings_connected),
                                if (tmConfig?.pullTimer == true) stringResource(R.string.settings_tm_pull_timer) else null,
                                when (val n = tmActive?.unmatched?.size ?: 0) {
                                    0 -> null
                                    else -> pluralStringResource(R.plurals.settings_tm_unmatched, n, n)
                                },
                            ).joinToString(" · ")
                        },
                        error = problems.any { it.target == ProblemTarget.TMETRIC },
                        inset = 0.dp,
                    ) { onEditConnector(tmetric?.id ?: "new-${ConnectorType.TMETRIC.name}") }
                    HorizontalDivider()

                    // Kalender (Gerät, CalDAV, Verweis auf Nextcloud)
                    val (calSummary, calError) = calendarSummary()
                    SettingsRow(Icons.Default.EventAvailable, stringResource(R.string.cal_title), calSummary, error = calError, inset = 0.dp) {
                        onOpenSection(SettingsSection.CALENDARS)
                    }
                    HorizontalDivider()

                    // Eigener Server (beliebig viele)
                    val serverIds = servers.map { it.id }.toSet()
                    SettingsRow(
                        Icons.Default.Dns, stringResource(R.string.srv_title),
                        problems.filter { it.connectorId in serverIds }.takeIf { it.isNotEmpty() }?.joinToString(" · ") { it.line }
                            ?: ownServerSummary(servers, stats),
                        error = problems.any { it.connectorId in serverIds },
                        inset = 0.dp,
                    ) { onOpenSection(SettingsSection.SERVERS) }
                    HorizontalDivider()

                    SectionHeader(stringResource(R.string.conn_section_other))
                        Text(
                            stringResource(R.string.settings_webhooks_text),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        Spacer(Modifier.height(8.dp))
                        others.forEach { c ->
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
                                            add(stringResource(R.string.settings_sent_count, s.done))
                                            if (s.pending > 0) add(stringResource(R.string.settings_pending_count, s.pending))
                                            if (s.failed > 0) add(stringResource(R.string.settings_failed_count, s.failed))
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
                        if (stats.any { it.failed > 0 }) {
                            TextButton(onClick = { scope.launch { repo.retryFailedDeliveries() } }) {
                                Icon(Icons.Default.Refresh, null)
                                Text(stringResource(R.string.settings_retry_failed), Modifier.padding(start = 4.dp))
                            }
                        }
                    // Die Liste endet schon mit einer Trennlinie.
                    if (others.isEmpty() && stats.none { it.failed > 0 }) HorizontalDivider(Modifier.padding(top = 8.dp))
                    SettingsRow(
                        Icons.Default.SettingsRemote, stringResource(R.string.settings_adv_control),
                        stringResource(
                            when {
                                settings.commandTokenMissing -> R.string.settings_token_missing_short
                                settings.commandToken.isNotEmpty() -> R.string.settings_adv_token
                                else -> R.string.settings_control_no_token
                            },
                        ),
                        inset = 0.dp,
                    ) { onOpenSection(SettingsSection.CONTROL) }
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Add, null)
                        Text(stringResource(R.string.conn_add), Modifier.padding(start = 4.dp))
                    }

                    SectionHeader(stringResource(R.string.problems_section))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_notify_problems), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.settings_notify_problems_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                        Switch(settings.notifyProblems, { on -> store.update { it.copy(notifyProblems = on) } })
                    }

                    if (showAdd) {
                        val tmSetUp = connectors.any { it.type == ConnectorType.TMETRIC.name }
                        AddConnectionDialog(
                            nextcloudConnected = nc.connected,
                            tmetricSetUp = tmSetUp,
                            overviewSetUp = connectors.any { it.type == ConnectorType.PROJECT_OVERVIEW.name },
                            onDismiss = { showAdd = false },
                            onPick = { choice ->
                                showAdd = false
                                when (choice) {
                                    null -> onOpenNextcloud()
                                    AddChoice.Server -> onEditConnector(SERVER_NEW)
                                    AddChoice.Calendar -> onOpenSection(SettingsSection.CALENDARS)
                                    is AddChoice.Type -> onEditConnector("new-${choice.type.name}")
                                }
                            },
                        )
                    }
                }

                SettingsSection.CALENDARS -> CalendarSourcesSection(onOpenNextcloud = onOpenNextcloud, onOpen = onEditConnector)

                SettingsSection.SERVERS -> OwnServerSection(onEditServer = { onEditConnector(if (it == "new") SERVER_NEW else it) })

                SettingsSection.CONTROL -> {
                    Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.settings_control_text, context.packageName),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        Spacer(Modifier.height(8.dp))
                        Card(Modifier.fillMaxWidth(), border = hcBorderStroke()) {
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
                            label = { Text(stringResource(R.string.settings_token)) },
                            supportingText = if (settings.commandToken.isNotEmpty()) null else {
                                { Text(stringResource(if (settings.commandTokenMissing) R.string.settings_token_missing else R.string.settings_control_open), color = MaterialTheme.colorScheme.error) }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row {
                            TextButton(onClick = {
                                val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
                                val token = bytes.joinToString("") { "%02x".format(it) }
                                store.update { it.copy(commandToken = token) }
                            }) { Text(stringResource(R.string.settings_token_generate)) }
                            if (settings.commandTokenMissing) {
                                TextButton(onClick = { store.update { it.copy(commandTokenMissing = false) } }) {
                                    Text(stringResource(R.string.settings_token_none))
                                }
                            }
                            if (settings.commandToken.isNotEmpty()) {
                                TextButton(onClick = {
                                    clipboard.setText(AnnotatedString(settings.commandToken))
                                    scope.launch { snackbar.showSnackbar(tr(R.string.settings_token_copied)) }
                                }) { Text(stringResource(R.string.settings_copy)) }
                            }
                        }

                }

                SettingsSection.INFO -> {
                    Spacer(Modifier.height(16.dp))
                    AboutSection(settings.deviceId)
                    Spacer(Modifier.height(12.dp))
                    UpdateSettings()
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/** Obergrenze für die Mindestdauer von Timer-Einträgen. */
private const val MaxMinEntryMinutes = 60

@StringRes
private fun themeLabel(mode: ThemeMode): Int = when (mode) {
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
}

/** Sprachnamen in der eigenen Sprache; neue Sprachen hier und in [Lang.SUPPORTED] ergänzen. */
private val LanguageNames = mapOf(
    "de" to R.string.settings_language_name_de,
    "en" to R.string.settings_language_name_en,
    "es" to R.string.settings_language_name_es,
    "fr" to R.string.settings_language_name_fr,
    "it" to R.string.settings_language_name_it,
    "nl" to R.string.settings_language_name_nl,
    "pl" to R.string.settings_language_name_pl,
    "pt" to R.string.settings_language_name_pt,
    "tr" to R.string.settings_language_name_tr,
    "uk" to R.string.settings_language_name_uk,
    "zh-Hans" to R.string.settings_language_name_zh_hans,
    "zh-Hant" to R.string.settings_language_name_zh_hant,
)

private fun languageName(tag: String): String {
    val locale = java.util.Locale.forLanguageTag(tag)
    return (LanguageNames[tag] ?: LanguageNames[locale.language])?.let { tr(it) } ?: locale.getDisplayName(locale)
}

/** Auswahl der App-Sprache: wie das Gerät oder eine der übersetzten Sprachen. */
@Composable
private fun LanguageSetting() {
    val context = LocalContext.current
    val system = stringResource(R.string.settings_language_system)
    val current = remember { Lang.chosen(context) }
    val options = listOf("") + Lang.SUPPORTED
    SimpleDropdown(
        label = stringResource(R.string.settings_language),
        options = options,
        // Aus den Android-Einstellungen kann auch z. B. "de-DE" kommen.
        selected = Lang.supportedTag(current),
        optionLabel = { tag -> if (tag.isEmpty()) system else languageName(tag) },
        onSelect = { tag ->
            if (tag != current) {
                Lang.set(context, tag)
                // Ab Android 13 erstellt das System die Activity selbst neu.
                if (android.os.Build.VERSION.SDK_INT < 33) (context as? android.app.Activity)?.recreate()
            }
        },
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    )
}


/** Was im Dialog „Verbindung hinzufügen“ gewählt wurde; `null` steht für Nextcloud (eigene Seite). */
sealed interface AddChoice {
    data object Server : AddChoice
    data object Calendar : AddChoice
    data class Type(val type: ConnectorType) : AddChoice
}

/** Ziel für `onEditConnector`, das einen neuen eigenen Server anlegt. */
const val SERVER_NEW = "server-new"

/** Auswahl beim Hinzufügen einer Verbindung. `null` steht für Nextcloud (eigene Seite). */
@Composable
private fun AddConnectionDialog(
    nextcloudConnected: Boolean,
    tmetricSetUp: Boolean,
    overviewSetUp: Boolean,
    onDismiss: () -> Unit,
    onPick: (AddChoice?) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.conn_add_title)) },
        text = {
            Column {
                @Composable
                fun option(title: String, text: String, pick: () -> Unit) {
                    Column(Modifier.fillMaxWidth().clickable(onClick = pick).padding(vertical = 10.dp)) {
                        Text(title, style = MaterialTheme.typography.bodyLarge)
                        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    }
                }
                if (!nextcloudConnected) option("Nextcloud", stringResource(R.string.conn_add_nextcloud)) { onPick(null) }
                if (!tmetricSetUp) option(ConnectorType.TMETRIC.label, ConnectorType.TMETRIC.description) { onPick(AddChoice.Type(ConnectorType.TMETRIC)) }
                option(stringResource(R.string.cal_title), stringResource(R.string.cal_add_desc)) { onPick(AddChoice.Calendar) }
                option(stringResource(R.string.srv_title), stringResource(R.string.srv_add_desc)) { onPick(AddChoice.Server) }
                ConnectorType.entries
                    .filter { it.userCreatable && it != ConnectorType.TMETRIC && !(overviewSetUp && it == ConnectorType.PROJECT_OVERVIEW) }
                    .forEach { t -> option(t.label, t.description) { onPick(AddChoice.Type(t)) } }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

/**
 * Gesammelte Hinweise oben in den Optionen. Ein Tipp auf eine Zeile springt zur passenden Seite;
 * der Absturzbericht behält seine Knöpfe zum Teilen, Kopieren und Verwerfen.
 */
@Composable
private fun ProblemsCard(problems: List<Problem>, onOpen: (Problem) -> Unit) {
    if (problems.isEmpty()) return
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    Card(
        border = hcBorderStroke(),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                Text(
                    pluralStringResource(R.plurals.problems_title, problems.size, problems.size),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            problems.forEach { p ->
                if (p.target == ProblemTarget.CRASH) {
                    val report = app.tikr.CrashLog.read(context) ?: return@forEach
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(p.line, style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(R.string.settings_crash_text), style = MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                                    .setType("text/plain")
                                    .putExtra(android.content.Intent.EXTRA_SUBJECT, tr(R.string.settings_crash_subject))
                                    .putExtra(android.content.Intent.EXTRA_TEXT, report)
                                context.startActivity(android.content.Intent.createChooser(send, tr(R.string.settings_crash_share_chooser)))
                            }) { Text(stringResource(R.string.settings_crash_share)) }
                            TextButton(onClick = {
                                clipboard.setText(AnnotatedString(report))
                                scope.launch { snackbar.showSnackbar(tr(R.string.settings_crash_copied)) }
                            }) { Text(stringResource(R.string.settings_copy)) }
                            TextButton(onClick = { app.tikr.CrashLog.clear(context) }) { Text(stringResource(R.string.settings_crash_dismiss)) }
                        }
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpen(p) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(p.line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                    }
                }
            }
        }
    }
}


/** Barrierefreiheit (#4): Farben für Farbsehschwächen und hoher Kontrast. */
@Composable
private fun AccessibilitySetting(
    vision: ColorVision,
    highContrast: Boolean,
    vibrate: Boolean,
    onVision: (ColorVision) -> Unit,
    onContrast: (Boolean) -> Unit,
    onVibrate: (Boolean) -> Unit,
) {
    SectionHeader(stringResource(R.string.a11y_title))
    Text(stringResource(R.string.a11y_colors), style = MaterialTheme.typography.bodyMedium)
    val options = listOf(
        ColorVision.STANDARD to R.string.a11y_colors_standard,
        ColorVision.RED_GREEN to R.string.a11y_colors_red_green,
        ColorVision.BLUE_YELLOW to R.string.a11y_colors_blue_yellow,
    )
    Column(Modifier.selectableGroup()) {
        options.forEach { (v, label) ->
            Row(
                Modifier.fillMaxWidth()
                    .selectable(selected = vision == v, role = Role.RadioButton, onClick = { onVision(v) })
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = vision == v, onClick = null)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(label), Modifier.weight(1f))
            }
        }
    }
    Text(
        stringResource(R.string.a11y_colors_hint),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
    )
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp)
            .toggleable(value = highContrast, role = Role.Switch, onValueChange = onContrast),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.a11y_high_contrast))
            Text(
                stringResource(R.string.a11y_high_contrast_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )
        }
        Switch(highContrast, onCheckedChange = null)
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp)
            .toggleable(value = vibrate, role = Role.Switch, onValueChange = onVibrate),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.a11y_vibrate))
            Text(
                stringResource(R.string.a11y_vibrate_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )
        }
        Switch(vibrate, onCheckedChange = null)
    }
}
