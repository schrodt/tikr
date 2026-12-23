@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.tikr.ui

import androidx.compose.foundation.selection.toggleable
import app.tikr.integration.Targets
import app.tikr.integration.TargetStep
import app.tikr.data.db.ConnectorEntity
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import app.tikr.R
import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.data.db.TagEntity
import kotlinx.coroutines.launch
import java.util.UUID
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip

/** Testmarke der Farbfelder im Projekt-Dialog. */
const val COLOR_SWATCH = "color-swatch"

/** Farbfelder mit 48 dp Tippfläche, der Farbpunkt selbst bleibt 32 dp. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColorPicker(colors: List<Long>, selected: Long, onSelect: (Long) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        colors.forEach { c ->
            Box(
                Modifier.size(48.dp).testTag(COLOR_SWATCH).clip(CircleShape).clickable { onSelect(c) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(32.dp)
                        .background(Color(c), CircleShape)
                        .border(
                            width = if (c == selected) 3.dp else 0.dp,
                            color = MaterialTheme.colorScheme.onSurface,
                            shape = CircleShape,
                        ),
                )
            }
        }
    }
}

@Composable
fun ManageScreen() {
    val repo = LocalContainer.current.repository
    val scope = rememberCoroutineScope()
    val projects by repo.observeProjects().collectAsStateWithLifecycle(emptyList())
    val clients by repo.observeClients().collectAsStateWithLifecycle(emptyList())
    val tags by repo.observeTags().collectAsStateWithLifecycle(emptyList())
    val palette = projectColors()
    var tab by rememberSaveable { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var editProject by remember { mutableStateOf<ProjectEntity?>(null) }
    var editClient by remember { mutableStateOf<ClientEntity?>(null) }
    var editTag by remember { mutableStateOf<TagEntity?>(null) }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.manage_title), Modifier.heading()) }) },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                when (tab) {
                    0 -> editProject = ProjectEntity(id = "", name = "", color = palette[projects.size % palette.size])
                    1 -> editClient = ClientEntity(id = "", name = "")
                    else -> editTag = TagEntity(id = "", name = "")
                }
            }) { Icon(Icons.Default.Add, stringResource(R.string.common_add)) }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                listOf(
                    stringResource(R.string.manage_title),
                    stringResource(R.string.manage_tab_clients),
                    stringResource(R.string.common_tags),
                ).forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i; query = "" }, text = { FitText(t) })
                }
            }
            val hasItems = when (tab) {
                0 -> projects.isNotEmpty()
                1 -> clients.isNotEmpty()
                else -> tags.isNotEmpty()
            }
            if (hasItems) {
                OutlinedTextField(
                    query, { query = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.quick_search)) },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, stringResource(R.string.manage_search_clear))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
                )
            }
            val shownProjects = projects.filter {
                matchesSearch(query, it.project.name, it.client?.name, it.project.externalRef)
            }
            val shownClients = clients.filter { matchesSearch(query, it.name) }
            val shownTags = tags.filter { matchesSearch(query, it.name) }
            val noHits = hasItems && when (tab) {
                0 -> shownProjects.isEmpty()
                1 -> shownClients.isEmpty()
                else -> shownTags.isEmpty()
            }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                if (noHits) item { Hint(stringResource(R.string.manage_search_none, query.trim())) }
                when (tab) {
                    0 -> {
                        if (projects.isEmpty()) item { Hint(stringResource(R.string.manage_projects_empty)) }
                        items(shownProjects, key = { it.project.id }) { p ->
                            ListRow(
                                title = if (p.project.archived) stringResource(R.string.manage_archived_suffix, p.project.name) else p.project.name,
                                subtitle = listOfNotNull(
                                    if (p.project.isPrivate) stringResource(R.string.label_private_short) else null,
                                    app.tikr.overview.overviewNumber(p.project.externalRef)?.let { stringResource(R.string.overview_shared_label, it) },
                                    p.client?.name,
                                    p.project.hourlyRate?.let { Fmt.money(it) + "/h" },
                                    if (p.project.billable) stringResource(R.string.manage_billable_lower) else null,
                                    p.project.externalRef?.takeIf { it.isNotBlank() && app.tikr.overview.overviewNumber(it) == null }
                                        ?.let { stringResource(R.string.manage_ref, it) },
                                ).joinToString(" · "),
                                color = p.project.color,
                                onClick = { editProject = p.project },
                            )
                        }
                    }
                    1 -> {
                        if (clients.isEmpty()) item { Hint(stringResource(R.string.manage_clients_empty)) }
                        items(shownClients, key = { it.id }) { c ->
                            val count = projects.count { it.project.clientId == c.id }
                            ListRow(if (c.archived) stringResource(R.string.manage_archived_suffix, c.name) else c.name,
                                pluralStringResource(R.plurals.manage_client_projects, count, count), null) { editClient = c }
                        }
                    }
                    else -> {
                        if (tags.isEmpty()) item { Hint(stringResource(R.string.manage_tags_empty)) }
                        items(shownTags, key = { it.id }) { t -> ListRow("#${t.name}", null, null) { editTag = t } }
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
            title = stringResource(if (c.id.isEmpty()) R.string.manage_client_new else R.string.manage_client_edit),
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
            title = stringResource(if (t.id.isEmpty()) R.string.manage_tag_new else R.string.manage_tag_edit),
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
    confirmLabel: String = stringResource(R.string.common_save),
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
                else -> tmetric.projectMap[project.id] ?: TMetricChoiceAuto
            },
        )
    }
    val container = LocalContainer.current
    val connectors by container.repository.observeConnectors().collectAsStateWithLifecycle(emptyList())
    // Neue Projekte bekommen schon beim Anlegen eine ID, damit die Vorgaben der Verbindungen gelten.
    val projectId = remember { project.id.ifEmpty { java.util.UUID.randomUUID().toString() } }
    var targetChoices by remember { mutableStateOf(emptyMap<String, Boolean>()) }
    var private by remember { mutableStateOf(project.isPrivate) }
    // Geteilte Projekte pflegt die Projektübersicht: Name und Kunde sind hier fest.
    val shared = rememberOverview() != null && app.tikr.overview.overviewNumber(project.externalRef) != null
    val allProjects by container.repository.observeProjects().collectAsStateWithLifecycle(emptyList())
    // Projektangaben, wie sie nach dem Speichern gelten.
    fun edited() = project.copy(id = projectId, isPrivate = private, externalRef = ref.trim().ifEmpty { null })
    fun directory() = Targets.directory(allProjects.map { it.project }.filter { it.id != projectId } + edited(), connectors)
    var pending by remember { mutableStateOf<Pair<List<ConnectorEntity>, List<TargetStep>>?>(null) }
    val scope = rememberCoroutineScope()
    // Projekt ohne Gegenstück in TMetric, während solche nicht übertragen werden: Haken leer, bis man ihn setzt.
    val noCounterpart = tmetric != null && tmetricRemote != null && !tmetric.sendUnmatched &&
        tmetricChoice == TMetricChoiceAuto && projectId !in tmetric.includedUnmatched &&
        app.tikr.tmetric.TMetricConnector.matchProject(name, clients.firstOrNull { it.id == clientId }?.name, tmetricRemote) == null &&
        ref.trim().removePrefix("tmetric:").toLongOrNull() == null
    fun isTMetric(c: ConnectorEntity) = c.type == app.tikr.integration.ConnectorType.TMETRIC.name
    // Wird das Projekt privat, verfallen die bisherigen Einzelhaken.
    fun base(c: ConnectorEntity) = if (private && !project.isPrivate) Targets.withoutChoice(c, projectId) else c
    fun checked(c: ConnectorEntity) =
        targetChoices[c.id] ?: (Targets.includesProject(base(c), projectId, directory()) && !(noCounterpart && isTMetric(c)))
    // Die bewusste Wahl merkt sich auch, dass trotz fehlendem Gegenstück gesendet werden soll.
    fun chosen(c: ConnectorEntity): ConnectorEntity {
        val next = Targets.withProject(base(c), projectId, checked(c), directory())
        val own = targetChoices[c.id] ?: return next
        return Targets.withoutCounterpart(next, projectId, own && tmetric?.sendUnmatched == false)
    }

    fun save(changed: List<ConnectorEntity>, confirmed: List<TargetStep>) {
        val choice = tmetricChoice
        val map = tmetric != null && tmetricRemote != null
        // Im App-Bereich, weil der Dialog gleich geschlossen wird.
        container.appScope.launch {
            if (map) container.repository.setTMetricChoice(projectId, choice)
            // Nach der Zuordnung neu lesen, damit sie nicht überschrieben wird.
            val fresh = changed.mapNotNull { c -> container.repository.getConnector(c.id)?.let { chosen(it) } }
            container.repository.applyTargetChange(fresh, confirmed)
        }
        onSave(
            project.copy(
                id = projectId,
                name = name.trim(),
                clientId = clientId,
                color = color,
                hourlyRate = rate.replace(',', '.').toDoubleOrNull(),
                billable = billable,
                archived = archived,
                externalRef = ref.trim().ifEmpty { null },
                isPrivate = private,
            ),
        )
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title ?: stringResource(if (project.id.isEmpty()) R.string.manage_project_new else R.string.manage_project_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shared) {
                    Text(stringResource(R.string.overview_shared_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline)
                }
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.common_name)) }, singleLine = true,
                    readOnly = shared, enabled = !shared)
                val clientOptions = listOf<ClientEntity?>(null) + clients.filter { !it.archived || it.id == clientId }
                val noClient = stringResource(R.string.manage_no_client)
                if (shared) {
                    Text(stringResource(R.string.common_client) + ": " + (clients.firstOrNull { it.id == clientId }?.name ?: noClient))
                } else {
                    SimpleDropdown(
                        label = stringResource(R.string.common_client),
                        options = clientOptions,
                        selected = clients.firstOrNull { it.id == clientId },
                        optionLabel = { it?.name ?: noClient },
                        onSelect = { clientId = it?.id },
                    )
                }
                ColorPicker(projectColors(), color) { color = it }
                OutlinedTextField(
                    rate, { v -> rate = v.filter { it.isDigit() || it == ',' || it == '.' } },
                    label = { Text(stringResource(R.string.manage_hourly_rate)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                if (!shared) OutlinedTextField(ref, { ref = it }, label = { Text(stringResource(R.string.manage_external_ref)) }, singleLine = true,
                    supportingText = { Text(stringResource(R.string.manage_external_ref_hint)) })
                if (!shared) Row(Modifier.fillMaxWidth().toggleable(private, role = androidx.compose.ui.semantics.Role.Switch) { private = it },
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.project_private))
                        Text(stringResource(R.string.project_private_hint), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline)
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(private, onCheckedChange = null)
                }
                if (tmetric != null && tmetricRemote != null && !private) {
                    val clientName = clients.firstOrNull { it.id == clientId }?.name
                    val auto = app.tikr.tmetric.TMetricConnector.matchProject(name, clientName, tmetricRemote)
                    val autoLabel = auto?.let { stringResource(R.string.manage_tmetric_auto, it.name) }
                        ?: stringResource(
                            if (tmetric.sendUnmatched || connectors.any { isTMetric(it) && checked(it) }) {
                                R.string.manage_tmetric_no_match_send
                            } else {
                                R.string.manage_tmetric_no_match_skip
                            },
                        )
                    SimpleDropdown(
                        label = stringResource(R.string.manage_tmetric_project),
                        options = listOf<Long?>(TMetricChoiceAuto) + tmetricRemote.filter { it.active }.map { it.id },
                        selected = tmetricChoice,
                        optionLabel = { c ->
                            when (c) {
                                TMetricChoiceAuto -> autoLabel
                                else -> tmetricRemote.firstOrNull { it.id == c }?.let { listOfNotNull(it.name, it.client).joinToString(" · ") } ?: "?"
                            }
                        },
                        onSelect = { tmetricChoice = it },
                    )
                }
                ProjectTargets(connectors.filter { !(private && Targets.neverPrivate(it)) }, ::checked) { c, on ->
                    targetChoices = targetChoices + (c.id to on)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.common_billable), Modifier.weight(1f))
                    Switch(billable, { billable = it })
                }
                if (!shared) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.manage_archived), Modifier.weight(1f))
                    Switch(archived, { archived = it })
                }
                if (onDelete != null && !shared) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text(stringResource(R.string.manage_project_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    scope.launch {
                        val changed = connectors.mapNotNull { c -> chosen(c).takeIf { it != c } }
                        // Auch ohne geänderte Einstellung kann „privat“ ändern, was ein Ziel bekommt.
                        val affected = if (private != project.isPrivate) connectors.filter { it.enabled } else changed
                        val steps = affected.flatMap { c ->
                            val old = connectors.first { it.id == c.id }
                            container.repository.planTargetChange(old, changed.firstOrNull { it.id == c.id } ?: old, directory())
                        }
                        if (steps.isEmpty()) save(changed, emptyList()) else pending = changed to steps
                    }
                },
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
    pending?.let { (changed, steps) ->
        TargetChangeDialogs(steps, onCancel = { pending = null }) { confirmed ->
            pending = null
            save(changed, confirmed)
        }
    }
    if (confirmDelete && onDelete != null) {
        ConfirmDialog(
            stringResource(R.string.manage_project_delete_title),
            stringResource(R.string.manage_project_delete_text),
            stringResource(R.string.common_delete),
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
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.common_name)) }, singleLine = true)
                if (archived != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.manage_archived), Modifier.weight(1f))
                        Switch(isArchived, { isArchived = it })
                    }
                }
                if (onDelete != null) {
                    TextButton(onClick = { onDelete(); onDismiss() }) {
                        Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim(), isArchived); onDismiss() }) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

/** Auswahl im Projekt-Dialog: TMetric-Projekt-ID oder eine der beiden Sonderwahlen. */
internal const val TMetricChoiceAuto = -1L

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

/**
 * Suche in der Projektansicht (#32): jedes Wort der Suche muss in einem der Felder vorkommen,
 * ohne Rücksicht auf Groß-/Kleinschreibung und Akzente („muller“ findet „Müller“).
 */
fun matchesSearch(query: String, vararg fields: String?): Boolean {
    val words = normalizeForSearch(query).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return true
    val haystack = fields.filterNotNull().joinToString(" ") { normalizeForSearch(it) }
    return words.all { it in haystack }
}

private val diacritics = Regex("\\p{Mn}+")

private fun normalizeForSearch(s: String): String =
    java.text.Normalizer.normalize(s.lowercase().replace("ß", "ss"), java.text.Normalizer.Form.NFD)
        .replace(diacritics, "")
        .replace(Regex("\\s+"), " ")
        .trim()
