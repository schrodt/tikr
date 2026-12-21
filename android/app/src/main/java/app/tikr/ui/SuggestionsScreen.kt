package app.tikr.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import app.tikr.data.db.EntryWithDetails
import app.tikr.i18n.tr
import app.tikr.i18n.trPlural
import app.tikr.nextcloud.Suggestion
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** Termine aus der Nextcloud, die als Arbeitszeit übernommen werden können. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuggestionsScreen(onBack: () -> Unit, onOpenRules: () -> Unit, onOpenSettings: () -> Unit) {
    val container = LocalContainer.current
    val importer = container.calendarImport
    val nc by container.nextcloudStore.settings.collectAsStateWithLifecycle()
    val suggestions by importer.observeSuggestions().collectAsStateWithLifecycle(emptyList())
    val projects by container.repository.observeProjects().collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    var busy by remember { mutableStateOf(false) }
    // Projektwahl je Vorschlag; ohne Eintrag gilt der Vorschlag der Regeln.
    val chosen = remember { mutableStateMapOf<String, String?>() }

    val minStart = suggestions.minOfOrNull { it.item.startEpochMs }
    val maxEnd = suggestions.maxOfOrNull { it.item.endEpochMs }
    val entries by remember(minStart, maxEnd) {
        if (minStart == null || maxEnd == null) flowOf(emptyList())
        else container.repository.observeRange(minStart - DAY, maxEnd + DAY)
    }.collectAsStateWithLifecycle(emptyList())

    fun refresh() {
        busy = true
        scope.launch {
            val r = importer.fetchAndRecord()
            busy = false
            snackbar.showSnackbar(r.fold({ app.tikr.nextcloud.CalendarImporter.describe(it) }, { it.message ?: tr(R.string.common_error) }))
        }
    }
    val more by container.calendarSources.settings.collectAsStateWithLifecycle()
    val hasSources = remember(nc, more) { importer.hasSources() }
    // Für den Hinweis „Kein Kalender gewählt“ zählt nur die Auswahl, nicht ob die Verbindung gerade steht.
    val anySelected = nc.importCalendars.isNotEmpty() || more.anySelected
    LaunchedEffect(Unit) { if (hasSources) refresh() }

    fun projectOf(s: Suggestion) = if (chosen.containsKey(s.item.id)) chosen[s.item.id] else s.projectId

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nc_suggestions_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) } },
                actions = {
                    IconButton(onClick = onOpenRules) { Icon(Icons.Default.Rule, stringResource(R.string.nc_assignment_rules)) }
                    IconButton(enabled = !busy && hasSources, onClick = { refresh() }) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.nc_fetch))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Spacer(Modifier.height(4.dp)) }
            if (busy) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.nc_fetching))
                }
            }
            if (!anySelected) item {
                Card(Modifier.fillMaxWidth(), border = hcBorderStroke()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.nc_no_calendar_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.cal_no_calendar_explain),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(onClick = onOpenSettings) { Text(stringResource(R.string.cal_open_settings)) }
                    }
                }
            } else if (suggestions.isEmpty() && !busy) item {
                Text(
                    stringResource(
                        R.string.nc_no_suggestions, nc.importDays,
                        importer.sourceNames().joinToString { tr(R.string.nc_quoted, it) },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            if (nc.importMessage.isNotBlank() && nc.importFailed) item {
                Text(nc.importMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            val withProject = suggestions.filter { projectOf(it) != null }
            if (withProject.size > 1) item {
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            withProject.forEach { importer.accept(it.item.id, projectOf(it)) }
                            snackbar.showSnackbar(trPlural(R.plurals.nc_suggestions_accepted, withProject.size))
                        }
                    },
                ) { Text(stringResource(R.string.nc_accept_all, withProject.size)) }
            }
            items(suggestions, key = { it.item.id }) { s ->
                SuggestionCard(
                    s = s,
                    projectId = projectOf(s),
                    projects = projects,
                    overlaps = entries.filter { overlaps(it, s.item.startEpochMs, s.item.endEpochMs) },
                    onProject = { chosen[s.item.id] = it },
                    onAccept = {
                        scope.launch {
                            importer.accept(s.item.id, projectOf(s))
                            snackbar.showSnackbar(
                                tr(R.string.nc_suggestion_accepted, s.item.title.ifBlank { tr(R.string.nc_event_fallback) }),
                            )
                        }
                    },
                    onDismiss = { scope.launch { importer.dismiss(s.item.id) } },
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

private const val DAY = 24 * 60 * 60 * 1000L

private fun overlaps(e: EntryWithDetails, start: Long, end: Long): Boolean {
    val eEnd = e.entry.endEpochMs ?: System.currentTimeMillis()
    return e.entry.startEpochMs < end && eEnd > start
}

@Composable
private fun SuggestionCard(
    s: Suggestion,
    projectId: String?,
    projects: List<app.tikr.data.db.ProjectWithClient>,
    overlaps: List<EntryWithDetails>,
    onProject: (String?) -> Unit,
    onAccept: () -> Unit,
    onDismiss: () -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val start = Instant.ofEpochMilli(s.item.startEpochMs).atZone(zone)
    val end = Instant.ofEpochMilli(s.item.endEpochMs).atZone(zone)
    val minutes = (s.item.endEpochMs - s.item.startEpochMs) / 60_000
    Card(Modifier.fillMaxWidth(), border = hcBorderStroke()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                s.item.title.ifBlank { stringResource(R.string.nc_no_title) },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val sameDay = start.toLocalDate() == end.toLocalDate()
            Text(
                Fmt.dayMonth(start.toLocalDate()) + ", " + Fmt.time(s.item.startEpochMs, zone) + "–" +
                    (if (sameDay) "" else Fmt.dayMonth(end.toLocalDate()) + ", ") + Fmt.time(s.item.endEpochMs, zone) +
                    " · " + Fmt.duration(minutes * 60),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.readAs(
                    Fmt.dayMonth(start.toLocalDate()) + ", " + stringResource(R.string.a11y_time_range,
                        Fmt.time(s.item.startEpochMs, zone),
                        (if (sameDay) "" else Fmt.dayMonth(end.toLocalDate()) + ", ") + Fmt.time(s.item.endEpochMs, zone)) +
                        ", " + Fmt.spoken(minutes * 60),
                ),
            )
            val meta = listOfNotNull(
                sourceLabel(s.item.calendarHref, s.item.calendarName),
                s.item.location.takeIf { it.isNotBlank() },
                s.item.categories.takeIf { it.isNotBlank() },
            )
            if (meta.isNotEmpty()) {
                Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
            ProjectDropdown(projects, projectId, onProject, Modifier.fillMaxWidth())
            if (projectId != null && projectId == s.projectId && s.reason != null) {
                // Der Grund kommt sprachunabhängig aus SuggestionRules.match ("gelernt" bzw. "Regel „…“").
                val reason = s.reason.orEmpty()
                val text = when {
                    reason == "gelernt" -> stringResource(R.string.nc_assigned_learned)
                    reason.startsWith("Regel „") && reason.endsWith("“") ->
                        stringResource(R.string.nc_assigned_rule, reason.removePrefix("Regel „").removeSuffix("“"))
                    else -> stringResource(R.string.nc_assigned_by, reason)
                }
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
            if (overlaps.isNotEmpty()) {
                val o = overlaps.first().entry
                val oStart = Fmt.time(o.startEpochMs, zone)
                val oEnd = o.endEpochMs?.let { Fmt.time(it, zone) } ?: stringResource(R.string.nc_running)
                Text(
                    stringResource(R.string.nc_overlaps, oStart, oEnd),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAccept) { Text(stringResource(R.string.nc_accept)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.nc_dismiss)) }
            }
        }
    }
}

/** Eigene und gelernte Regeln, nach denen Termine Projekten zugeordnet werden. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssignmentRulesScreen(onBack: () -> Unit) {
    val container = LocalContainer.current
    val importer = container.calendarImport
    val rules by importer.observeRules().collectAsStateWithLifecycle(emptyList())
    val projects by container.repository.observeProjects().collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    var keyword by rememberSaveable { mutableStateOf("") }
    var projectId by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nc_assignment_rules)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize().imePadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.nc_rules_explain),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                )
            }
            item {
                Card(Modifier.fillMaxWidth(), border = hcBorderStroke()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.nc_rule_new), style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            keyword, { keyword = it }, label = { Text(stringResource(R.string.nc_rule_keyword)) },
                            placeholder = { Text(stringResource(R.string.nc_rule_keyword_example)) }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        ProjectDropdown(projects, projectId, { projectId = it }, Modifier.fillMaxWidth())
                        Button(
                            enabled = keyword.isNotBlank() && projectId != null,
                            onClick = {
                                val p = projectId ?: return@Button
                                val k = keyword
                                scope.launch {
                                    try {
                                        importer.saveRule(k, p)
                                        keyword = ""
                                    } catch (e: Exception) {
                                        android.util.Log.e("tikr", "Regel speichern fehlgeschlagen", e)
                                        snackbar.showSnackbar(tr(R.string.nc_rule_not_saved, e.message ?: e.javaClass.simpleName))
                                    }
                                }
                            },
                        ) { Text(stringResource(R.string.nc_rule_add)) }
                    }
                }
            }
            if (rules.isEmpty()) item {
                Text(stringResource(R.string.nc_rules_empty), color = MaterialTheme.colorScheme.outline)
            }
            items(rules, key = { it.id }) { rule ->
                val p = projects.firstOrNull { it.project.id == rule.projectId }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(p?.project?.color)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(if (rule.learned) R.string.nc_rule_title_equals else R.string.nc_rule_contains, rule.keyword),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            stringResource(
                                if (rule.learned) R.string.nc_rule_target_learned else R.string.nc_rule_target,
                                p?.let { projectLabel(it) } ?: "?",
                            ),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    IconButton(onClick = { scope.launch { importer.deleteRule(rule.id) } }) {
                        Icon(Icons.Default.Delete, stringResource(R.string.nc_rule_delete))

                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/** Quelle eines Vorschlags: „Nextcloud · Arbeit“, „Gerät · Arbeit“ oder „Konto · Kalender“ (CalDAV). */
@Composable
private fun sourceLabel(key: String, name: String): String? = when {
    key.startsWith("device:") -> stringResource(R.string.cal_source_device) + " · " + name
    key.startsWith("caldav:") -> name
    name.isBlank() -> null
    else -> "Nextcloud · $name"
}
