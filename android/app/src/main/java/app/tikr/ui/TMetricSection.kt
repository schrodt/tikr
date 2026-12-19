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
import androidx.compose.ui.Alignment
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
                accounts = user.accounts
                val account = user.accounts.firstOrNull { it.id == cfg.accountId }
                    ?: user.accounts.firstOrNull { it.id == user.activeAccountId }
                    ?: user.accounts.firstOrNull()
                    ?: error("Kein TMetric-Konto gefunden")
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
                label = { Text("API-Token") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                supportingText = { Text("TMetric → Mein Profil → „Get new API token“. Gilt ein Jahr.") },
                modifier = Modifier.fillMaxWidth(),
            )

        }
        if (!connected) tokenField()
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(enabled = config.token.isNotBlank() && !busy, onClick = { load(config) }) {
                Text(if (projects == null) "Verbinden" else "Neu laden")
            }
            if (busy) {
                Spacer(Modifier.width(12.dp))
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        val list = projects
        if (list != null) {
            Text("Konto: ${config.accountName} · ${list.size} Projekte", style = MaterialTheme.typography.bodyMedium)

            TMetricImportCard(
                remote = list,
                local = localProjects,
                config = config,
                onImported = { map, count ->
                    onChange(config.copy(projectMap = config.projectMap + map))
                    scope.launch {
                        snackbar.showSnackbar(
                            (if (count == 1) "1 Projekt übernommen" else "$count Projekte übernommen") + if (connectorId == null) "" else ". Zuordnung mit „Speichern“ sichern.",
                        )
                    }
                },
            )
            if (connectorId != null) {
                TMetricEntryImportCard(connectorId, config, onConfigUpdated = { cfg ->
                    onChange(config.copy(projectMap = config.projectMap + cfg.projectMap, excludedProjects = config.excludedProjects - cfg.projectMap.keys))
                })
            }

            val unmatched = config.withUnmatched(localProjects, list).unmatched
            val unmatchedNames = localProjects.filter { it.project.id in unmatched }.map { it.project.name }
            if (unmatchedNames.isNotEmpty()) {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (unmatchedNames.size == 1) "1 Projekt ohne TMetric-Projekt"
                            else "${unmatchedNames.size} Projekte ohne TMetric-Projekt",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(unmatchedNames.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (config.sendUnmatched) "Ihre Einträge gehen ohne Projekt an TMetric, der Projektname steht in der Notiz. " +
                                "Ordne sie unten zu oder wähle „Nicht übertragen“."
                            else "Ihre Einträge werden nicht übertragen, bis du sie unten zuordnest.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            Text("Projektzuordnung", style = MaterialTheme.typography.titleSmall)
            Text(
                "Ohne Zuordnung wird das TMetric-Projekt mit gleichem Namen genommen. Gibt es keins, landet der " +
                    "Projektname in der Notiz. Mit „Nicht übertragen“ bleiben die Einträge eines Projekts nur in " +
                    "der App; einzelne Einträge lassen sich beim Bearbeiten abweichend ein- oder ausschließen.",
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
                            -1L -> auto?.let { "Automatisch: ${it.name}" }
                                ?: if (config.sendUnmatched) "Kein TMetric-Projekt · ohne Projekt übertragen"
                                else "Kein TMetric-Projekt · wird nicht übertragen"
                            -2L -> "Nicht übertragen"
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
                Text("Timer aus TMetric übernehmen")
                Text(
                    "Startest oder stoppst du in TMetric einen Timer, macht tikr das nach. Bei offener App nach etwa " +
                        "einer Minute, sonst nach etwa 15 Minuten. Die Startzeit kommt aus TMetric.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                )
            }
            Switch(config.pullTimer, { onChange(config.copy(pullTimer = it)) })
        }
        Text(
            "Hinweis: TMetric führt eine lückenlose Zeitleiste. Ein übertragener Eintrag überschreibt dort, was im " +
                "selben Zeitraum liegt. Pausen werden vom Ende abgezogen, Einträge über Mitternacht geteilt.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
        )
        AdvancedSection {
            if (connected) tokenField()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Projekte ohne TMetric-Gegenstück übertragen")
                    Text(
                        if (config.sendUnmatched) "Ohne Projekt, der Projektname steht in der Notiz"
                        else "Aus: Einträge bleiben nur in tikr, bis das Projekt zugeordnet ist",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                    )
                }
                Switch(config.sendUnmatched, { onChange(config.copy(sendUnmatched = it)) })
            }
            val list = projects
            if (list != null && accounts.size > 1) {
                SimpleDropdown(
                    "Konto", accounts, accounts.firstOrNull { it.id == config.accountId } ?: accounts.first(), { it.name },
                    onSelect = { a -> onChange(config.copy(accountId = a.id, accountName = a.name, projectMap = emptyMap())); load(config.copy(accountId = a.id)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Einträge ohne Projekt übertragen")
                        Text("Gilt, solange beim Eintrag nichts anderes eingestellt ist", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline)
                    }
                    Switch(config.sendWithoutProject, { onChange(config.copy(sendWithoutProject = it)) })
                }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tags übertragen")
                    Text("Fehlende Tags legt TMetric selbst an", style = MaterialTheme.typography.bodySmall,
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
                            snackbar.showSnackbar("$n Einträge werden übertragen")
                        }
                    },
                ) { Text("Einträge der letzten 30 Tage übertragen") }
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
        connectors.firstOrNull { it.enabled && it.type == app.tikr.integration.ConnectorType.TMETRIC.name }?.let {
            runCatching { app.tikr.integration.PayloadJson.decodeFromString(TMetricConfig.serializer(), it.configJson) }.getOrNull()
        }?.let { it.withUnmatched(projects, TMetricProjectCache.get(context, it.accountId)) }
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
            Text(if (fresh.isEmpty()) "Alle TMetric-Projekte sind vorhanden" else "Projekte aus TMetric übernehmen (${fresh.size} neu)")
        }
        return
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Projekte aus TMetric übernehmen", style = MaterialTheme.typography.titleSmall)
            Text(
                "Die gewählten Projekte werden mit ihrem Kunden in tikr angelegt und dem TMetric-Projekt zugeordnet. " +
                    "Fehlende Kunden legt die App an.",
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
                            listOfNotNull(r.client, if (r.billable) "abrechenbar" else "nicht abrechenbar", if (exists) "bereits vorhanden" else null)
                                .joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(enabled = !working, onClick = { open = false }) { Text("Abbrechen") }
                Button(
                    enabled = !working && selected.isNotEmpty(),
                    onClick = {
                        working = true
                        scope.launch {
                            try {
                                val repo = container.repository
                                val chosen = fresh.map { it.remote }.filter { it.id in selected }
                                val map = TMetricImport.apply(repo, chosen, repo.observeClients().first(), ProjectColors, local.size)
                                onImported(map, map.size)
                                open = false
                            } finally {
                                working = false
                            }
                        }
                    },
                ) { Text("${selected.size} übernehmen") }
            }
        }
    }
}

