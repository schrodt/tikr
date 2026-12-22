package app.tikr.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.annotation.StringRes
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.tikr.R
import app.tikr.i18n.tr
import app.tikr.i18n.trPlural
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.integration.ConnectorFactory
import app.tikr.tmetric.TMetricAccount
import app.tikr.tmetric.TMetricClient
import app.tikr.tmetric.TMetricConfig
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.platform.LocalContext
import app.tikr.tmetric.TMetricProjectCache
import app.tikr.tmetric.TMetricConnector
import app.tikr.tmetric.TMetricProject
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import app.tikr.data.db.ProjectWithClient
import app.tikr.tmetric.TMetricImport
import kotlinx.coroutines.flow.first

/** Einstellungen der TMetric-Schnittstelle: Token, Konto, Projektzuordnung. */
@Composable
fun TMetricSection(
    config: TMetricConfig,
    onChange: (TMetricConfig) -> Unit,
    connectorId: String?,
) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    val localProjects by container.repository.observeProjects().collectAsStateWithLifecycle(emptyList())

    var accounts by remember { mutableStateOf<List<TMetricAccount>>(emptyList()) }
    var projects by remember { mutableStateOf<List<TMetricProject>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun load(cfg: TMetricConfig) {
        busy = true
        error = null
        scope.launch {
            try {
                val client = TMetricClient(ConnectorFactory.sharedHttpClient, cfg.token)
                val user = client.user()
                container.healthFlags.clear(app.tikr.health.HealthFlags.TMETRIC_AUTH)
                accounts = user.accounts
                val account = user.accounts.firstOrNull { it.id == cfg.accountId }
                    ?: user.accounts.firstOrNull { it.id == user.activeAccountId }
                    ?: user.accounts.firstOrNull()
                    ?: error(tr(R.string.tm_error_no_account))
                val next = cfg.copy(accountId = account.id, accountName = account.name, timeZone = user.timeZone)
                projects = client.projects(account.id).also { TMetricProjectCache.put(context, account.id, it) }
                if (next != cfg) onChange(next)
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                busy = false
            }
        }
    }

    // Bestehende Einrichtung: Projekte gleich laden
    LaunchedEffect(Unit) { if (config.token.isNotBlank() && config.accountId != 0L) load(config) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Bei bestehender Verbindung liegt das Token unter „Erweitert“.
        val connected = remember { config.token.isNotBlank() && config.accountId != 0L }
        val tokenField = @Composable {
            OutlinedTextField(
                config.token, { onChange(config.copy(token = it.trim())) },
                label = { Text(stringResource(R.string.tm_api_token)) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                supportingText = { Text(stringResource(R.string.tm_api_token_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )

        }
        if (!connected) tokenField()
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(enabled = config.token.isNotBlank() && !busy, onClick = { load(config) }) {
                Text(stringResource(if (projects == null) R.string.tm_connect else R.string.tm_reload))
            }
            if (busy) {
                Spacer(Modifier.width(12.dp))
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        val list = projects
        if (list != null) {
            Text(pluralStringResource(R.plurals.tm_account_summary, list.size, config.accountName, list.size), style = MaterialTheme.typography.bodyMedium)

            TMetricImportCard(
                remote = list,
                local = localProjects,
                config = config,
                onImported = { map, count ->
                    onChange(config.copy(projectMap = config.projectMap + map))
                    scope.launch {
                        snackbar.showSnackbar(
                            trPlural(R.plurals.tm_projects_imported, count) + if (connectorId == null) "" else tr(R.string.tm_projects_imported_save_hint),
                        )
                    }
                },
            )
            if (connectorId != null) {
                TMetricEntryImportCard(connectorId, config, onConfigUpdated = { cfg ->
                    onChange(config.copy(projectMap = config.projectMap + cfg.projectMap, excludedProjects = config.excludedProjects - cfg.projectMap.keys))
                })
            }

            val archivedMapped = config.archivedMapped(localProjects, list)
            if (archivedMapped.isNotEmpty()) {
                Card(
                    border = hcBorderStroke(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            pluralStringResource(R.plurals.tm_archived_title, archivedMapped.size, archivedMapped.size),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(stringResource(R.string.tm_archived_hint), style = MaterialTheme.typography.bodySmall)
                        archivedMapped.forEach { p ->
                            Text(projectLabel(p), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    scope.launch { container.repository.saveProject(p.project.copy(archived = true)) }
                                }) { Text(stringResource(R.string.tm_archived_archive_local)) }
                                OutlinedButton(onClick = {
                                    onChange(config.copy(projectMap = config.projectMap - p.project.id))
                                }) { Text(stringResource(R.string.tm_archived_unmap)) }
                            }
                        }
                    }
                }
            }

            val unmatched = config.withUnmatched(localProjects, list).unmatched
            val unmatchedNames = localProjects.filter { it.project.id in unmatched }.map { it.project.name }
            if (unmatchedNames.isNotEmpty()) {
                Card(
                    border = hcBorderStroke(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            pluralStringResource(R.plurals.tm_unmatched_title, unmatchedNames.size, unmatchedNames.size),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(unmatchedNames.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(if (config.sendUnmatched) R.string.tm_unmatched_send else R.string.tm_unmatched_hold),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            Text(stringResource(R.string.tm_project_mapping), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.tm_project_mapping_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )
            val none = TMetricProject(-1, "", null)
            val skip = TMetricProject(-2, "", null)
            localProjects.filter { !it.project.archived }.forEach { p ->
                val pid = p.project.id
                val explicit = config.projectMap[pid]?.let { id -> list.firstOrNull { it.id == id } }
                val auto = TMetricConnector.matchProject(p.project.name, p.client?.name, list)
                SimpleDropdown(
                    projectLabel(p),
                    listOf(none, skip) + list,
                    if (pid in config.excludedProjects) skip else explicit ?: none,
                    { o ->
                        when (o.id) {
                            -1L -> auto?.let { tr(R.string.tm_map_auto, it.name) }
                                ?: if (config.sendUnmatched) tr(R.string.tm_map_none_send)
                                else tr(R.string.tm_map_none_skip)
                            -2L -> tr(R.string.tm_do_not_send)
                            else -> listOfNotNull(o.name, o.client).joinToString(" · ")
                        }
                    },
                    onSelect = { o ->
                        onChange(
                            when (o.id) {
                                -2L -> config.copy(projectMap = config.projectMap - pid, excludedProjects = config.excludedProjects + pid)
                                -1L -> config.copy(projectMap = config.projectMap - pid, excludedProjects = config.excludedProjects - pid)
                                else -> config.copy(projectMap = config.projectMap + (pid to o.id), excludedProjects = config.excludedProjects - pid)
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tm_pull_timer))
                Text(
                    stringResource(R.string.tm_pull_timer_hint),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                )
            }
            Switch(config.pullTimer, { onChange(config.copy(pullTimer = it)) })
        }
        Text(
            stringResource(R.string.tm_timeline_note),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
        )
        AdvancedSection {
            if (connected) tokenField()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.tm_send_unmatched))
                    Text(
                        stringResource(if (config.sendUnmatched) R.string.tm_send_unmatched_on else R.string.tm_send_unmatched_off),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                    )
                }
                Switch(config.sendUnmatched, { onChange(config.copy(sendUnmatched = it)) })
            }
            val list = projects
            if (list != null && accounts.size > 1) {
                SimpleDropdown(
                    stringResource(R.string.tm_account), accounts, accounts.firstOrNull { it.id == config.accountId } ?: accounts.first(), { it.name },
                    onSelect = { a -> onChange(config.copy(accountId = a.id, accountName = a.name, projectMap = emptyMap())); load(config.copy(accountId = a.id)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.tm_send_without_project))
                        Text(stringResource(R.string.tm_send_without_project_hint), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline)
                    }
                    Switch(config.sendWithoutProject, { onChange(config.copy(sendWithoutProject = it)) })
                }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.tm_send_tags))
                    Text(stringResource(R.string.tm_send_tags_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline)
                }
                Switch(config.sendTags, { onChange(config.copy(sendTags = it)) })
            }
            if (connectorId != null) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            val from = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
                            val n = container.repository.resendEntries(connectorId, from)
                            snackbar.showSnackbar(trPlural(R.plurals.tm_resend_started, n))
                        }
                    },
                ) { Text(stringResource(R.string.tm_resend_30_days)) }
            }
        }
    }
}

