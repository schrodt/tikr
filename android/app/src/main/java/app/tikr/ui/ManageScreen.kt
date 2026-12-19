@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.tikr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.data.db.TagEntity
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun ManageScreen() {
    val repo = LocalContainer.current.repository
    val scope = rememberCoroutineScope()
    val projects by repo.observeProjects().collectAsStateWithLifecycle(emptyList())
    val clients by repo.observeClients().collectAsStateWithLifecycle(emptyList())
    val tags by repo.observeTags().collectAsStateWithLifecycle(emptyList())
    var tab by rememberSaveable { mutableStateOf(0) }
    var editProject by remember { mutableStateOf<ProjectEntity?>(null) }
    var editClient by remember { mutableStateOf<ClientEntity?>(null) }
    var editTag by remember { mutableStateOf<TagEntity?>(null) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Projekte") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                when (tab) {
                    0 -> editProject = ProjectEntity(id = "", name = "", color = ProjectColors[projects.size % ProjectColors.size])
                    1 -> editClient = ClientEntity(id = "", name = "")
                    else -> editTag = TagEntity(id = "", name = "")
                }
            }) { Icon(Icons.Default.Add, "Hinzufügen") }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                listOf("Projekte", "Kunden", "Tags").forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                }
            }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                when (tab) {
                    0 -> {
                        if (projects.isEmpty()) item { Hint("Lege Projekte an, um Zeiten zuzuordnen und auszuwerten.") }
                        items(projects, key = { it.project.id }) { p ->
                            ListRow(
                                title = p.project.name + if (p.project.archived) " (archiviert)" else "",
                                subtitle = listOfNotNull(
                                    p.client?.name,
                                    p.project.hourlyRate?.let { Fmt.money(it) + "/h" },
                                    if (p.project.billable) "abrechenbar" else null,
                                    p.project.externalRef?.takeIf { it.isNotBlank() }?.let { "Ref: $it" },
                                ).joinToString(" · "),
                                color = p.project.color,
                                onClick = { editProject = p.project },
                            )
                        }
                    }
                    1 -> {
                        if (clients.isEmpty()) item { Hint("Kunden lassen sich Projekten zuordnen.") }
                        items(clients, key = { it.id }) { c ->
                            ListRow(c.name + if (c.archived) " (archiviert)" else "",
                                "${projects.count { it.project.clientId == c.id }} Projekte", null) { editClient = c }
                        }
                    }
                    else -> {
                        if (tags.isEmpty()) item { Hint("Tags entstehen automatisch, wenn du sie bei Einträgen eingibst.") }
                        items(tags, key = { it.id }) { t -> ListRow("#${t.name}", null, null) { editTag = t } }
                    }
                }
            }
        }
    }

    editProject?.let { p ->
        ProjectDialog(
            project = p,
            clients = clients,
            onDismiss = { editProject = null },
            onSave = { scope.launch { repo.saveProject(if (it.id.isEmpty()) it.copy(id = UUID.randomUUID().toString()) else it) } },
            onDelete = if (p.id.isEmpty()) null else ({ scope.launch { repo.deleteProject(p) } }),
        )
    }
    editClient?.let { c ->
        NameDialog(
            title = if (c.id.isEmpty()) "Neuer Kunde" else "Kunde bearbeiten",
            initial = c.name,
            archived = c.archived,
            onDismiss = { editClient = null },
            onSave = { name, archived ->
                scope.launch { repo.saveClient(c.copy(id = c.id.ifEmpty { UUID.randomUUID().toString() }, name = name, archived = archived)) }
            },
            onDelete = if (c.id.isEmpty()) null else ({ scope.launch { repo.deleteClient(c) } }),
        )
    }
    editTag?.let { t ->
        NameDialog(
            title = if (t.id.isEmpty()) "Neuer Tag" else "Tag bearbeiten",
            initial = t.name,
            archived = null,
            onDismiss = { editTag = null },
            onSave = { name, _ -> scope.launch { repo.saveTag(t.copy(id = t.id.ifEmpty { UUID.randomUUID().toString() }, name = name)) } },
            onDelete = if (t.id.isEmpty()) null else ({ scope.launch { repo.deleteTag(t) } }),
        )
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(vertical = 16.dp))
}

