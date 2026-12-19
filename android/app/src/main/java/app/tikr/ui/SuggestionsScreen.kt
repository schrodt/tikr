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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.data.db.EntryWithDetails
import app.tikr.nextcloud.Suggestion
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFormat = DateTimeFormatter.ofPattern("EEE, d. MMM", Locale.GERMAN)
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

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
            snackbar.showSnackbar(r.fold({ app.tikr.nextcloud.CalendarImporter.describe(it) }, { it.message ?: "Fehler" }))
        }
    }
    LaunchedEffect(Unit) { if (nc.importCalendars.isNotEmpty() && nc.connected) refresh() }

    fun projectOf(s: Suggestion) = if (chosen.containsKey(s.item.id)) chosen[s.item.id] else s.projectId

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Terminvorschläge") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
                actions = {
                    IconButton(onClick = onOpenRules) { Icon(Icons.Default.Rule, "Zuordnungsregeln") }
                    IconButton(enabled = !busy && nc.importCalendars.isNotEmpty(), onClick = { refresh() }) {
                        Icon(Icons.Default.Refresh, "Abrufen")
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
                    Text("Kalender werden abgerufen …")
                }
            }
            if (nc.importCalendars.isEmpty()) item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Noch kein Kalender gewählt", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Wähle unter Nextcloud die Kalender, deren Termine als Arbeitszeit vorgeschlagen werden sollen.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(onClick = onOpenSettings) { Text("Zu den Nextcloud-Einstellungen") }
                    }
                }
            } else if (suggestions.isEmpty() && !busy) item {
                Text(
                    "Keine offenen Vorschläge. Vergangene Termine der letzten ${nc.importDays} Tage aus " +
                        nc.importCalendars.joinToString { "„${it.name}“" } + " erscheinen hier.",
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
                            snackbar.showSnackbar("${withProject.size} Termine übernommen")
                        }
                    },
                ) { Text("Alle ${withProject.size} mit Projekt übernehmen") }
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
                            snackbar.showSnackbar("„${s.item.title.ifBlank { "Termin" }}“ übernommen")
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
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                s.item.title.ifBlank { "(ohne Titel)" },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val sameDay = start.toLocalDate() == end.toLocalDate()
            Text(
                start.format(dayFormat) + ", " + start.format(timeFormat) + "–" +
                    (if (sameDay) "" else end.format(dayFormat) + ", ") + end.format(timeFormat) +
                    " · " + "%d:%02d h".format(minutes / 60, minutes % 60),
                style = MaterialTheme.typography.bodyMedium,
            )
            val meta = listOfNotNull(
                s.item.calendarName.takeIf { it.isNotBlank() },
                s.item.location.takeIf { it.isNotBlank() },
                s.item.categories.takeIf { it.isNotBlank() },
            )
            if (meta.isNotEmpty()) {
                Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
            ProjectDropdown(projects, projectId, onProject, Modifier.fillMaxWidth())
            if (projectId != null && projectId == s.projectId && s.reason != null) {
                Text("Zugeordnet per ${s.reason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
            if (overlaps.isNotEmpty()) {
                val o = overlaps.first().entry
                val oStart = Instant.ofEpochMilli(o.startEpochMs).atZone(zone).format(timeFormat)
                val oEnd = o.endEpochMs?.let { Instant.ofEpochMilli(it).atZone(zone).format(timeFormat) } ?: "läuft"
                Text(
                    "Überschneidet sich mit einem vorhandenen Eintrag ($oStart–$oEnd)",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAccept) { Text("Übernehmen") }
                TextButton(onClick = onDismiss) { Text("Verwerfen") }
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
                title = { Text("Zuordnungsregeln") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize().imePadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "Enthält ein Termin das Stichwort in Titel, Ort, Beschreibung oder Kategorie, wird das Projekt " +
                        "vorgeschlagen. Bei mehreren Treffern gewinnt das längste Stichwort. Gelernte Regeln entstehen, " +
                        "wenn du einen Termin mit Projekt übernimmst; sie gelten für Termine mit genau diesem Titel und gehen vor.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                )
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Neue Regel", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            keyword, { keyword = it }, label = { Text("Stichwort") },
                            placeholder = { Text("z. B. Müller GmbH") }, singleLine = true,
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
                                        snackbar.showSnackbar("Regel nicht gespeichert: ${e.message ?: e.javaClass.simpleName}")
                                    }
                                }
                            },
                        ) { Text("Regel hinzufügen") }
                    }
                }
            }
            if (rules.isEmpty()) item {
                Text("Noch keine Regeln.", color = MaterialTheme.colorScheme.outline)
            }
            items(rules, key = { it.id }) { rule ->
                val p = projects.firstOrNull { it.project.id == rule.projectId }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(p?.project?.color)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            (if (rule.learned) "Titel = " else "enthält ") + "„${rule.keyword}“",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            "→ " + (p?.let { projectLabel(it) } ?: "?") + if (rule.learned) " · gelernt" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    IconButton(onClick = { scope.launch { importer.deleteRule(rule.id) } }) {
                        Icon(Icons.Default.Delete, "Regel löschen")
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