/** Einstellungen der eingeschalteten TMetric-Schnittstelle; null, wenn keine eingerichtet ist. */
@Composable
fun rememberTMetricConfig(): TMetricConfig? {
    val repo = LocalContainer.current.repository
    val context = LocalContext.current
    val connectors by repo.observeConnectors().collectAsStateWithLifecycle(emptyList())
    val projects by repo.observeProjects().collectAsStateWithLifecycle(emptyList())
    val cacheVersion by TMetricProjectCache.version.collectAsStateWithLifecycle()
    return remember(connectors, projects, cacheVersion) {
        val connector = connectors.firstOrNull { it.enabled && it.type == app.tikr.integration.ConnectorType.TMETRIC.name }
        connector?.let {
            runCatching { app.tikr.integration.PayloadJson.decodeFromString(TMetricConfig.serializer(), it.configJson) }.getOrNull()
        }?.let { config ->
            // Für die Anzeige zählen auch Projekte als ausgeschlossen, die nach der Vorgabe nicht gewählt sind.
            val directory = app.tikr.integration.Targets.directory(projects.map { it.project }, connectors)
            val off = projects.map { it.project.id }.filter { !app.tikr.integration.Targets.includesProject(connector, it, directory) }
            config.copy(excludedProjects = config.excludedProjects + off)
                .withUnmatched(projects, TMetricProjectCache.get(context, config.accountId))
        }
    }
}