@Composable
private fun ListRow(title: String, subtitle: String?, color: Long?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (color != null) {
            ColorDot(color)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
    HorizontalDivider()
}

@Composable
internal fun ProjectDialog(
    project: ProjectEntity,
    clients: List<ClientEntity>,
    onDismiss: () -> Unit,
    onSave: (ProjectEntity) -> Unit,
    onDelete: (() -> Unit)?,
    title: String? = null,
    confirmLabel: String = "Speichern",
) {
    var name by remember { mutableStateOf(project.name) }
    var clientId by remember { mutableStateOf(project.clientId) }
    var color by remember { mutableStateOf(project.color) }
    var rate by remember { mutableStateOf(project.hourlyRate?.let { Fmt.decimal(it) } ?: "") }
    var billable by remember { mutableStateOf(project.billable) }
    var archived by remember { mutableStateOf(project.archived) }
    var ref by remember { mutableStateOf(project.externalRef ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }
    val tmetric = rememberTMetricConfig()
    val tmetricRemote = rememberTMetricProjects(tmetric)
    var tmetricChoice by remember {
        mutableStateOf<Long?>(
            when {
                tmetric == null -> TMetricChoiceAuto
                project.id in tmetric.excludedProjects -> TMetricChoiceSkip
                else -> tmetric.projectMap[project.id] ?: TMetricChoiceAuto
            },
        )
    }
    val container = LocalContainer.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title ?: if (project.id.isEmpty()) "Neues Projekt" else "Projekt bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                val clientOptions = listOf<ClientEntity?>(null) + clients.filter { !it.archived || it.id == clientId }
                SimpleDropdown(
                    label = "Kunde",
                    options = clientOptions,
                    selected = clients.firstOrNull { it.id == clientId },
                    optionLabel = { it?.name ?: "Kein Kunde" },
                    onSelect = { clientId = it?.id },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProjectColors.forEach { c ->
                        Box(
                            Modifier
                                .size(32.dp)
                                .background(Color(c), CircleShape)
                                .border(
                                    width = if (c == color) 3.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape,
                                )
                                .clickable { color = c },
                        )
                    }
                }
                OutlinedTextField(
                    rate, { v -> rate = v.filter { it.isDigit() || it == ',' || it == '.' } },
                    label = { Text("Stundensatz (€)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(ref, { ref = it }, label = { Text("Externe Kennung (optional)") }, singleLine = true,
                    supportingText = { Text("Wird an Schnittstellen mitgesendet, z. B. Ticket oder Kostenstelle") })
                if (tmetric != null && tmetricRemote != null) {
                    val clientName = clients.firstOrNull { it.id == clientId }?.name
                    val auto = app.tikr.tmetric.TMetricConnector.matchProject(name, clientName, tmetricRemote)
                    SimpleDropdown(
                        label = "TMetric-Projekt",
                        options = listOf<Long?>(TMetricChoiceAuto, TMetricChoiceSkip) + tmetricRemote.filter { it.active }.map { it.id },
                        selected = tmetricChoice,
                        optionLabel = { c ->
                            when (c) {
                                TMetricChoiceAuto -> auto?.let { "Automatisch: ${it.name}" }
                                    ?: if (tmetric.sendUnmatched) "Kein Gegenstück · ohne Projekt übertragen"
                                    else "Kein Gegenstück · nicht übertragen"
                                TMetricChoiceSkip -> "Nicht übertragen"
                                else -> tmetricRemote.firstOrNull { it.id == c }?.let { listOfNotNull(it.name, it.client).joinToString(" · ") } ?: "?"
                            }
                        },
                        onSelect = { tmetricChoice = it },
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Abrechenbar", Modifier.weight(1f))
                    Switch(billable, { billable = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Archiviert", Modifier.weight(1f))
                    Switch(archived, { archived = it })
                }
                if (onDelete != null) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("Projekt löschen", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    val id = project.id.ifEmpty { java.util.UUID.randomUUID().toString() }
                    if (tmetric != null && tmetricRemote != null) {
                        container.appScope.launch { container.repository.setTMetricChoice(id, tmetricChoice) }
                    }
                    onSave(
                        project.copy(
                            id = id,
                            name = name.trim(),
                            clientId = clientId,
                            color = color,
                            hourlyRate = rate.replace(',', '.').toDoubleOrNull(),
                            billable = billable,
                            archived = archived,
                            externalRef = ref.trim().ifEmpty { null },
                        ),
                    )
                    onDismiss()
                },
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
    if (confirmDelete && onDelete != null) {
        ConfirmDialog(
            "Projekt löschen?",
            "Bestehende Einträge bleiben erhalten, verlieren aber die Projektzuordnung. Alternativ kannst du das Projekt archivieren.",
            "Löschen",
            onDismiss = { confirmDelete = false },
        ) {
            onDelete()
            onDismiss()
        }
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    archived: Boolean?,
    onDismiss: () -> Unit,
    onSave: (String, Boolean) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var name by remember { mutableStateOf(initial) }
    var isArchived by remember { mutableStateOf(archived ?: false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                if (archived != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Archiviert", Modifier.weight(1f))
                        Switch(isArchived, { isArchived = it })
                    }
                }
                if (onDelete != null) {
                    TextButton(onClick = { onDelete(); onDismiss() }) {
                        Text("Löschen", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim(), isArchived); onDismiss() }) {
                Text("Speichern")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** Auswahl im Projekt-Dialog: TMetric-Projekt-ID oder eine der beiden Sonderwahlen. */
internal const val TMetricChoiceAuto = -1L
internal const val TMetricChoiceSkip = -2L

/** TMetric-Projekte aus dem Zwischenspeicher; lädt sie nach, wenn noch keine da sind. */
@Composable
internal fun rememberTMetricProjects(config: app.tikr.tmetric.TMetricConfig?): List<app.tikr.tmetric.TMetricProject>? {
    if (config == null) return null
    val context = LocalContext.current
    val version by app.tikr.tmetric.TMetricProjectCache.version.collectAsStateWithLifecycle()
    LaunchedEffect(config.accountId) {
        if (app.tikr.tmetric.TMetricProjectCache.get(context, config.accountId) == null && config.token.isNotBlank()) {
            runCatching {
                app.tikr.tmetric.TMetricClient(app.tikr.integration.ConnectorFactory.sharedHttpClient, config.token)
                    .projects(config.accountId)
            }.onSuccess { app.tikr.tmetric.TMetricProjectCache.put(context, config.accountId, it) }
        }
    }
    return remember(version, config.accountId) { app.tikr.tmetric.TMetricProjectCache.get(context, config.accountId) }
}
