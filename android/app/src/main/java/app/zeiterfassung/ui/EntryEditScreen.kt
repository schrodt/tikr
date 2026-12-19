@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.zeiterfassung.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zeiterfassung.data.EntryDraft
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@Composable
fun EntryEditScreen(entryId: String?, onDone: () -> Unit) {
    val repo = LocalContainer.current.repository
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val projects by repo.observeProjects().collectAsStateWithLifecycle(emptyList())
    val allTags by repo.observeTags().collectAsStateWithLifecycle(emptyList())

    val nowTime = LocalTime.now(zone).truncatedTo(ChronoUnit.MINUTES)
    var loaded by rememberSaveable { mutableStateOf(entryId == null) }
    var date by rememberSaveable { mutableStateOf(LocalDate.now(zone).toString()) }
    var start by rememberSaveable { mutableStateOf(nowTime.minusHours(1).toString()) }
    var end by rememberSaveable { mutableStateOf(nowTime.toString()) }
    var running by rememberSaveable { mutableStateOf(false) }
    var breakMinutes by rememberSaveable { mutableStateOf("0") }
    var projectId by rememberSaveable { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var tags by rememberSaveable { mutableStateOf("") }
    var billable by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var sendToTMetric by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val tmetric = rememberTMetricConfig()
    var picker by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(entryId) {
        if (entryId != null && !loaded) {
            val d = repo.getEntry(entryId)
            if (d == null) {
                onDone()
                return@LaunchedEffect
            }
            val s = Instant.ofEpochMilli(d.entry.startEpochMs).atZone(zone)
            date = s.toLocalDate().toString()
            start = s.toLocalTime().truncatedTo(ChronoUnit.MINUTES).toString()
            running = d.entry.endEpochMs == null
            end = (d.entry.endEpochMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime() } ?: nowTime)
                .truncatedTo(ChronoUnit.MINUTES).toString()
            breakMinutes = (d.entry.breakSeconds / 60).toString()
            projectId = d.entry.projectId
            note = d.entry.note
            tags = d.tags.joinToString(", ") { it.name }
            billable = d.entry.billable
            sendToTMetric = d.entry.sendToTMetric
            loaded = true
        }
    }

    val selectedProject = projects.firstOrNull { it.project.id == projectId }
    val effectiveBillable = billable ?: selectedProject?.project?.billable ?: false
    val startDateTime = LocalDate.parse(date).atTime(LocalTime.parse(start))
    val endTime = LocalTime.parse(end)
    // Ende vor Beginn = über Mitternacht.
    val endDateTime = LocalDate.parse(date).let { if (endTime < LocalTime.parse(start)) it.plusDays(1) else it }.atTime(endTime)
    val netMinutes = ChronoUnit.MINUTES.between(startDateTime, endDateTime) - (breakMinutes.toLongOrNull() ?: 0)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (entryId == null) "Neuer Eintrag" else "Eintrag bearbeiten") },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                },
                actions = {
                    if (entryId != null) {
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Löschen") }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = { picker = "date" }, modifier = Modifier.fillMaxWidth()) {
                Text("Datum: " + Fmt.day(LocalDate.parse(date)))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = "start" }, modifier = Modifier.weight(1f)) {
                    Text("Beginn $start")
                }
                OutlinedButton(onClick = { picker = "end" }, enabled = !running, modifier = Modifier.weight(1f)) {
                    Text(if (running) "Ende: läuft" else "Ende $end")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Timer läuft noch", modifier = Modifier.weight(1f))
                Switch(checked = running, onCheckedChange = { running = it })
            }
            OutlinedTextField(
                breakMinutes,
                { v -> breakMinutes = v.filter { it.isDigit() }.take(4) },
                label = { Text("Pause (Minuten)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!running) {
                Text(
                    "Arbeitszeit: " + Fmt.duration(netMinutes * 60),
                    color = if (netMinutes < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
            ProjectDropdown(projects, projectId, { projectId = it; billable = null })
            OutlinedTextField(note, { note = it }, label = { Text("Notiz") }, minLines = 2,
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(tags, { tags = it }, label = { Text("Tags (kommagetrennt)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            if (allTags.isNotEmpty()) {
                val current = tags.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    allTags.forEach { t ->
                        val on = t.name.lowercase() in current
                        FilterChip(
                            selected = on,
                            onClick = {
                                val list = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                tags = if (on) {
                                    list.filterNot { it.equals(t.name, true) }.joinToString(", ")
                                } else {
                                    (list + t.name).joinToString(", ")
                                }
                            },
                            label = { Text(t.name) },
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Abrechenbar", modifier = Modifier.weight(1f))
                Switch(checked = effectiveBillable, onCheckedChange = { billable = it })
            }
            if (tmetric != null) {
                val default = tmetric.projectDefault(projectId)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("An TMetric senden")
                        Text(
                            if (sendToTMetric == null) "Vorgabe des Projekts" else "Abweichend von der Projektvorgabe",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    Switch(
                        checked = sendToTMetric ?: default,
                        // Zurück auf den Wert der Vorgabe = wieder der Vorgabe folgen.
                        onCheckedChange = { sendToTMetric = if (it == default) null else it },
                    )
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = {
                    val startMs = startDateTime.atZone(zone).toInstant().toEpochMilli()
                    val endMs = if (running) null else endDateTime.atZone(zone).toInstant().toEpochMilli()
                    if (!running && netMinutes < 0) {
                        error = "Die Pause ist länger als die Arbeitszeit."
                        return@Button
                    }
                    scope.launch {
                        try {
                            repo.saveEntry(
                                EntryDraft(
                                    id = entryId,
                                    projectId = projectId,
                                    startEpochMs = startMs,
                                    endEpochMs = endMs,
                                    breakSeconds = (breakMinutes.toLongOrNull() ?: 0) * 60,
                                    note = note,
                                    tagNames = tags.split(','),
                                    billable = effectiveBillable,
                                    sendToTMetric = sendToTMetric,
                                    setSendToTMetric = true,
                                ),
                            )
                        } catch (e: IllegalArgumentException) {
                            error = e.message
                            return@launch
                        }
                        onDone()
                    }
                },
                enabled = loaded,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Speichern") }
        }
    }

    when (picker) {
        "date" -> DatePickerDialogField(LocalDate.parse(date), { picker = null }) { date = it.toString() }
        "start" -> TimePickerDialogField(LocalTime.parse(start), "Beginn", { picker = null }) { start = it.toString() }
        "end" -> TimePickerDialogField(LocalTime.parse(end), "Ende", { picker = null }) { end = it.toString() }
    }
    if (confirmDelete && entryId != null) {
        ConfirmDialog(
            title = "Eintrag löschen?",
            text = "Der Eintrag wird entfernt. Angebundene Schnittstellen erhalten ein Lösch-Ereignis.",
            confirm = "Löschen",
            onDismiss = { confirmDelete = false },
        ) {
            scope.launch {
                repo.deleteEntry(entryId)
                onDone()
            }
        }
    }
}
