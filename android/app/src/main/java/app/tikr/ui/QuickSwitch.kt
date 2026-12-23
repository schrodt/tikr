package app.tikr.ui

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.style.TextAlign
import app.tikr.R
import app.tikr.timer.Haptics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.data.TimeRepository
import app.tikr.data.db.ProjectEntity
import app.tikr.data.db.ProjectWithClient
import kotlinx.coroutines.launch
import java.util.UUID

/** Legt ein neues Projekt an und startet (bzw. wechselt) den Timer darauf. @return Projekt-ID */
suspend fun TimeRepository.createProjectAndStart(project: ProjectEntity): String {
    val saved = project.copy(id = project.id.ifEmpty { UUID.randomUUID().toString() }, name = project.name.trim())
    saveProject(saved)
    startTimer(saved.id)
    return saved.id
}

/** So viele zuletzt genutzte Projekte zeigt der Schnellstart. */
const val QuickSwitchSize = 8

/**
 * Schnellstart bzw. Projektwechsel auf dem Heute-Bildschirm: zuletzt genutzte Projekte als Kacheln,
 * dazu immer „Anderes Projekt“ (Suche über alle) und „Neues Projekt“. Ein Wechsel beendet den
 * laufenden Abschnitt und startet ab jetzt einen neuen Eintrag.
 */
@Composable
fun QuickSwitch(
    recent: List<ProjectWithClient>,
    all: List<ProjectWithClient>,
    runningProjectId: String?,
    running: Boolean,
) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val clients by repo.observeClients().collectAsStateWithLifecycle(emptyList())
    val palette = projectColors()
    var pick by remember { mutableStateOf(false) }
    var create by remember { mutableStateOf<ProjectEntity?>(null) }

    fun start(projectId: String?) {
        if (running && projectId == runningProjectId) return
        scope.launch { Haptics.around(context) { repo.startTimer(projectId) } }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (running) stringResource(R.string.quick_switch_project) else stringResource(R.string.quick_quick_start),
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        )
        if (running) {
            Text(
                stringResource(R.string.quick_switch_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )
        }
        val large = isLargeFont()
        recent.chunked(if (large) 1 else 2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { p ->
                    ProjectTile(p, active = running && p.project.id == runningProjectId, Modifier.weight(1f)) {
                        start(p.project.id)
                    }
                }
                if (row.size == 1 && !large) Spacer(Modifier.weight(1f))
            }
        }
        ButtonPair(spacing = 8.dp, first = { width ->
            FilledTonalButton(
                onClick = { pick = true }, shape = RoundedCornerShape(16.dp),
                modifier = width.heightIn(min = 52.dp),
            ) {
                Icon(Icons.Default.Search, null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.quick_other_project), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }, second = { width ->
            OutlinedButton(
                onClick = {
                    create = ProjectEntity(id = "", name = "", color = palette[all.size % palette.size])
                },
                shape = RoundedCornerShape(16.dp),
                modifier = width.heightIn(min = 52.dp),
            ) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.quick_new_project), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        })
    }

    if (pick) {
        ProjectPickerDialog(
            projects = all.filter { !it.project.archived },
            runningProjectId = runningProjectId.takeIf { running },
            onDismiss = { pick = false },
            onPick = { id ->
                pick = false
                start(id)
            },
        )
    }
    create?.let { p ->
        ProjectDialog(
            project = p,
            clients = clients,
            onDismiss = { create = null },
            onSave = { new ->
                scope.launch { Haptics.around(context) { repo.createProjectAndStart(new) } }
            },
            onDelete = null,
            title = stringResource(R.string.quick_new_project),
            confirmLabel = if (running) stringResource(R.string.quick_create_and_switch) else stringResource(R.string.quick_create_and_start),
        )
    }
}

@Composable
private fun ProjectTile(p: ProjectWithClient, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.heightIn(min = 60.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            ColorDot(p.project.color)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                // Ein einzelnes langes Wort wird lieber etwas kleiner als mitten im Wort umgebrochen.
                val oneWord = !isLargeFont() && ' ' !in p.project.name
                Text(
                    breakable(p.project.name), style = MaterialTheme.typography.titleSmall.wrapping(),
                    maxLines = if (oneWord) 1 else 2, softWrap = !oneWord, overflow = TextOverflow.Ellipsis,
                    autoSize = if (oneWord) TextAutoSize.StepBased(11.sp, MaterialTheme.typography.titleSmall.fontSize, 0.5.sp) else null,
                )
                val sub = if (active) stringResource(R.string.today_running) else p.client?.name
                if (sub != null) {
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun ProjectPickerDialog(
    projects: List<ProjectWithClient>,
    runningProjectId: String?,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val choose: (String?) -> Unit = { id -> focus.clearFocus(force = true); onPick(id) }
    val q = query.trim()
    val shown = projects
        .filter { q.isEmpty() || it.project.name.contains(q, true) || it.client?.name?.contains(q, true) == true }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { projectLabel(it) })
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
        ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp)) {
            Text(stringResource(R.string.quick_choose_project), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                query, { query = it }, singleLine = true,
                label = { Text(stringResource(R.string.quick_search)) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
            val noProject = stringResource(R.string.common_no_project)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                if (q.isEmpty()) {
                    item { PickerRow(noProject, null, null, active = false) { choose(null) } }
                }
                items(shown, key = { it.project.id }) { p ->
                    PickerRow(p.project.name, p.client?.name, p.project.color, active = p.project.id == runningProjectId) {
                        choose(p.project.id)
                    }
                }
                if (shown.isEmpty()) {
                    item {
                        Text(stringResource(R.string.quick_no_project_found), color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(vertical = 16.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
            }
        }
        }
    }
}

@Composable
private fun PickerRow(title: String, subtitle: String?, color: Long?, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !active, onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (color != null) ColorDot(color) else Spacer(Modifier.width(12.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            val sub = listOfNotNull(subtitle, stringResource(R.string.today_running).takeIf { active }).joinToString(" · ")
            if (sub.isNotEmpty()) {
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
    HorizontalDivider()
}