/** Zeiträume für die Übernahme von Einträgen. */
private enum class ImportRange(val label: String) {
    THIS_WEEK("Diese Woche"), LAST_WEEK("Letzte Woche"), THIS_MONTH("Dieser Monat"), LAST_MONTH("Letzter Monat"), LAST_30("Letzte 30 Tage");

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
        OutlinedButton(onClick = { open = true }) { Text("Einträge aus TMetric übernehmen") }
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
                error = e.message ?: "Laden fehlgeschlagen"
            } finally {
                working = false
            }
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Einträge aus TMetric übernehmen", style = MaterialTheme.typography.titleSmall)
            Text(
                "Fertige Einträge aus TMetric werden in tikr angelegt und bleiben mit TMetric verknüpft. Fehlende " +
                    "Projekte legt tikr an. Einträge, die tikr schon kennt, werden nicht angeboten.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ImportRange.entries.forEach { r ->
                    androidx.compose.material3.FilterChip(
                        selected = range == r, enabled = !working,
                        onClick = { range = r; loaded = null },
                        label = { Text(r.label) },
                    )
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            val result = loaded
            if (result != null) {
                val fmtDay = java.time.format.DateTimeFormatter.ofPattern("EE dd.MM.", java.util.Locale.GERMANY)
                val fmtTime = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                Text(
                    buildString {
                        append(if (result.candidates.isEmpty()) "Keine neuen Einträge" else "${result.candidates.size} neu")
                        if (result.known > 0) append(" · ${result.known} schon in tikr")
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
                            Text("${fmtDay.format(e.start)} ${fmtTime.format(e.start)}–${fmtTime.format(e.end)} · ${e.project?.name ?: "Ohne Projekt"}")
                            val sub = listOfNotNull(
                                e.note.takeIf { it.isNotBlank() },
                                e.project?.client,
                                if (c.state == app.tikr.tmetric.TMetricEntryImport.State.OVERLAP) "überschneidet sich mit tikr-Eintrag" else null,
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
                TextButton(enabled = !working, onClick = { open = false; loaded = null }) { Text("Schließen") }
                if (result == null) {
                    Button(enabled = !working, onClick = { load() }) { Text("Laden") }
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
                                    snackbar.showSnackbar(if (n == 1) "1 Eintrag übernommen" else "$n Einträge übernommen")
                                } catch (e: Exception) {
                                    error = e.message ?: "Übernahme fehlgeschlagen"
                                } finally {
                                    working = false
                                }
                            }
                        },
                    ) { Text(if (selected.size == 1) "1 übernehmen" else "${selected.size} übernehmen") }
                }
            }
        }
    }
}
