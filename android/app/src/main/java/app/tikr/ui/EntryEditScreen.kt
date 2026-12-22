@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.tikr.ui

import app.tikr.integration.Targets
import app.tikr.integration.ConnectorType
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import app.tikr.data.EntryDraft
import app.tikr.i18n.tr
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
    // Gestempelte Pausen (#45) als Start/Ende-Paare, nur zur Anzeige
    var stampedBreaks by rememberSaveable { mutableStateOf(LongArray(0)) }
    var projectId by rememberSaveable { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var tags by rememberSaveable { mutableStateOf("") }
    var billable by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var sendToTMetric by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var orderLine by rememberSaveable { mutableStateOf<String?>(null) }
    var timeType by rememberSaveable { mutableStateOf<String?>(null) }
    val tmetric = rememberTMetricConfig()
    val connectors by repo.observeConnectors().collectAsStateWithLifecycle(emptyList())
    // Eigene Wahl je weiterer Verbindung (außer TMetric), als „id=true“ für rememberSaveable.
    var targetOverrides by rememberSaveable { mutableStateOf(arrayOf<String>()) }
    fun overrides() = targetOverrides.associate { it.substringBeforeLast('=') to it.substringAfterLast('=').toBoolean() }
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
            stampedBreaks = d.entry.breaks.flatMap { listOf(it.startMs, it.endMs) }.toLongArray()
            projectId = d.entry.projectId
            note = d.entry.note
            tags = d.tags.joinToString(", ") { it.name }
            billable = d.entry.billable
            sendToTMetric = d.entry.sendToTMetric
            orderLine = d.entry.orderLine
            timeType = d.entry.timeType
            targetOverrides = d.entry.targetOverrides.map { "${it.key}=${it.value}" }.toTypedArray()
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
                title = { Text(stringResource(if (entryId == null) R.string.entry_title_new else R.string.entry_title_edit)) },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) }
                },
                actions = {
                    if (entryId != null) {
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, stringResource(R.string.common_delete)) }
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
                Text(stringResource(R.string.entry_date, Fmt.day(LocalDate.parse(date))))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = "start" }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.entry_start_button, start))
                }
                OutlinedButton(onClick = { picker = "end" }, enabled = !running, modifier = Modifier.weight(1f)) {
                    Text(if (running) stringResource(R.string.entry_end_running) else stringResource(R.string.entry_end_button, end))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.entry_running), modifier = Modifier.weight(1f))
                Switch(checked = running, onCheckedChange = { running = it })
            }
            OutlinedTextField(
                breakMinutes,
                { v -> breakMinutes = v.filter { it.isDigit() }.take(4) },
                label = { Text(stringResource(R.string.entry_break_minutes)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (stampedBreaks.isNotEmpty()) {
                val periods = stampedBreaks.toList().chunked(2)
                val stampedMinutes = periods.sumOf { (a, b) -> (b - a) / 60_000 }
                Text(
                    stringResource(R.string.entry_breaks_stamped, periods.joinToString(", ") { (a, b) -> Fmt.time(a, zone) + "–" + Fmt.time(b, zone) }),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if ((breakMinutes.toLongOrNull() ?: 0) < stampedMinutes) {
                    Text(
                        stringResource(R.string.entry_breaks_dropped),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            if (!running) {
                Text(
                    stringResource(R.string.entry_working_time, Fmt.duration(netMinutes * 60)),
                    color = if (netMinutes < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.readAs(stringResource(R.string.entry_working_time, Fmt.spoken(netMinutes * 60))),
                )
            }
            ProjectDropdown(projects, projectId, {
                // Bei Projektwechsel verfallen Position und Art; es gilt wieder die Voreinstellung.
                if (it != projectId) { orderLine = null; timeType = null }
                projectId = it
                billable = null
            })
            OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.common_note)) }, minLines = 2,
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(tags, { tags = it }, label = { Text(stringResource(R.string.entry_tags_hint)) }, singleLine = true,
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
            OverviewFields(projects.firstOrNull { it.project.id == projectId }?.project, orderLine, timeType) { l, t ->
                orderLine = l
                timeType = t
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.common_billable), modifier = Modifier.weight(1f))
                Switch(checked = effectiveBillable, onCheckedChange = { billable = it })
            }
            val directory = Targets.directory(projects.map { it.project }, connectors)
            val privateProject = directory[projectId]?.isPrivate == true
            // Private Projekte gehen nie an TMetric, dann gibt es auch nichts zu wählen.
            if (tmetric != null && !privateProject) {
                val default = tmetric.projectDefault(projectId)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.entry_send_tmetric))
                        Text(
                            stringResource(if (sendToTMetric == null) R.string.entry_tmetric_project_default else R.string.entry_tmetric_override),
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
            connectors.filter { it.enabled && it.type != ConnectorType.TMETRIC.name && !Targets.isOverview(it) }.forEach { c ->
                val default = Targets.includesProject(c, projectId, directory)
                val own = overrides()[c.id]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.target_send_to, c.name))
                        Text(
                            stringResource(if (own == null) R.string.entry_tmetric_project_default else R.string.entry_tmetric_override),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    Switch(
                        checked = own ?: default,
                        onCheckedChange = { on ->
                            val next = if (on == default) overrides() - c.id else overrides() + (c.id to on)
                            targetOverrides = next.map { "${it.key}=${it.value}" }.toTypedArray()
                        },
                    )
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = {
                    val startMs = startDateTime.atZone(zone).toInstant().toEpochMilli()
                    val endMs = if (running) null else endDateTime.atZone(zone).toInstant().toEpochMilli()
                    if (!running && netMinutes < 0) {
                        error = tr(R.string.entry_error_break_too_long)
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
                                    targetOverrides = overrides(),
                                    orderLine = orderLine,
                                    timeType = timeType,
                                    setOverview = true,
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
            ) { Text(stringResource(R.string.common_save)) }
        }
    }

    when (picker) {
        "date" -> DatePickerDialogField(LocalDate.parse(date), { picker = null }) { date = it.toString() }
        "start" -> TimePickerDialogField(LocalTime.parse(start), stringResource(R.string.entry_start), { picker = null }) { start = it.toString() }
        "end" -> TimePickerDialogField(LocalTime.parse(end), stringResource(R.string.entry_end), { picker = null }) { end = it.toString() }
    }
    if (confirmDelete && entryId != null) {
        ConfirmDialog(
            title = stringResource(R.string.entry_delete_title),
            text = stringResource(R.string.entry_delete_text),
            confirm = stringResource(R.string.common_delete),
            onDismiss = { confirmDelete = false },
        ) {
            scope.launch {
                repo.deleteEntry(entryId)
                onDone()
            }
        }
    }
}
