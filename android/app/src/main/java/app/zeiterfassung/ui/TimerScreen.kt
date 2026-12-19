@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.zeiterfassung.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zeiterfassung.data.db.EntryWithDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

fun secondTicker() = flow {
    while (true) {
        emit(System.currentTimeMillis())
        delay(1000 - System.currentTimeMillis() % 1000)
    }
}.flowOn(Dispatchers.Default)

@Composable
fun TimerScreen(onEdit: (String) -> Unit) {
    val repo = LocalContainer.current.repository
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val today = LocalDate.now(zone)
    val running by repo.observeRunning().collectAsStateWithLifecycle(null)
    val projects by repo.observeProjects().collectAsStateWithLifecycle(emptyList())
    val recentIds by repo.observeRecentProjectIds().collectAsStateWithLifecycle(emptyList())
    val todayEntries by remember(today) {
        repo.observeRange(today.atStartOfDay(zone).toInstant().toEpochMilli(),
            today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
    }.collectAsStateWithLifecycle(emptyList())

    // Sekundentakt außerhalb der Kompositions-Uhr, nur solange der Bildschirm sichtbar ist.
    val now by remember { secondTicker() }.collectAsStateWithLifecycle(System.currentTimeMillis())

    var projectId by rememberSaveable { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var tags by rememberSaveable { mutableStateOf("") }

    Scaffold(topBar = { TopAppBar(title = { Text("Timer") }) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            val r = running
            if (r != null) {
                RunningCard(r, now, onStop = { scope.launch { repo.stopTimer() } }, onEdit = { onEdit(r.entry.id) })
            } else {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(Fmt.clock(0), fontSize = 44.sp, fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.outline)
                        ProjectDropdown(projects, projectId, { projectId = it })
                        OutlinedTextField(note, { note = it }, label = { Text("Notiz") },
                            modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(tags, { tags = it }, label = { Text("Tags (kommagetrennt)") },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                scope.launch {
                                    repo.startTimer(projectId, note.trim(), tags.split(','))
                                    note = ""
                                    tags = ""
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Start")
                        }
                    }
                }
            }

            val recent = recentIds.mapNotNull { id -> projects.firstOrNull { it.project.id == id && !it.project.archived } }
            if (recent.isNotEmpty()) {
                SectionHeader(if (r == null) "Schnellstart" else "Wechseln zu")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    recent.forEach { p ->
                        AssistChip(
                            onClick = { scope.launch { repo.startTimer(p.project.id) } },
                            label = { Text(p.project.name) },
                            leadingIcon = { ColorDot(p.project.color) },
                        )
                    }
                }
            }

            val total = todayEntries.sumOf { netSeconds(it, now) }
            SectionHeader("Heute · ${Fmt.duration(total)}")
            if (todayEntries.isEmpty()) {
                Text("Noch keine Einträge.", color = MaterialTheme.colorScheme.outline)
            }
            todayEntries.forEach { e ->
                EntryRow(e, now, onClick = { onEdit(e.entry.id) })
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun RunningCard(r: EntryWithDetails, now: Long, onStop: () -> Unit, onEdit: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                Fmt.clock((now - r.entry.startEpochMs) / 1000 - r.entry.breakSeconds),
                fontSize = 44.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                ColorDot(r.project?.project?.color)
                Spacer(Modifier.width(8.dp))
                Text(r.project?.let { projectLabel(it) } ?: "Ohne Projekt", style = MaterialTheme.typography.titleMedium)
            }
            if (r.entry.note.isNotBlank()) Text(r.entry.note)
            if (r.tags.isNotEmpty()) {
                Text(r.tags.joinToString { "#${it.name}" }, color = MaterialTheme.colorScheme.outline)
            }
            Text("seit ${Fmt.time(r.entry.startEpochMs)}", color = MaterialTheme.colorScheme.outline)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onStop,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.weight(1f).height(52.dp),
                ) {
                    Icon(Icons.Default.Stop, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Stopp")
                }
                OutlinedButton(onClick = onEdit, modifier = Modifier.height(52.dp)) {
                    Icon(Icons.Default.Edit, "Bearbeiten")
                }
            }
        }
    }
}

fun netSeconds(e: EntryWithDetails, now: Long): Long =
    maxOf(0L, ((e.entry.endEpochMs ?: now) - e.entry.startEpochMs) / 1000 - e.entry.breakSeconds)

@Composable
fun EntryRow(e: EntryWithDetails, now: Long, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ColorDot(e.project?.project?.color)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                e.project?.let { projectLabel(it) } ?: "Ohne Projekt",
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = buildList {
                add(Fmt.time(e.entry.startEpochMs) + " – " + (e.entry.endEpochMs?.let { Fmt.time(it) } ?: "läuft"))
                if (e.entry.breakSeconds > 0) add("Pause ${e.entry.breakSeconds / 60} min")
                if (e.entry.note.isNotBlank()) add(e.entry.note)
                if (e.tags.isNotEmpty()) add(e.tags.joinToString(" ") { "#${it.name}" })
            }.joinToString(" · ")
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(
            Fmt.duration(netSeconds(e, now)),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (e.entry.endEpochMs == null) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