/** Auswahl der TMetric-Projekte, die als tikr-Projekte angelegt werden sollen. */
@Composable
private fun TMetricImportCard(
    remote: List<TMetricProject>,
    local: List<ProjectWithClient>,
    config: TMetricConfig,
    onImported: (Map<String, Long>, Int) -> Unit,
) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val candidates = remember(remote, local, config.projectMap) { TMetricImport.candidates(remote, local, config.projectMap) }
    val fresh = candidates.filter { it.existingId == null }
    var open by remember { mutableStateOf(false) }
    var selected by remember(fresh) { mutableStateOf(fresh.map { it.remote.id }.toSet()) }
    var working by remember { mutableStateOf(false) }

    if (!open) {
        OutlinedButton(enabled = fresh.isNotEmpty(), onClick = { open = true }) {
            Text(if (fresh.isEmpty()) stringResource(R.string.tm_import_all_present) else stringResource(R.string.tm_import_projects_button, fresh.size))
        }
        return
    }
    Card(Modifier.fillMaxWidth(), border = hcBorderStroke()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.tm_import_projects), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.tm_import_projects_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )
            candidates.forEach { c ->
                val r = c.remote
                val exists = c.existingId != null
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Checkbox(
                        checked = exists || r.id in selected,
                        enabled = !exists && !working,
                        onCheckedChange = { on -> selected = if (on) selected + r.id else selected - r.id },
                    )
                    Column(Modifier.weight(1f)) {
                        Text(r.name)
                        Text(
                            listOfNotNull(r.client, stringResource(if (r.billable) R.string.tm_billable else R.string.tm_not_billable), if (exists) stringResource(R.string.tm_already_present) else null)
                                .joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(enabled = !working, onClick = { open = false }) { Text(stringResource(R.string.common_cancel)) }
                Button(
                    enabled = !working && selected.isNotEmpty(),
                    onClick = {
                        working = true
                        scope.launch {
                            try {
                                val repo = container.repository
                                val chosen = fresh.map { it.remote }.filter { it.id in selected }
                                val map = TMetricImport.apply(repo, chosen, repo.observeClients().first(), projectColorsFor(container.settings.settings.value.colorVision), local.size)
                                onImported(map, map.size)
                                open = false
                            } finally {
                                working = false
                            }
                        }
                    },
                ) { Text(stringResource(R.string.tm_import_count, selected.size)) }
            }
        }
    }
}

/** Zeiträume für die Übernahme von Einträgen. */
private enum class ImportRange(@StringRes val label: Int) {
    THIS_WEEK(R.string.tm_range_this_week), LAST_WEEK(R.string.tm_range_last_week), THIS_MONTH(R.string.tm_range_this_month),
    LAST_MONTH(R.string.tm_range_last_month), LAST_30(R.string.tm_range_last_30);

    fun dates(today: java.time.LocalDate): Pair<java.time.LocalDate, java.time.LocalDate> {
        val monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        return when (this) {
            THIS_WEEK -> monday to today
            LAST_WEEK -> monday.minusWeeks(1) to monday.minusDays(1)
            THIS_MONTH -> today.withDayOfMonth(1) to today
            LAST_MONTH -> today.withDayOfMonth(1).minusMonths(1) to today.withDayOfMonth(1).minusDays(1)
            LAST_30 -> today.minusDays(29) to today
        }
    }
}

/** Übernahme fertiger Einträge aus TMetric für einen Zeitraum. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TMetricEntryImportCard(connectorId: String, config: TMetricConfig, onConfigUpdated: (TMetricConfig) -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    var open by remember { mutableStateOf(false) }
    var range by remember { mutableStateOf(ImportRange.THIS_WEEK) }
    var loaded by remember { mutableStateOf<app.tikr.tmetric.TMetricEntryImport.Loaded?>(null) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    if (!open) {
        OutlinedButton(onClick = { open = true }) { Text(stringResource(R.string.tm_import_entries)) }
        return
    }
    fun load() {
        working = true
        error = null
        scope.launch {
            try {
                val (from, to) = range.dates(java.time.LocalDate.now())
                val result = container.tmetricEntryImport.load(connectorId, config, from, to)
                loaded = result
                selected = result.candidates.filter { it.state == app.tikr.tmetric.TMetricEntryImport.State.NEW }.map { it.remote.id }.toSet()
            } catch (e: Exception) {
                error = e.message ?: tr(R.string.tm_error_load_failed)
            } finally {
                working = false
            }
        }
    }
    Card(Modifier.fillMaxWidth(), border = hcBorderStroke()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.tm_import_entries), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.tm_import_entries_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ImportRange.entries.forEach { r ->
                    androidx.compose.material3.FilterChip(
                        selected = range == r, enabled = !working,
                        onClick = { range = r; loaded = null },
                        label = { Text(stringResource(r.label)) },
                    )
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            val result = loaded
            if (result != null) {
                val fmtTime = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                val noProject = stringResource(R.string.common_no_project)
                val overlaps = stringResource(R.string.tm_overlaps)
                val summary = if (result.candidates.isEmpty()) stringResource(R.string.tm_no_new_entries)
                else stringResource(R.string.tm_new_count, result.candidates.size)
                val known = stringResource(R.string.tm_known_count, result.known)
                Text(
                    buildString {
                        append(summary)
                        if (result.known > 0) append(" · ").append(known)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                result.candidates.forEach { c ->
                    val e = c.remote
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(
                            checked = e.id in selected, enabled = !working,
                            onCheckedChange = { on -> selected = if (on) selected + e.id else selected - e.id },
                        )
                        Column(Modifier.weight(1f)) {
                            Text("${Fmt.shortDay(e.start.toLocalDate())} ${fmtTime.format(e.start)}–${fmtTime.format(e.end)} · ${e.project?.name ?: noProject}")
                            val sub = listOfNotNull(
                                e.note.takeIf { it.isNotBlank() },
                                e.project?.client,
                                if (c.state == app.tikr.tmetric.TMetricEntryImport.State.OVERLAP) overlaps else null,
                            ).joinToString(" · ")
                            if (sub.isNotEmpty()) {
                                Text(
                                    sub, style = MaterialTheme.typography.bodySmall,
                                    color = if (c.state == app.tikr.tmetric.TMetricEntryImport.State.OVERLAP) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(enabled = !working, onClick = { open = false; loaded = null }) { Text(stringResource(R.string.common_close)) }
                if (result == null) {
                    Button(enabled = !working, onClick = { load() }) { Text(stringResource(R.string.tm_load)) }
                } else {
                    Button(
                        enabled = !working && selected.isNotEmpty(),
                        onClick = {
                            working = true
                            scope.launch {
                                try {
                                    val chosen = result.candidates.map { it.remote }.filter { it.id in selected }
                                    val (n, cfg) = container.tmetricEntryImport.apply(connectorId, result.zone, chosen)
                                    onConfigUpdated(cfg)
                                    loaded = null
                                    open = false
                                    snackbar.showSnackbar(trPlural(R.plurals.tm_entries_imported, n))
                                } catch (e: Exception) {
                                    error = e.message ?: tr(R.string.tm_error_import_failed)
                                } finally {
                                    working = false
                                }
                            }
                        },
                    ) { Text(stringResource(R.string.tm_import_count, selected.size)) }
                }
            }
        }
    }
}
