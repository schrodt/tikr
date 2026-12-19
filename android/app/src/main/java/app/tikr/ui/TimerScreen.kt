@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.tikr.ui

import app.tikr.R
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudOff
import app.tikr.tmetric.TMetricConfig
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.data.db.EntryWithDetails
import app.tikr.domain.Period
import app.tikr.domain.PeriodKind
import app.tikr.domain.Reports
import app.tikr.domain.effectiveBreakSeconds
import app.tikr.domain.netSeconds as entryNetSeconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun secondTicker() = flow {
    while (true) {
        emit(System.currentTimeMillis())
        delay(1000 - System.currentTimeMillis() % 1000)
    }
}.flowOn(Dispatchers.Default)

private val headerDate = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY)

/** Heute-Ansicht: Kommen/Gehen, Pause, Fortschritt zum Tagessoll, Woche im Überblick. */
@Composable
fun TimerScreen(onEdit: (String) -> Unit, onOpenSuggestions: () -> Unit = {}) {
    val container = LocalContainer.current
    val repo = container.repository
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val today = LocalDate.now(zone)
    val week = Period.of(PeriodKind.WEEK, today)
    val running by repo.observeRunning().collectAsStateWithLifecycle(null)
    val projects by repo.observeProjects().collectAsStateWithLifecycle(emptyList())
    val recentIds by repo.observeRecentProjectIds().collectAsStateWithLifecycle(emptyList())
    val tmetric = rememberTMetricConfig()
    val suggestions by container.calendarImport.observeSuggestions().collectAsStateWithLifecycle(emptyList())
    val weekEntries by remember(week) { repo.observeRange(week.startMs(zone), week.endMs(zone)) }
        .collectAsStateWithLifecycle(emptyList())

    // Sekundentakt außerhalb der Kompositions-Uhr, nur solange der Bildschirm sichtbar ist.
    val now by remember { secondTicker() }.collectAsStateWithLifecycle(System.currentTimeMillis())

    var projectId by rememberSaveable { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var showDetails by rememberSaveable { mutableStateOf(false) }

    fun dayOf(e: EntryWithDetails) = Instant.ofEpochMilli(e.entry.startEpochMs).atZone(zone).toLocalDate()
    val todayEntries = weekEntries.filter { dayOf(it) == today }.sortedByDescending { it.entry.startEpochMs }
    val todaySeconds = todayEntries.sumOf { netSeconds(it, now) }
    val dailyTarget = Reports.dailyTargetSeconds(settings.weeklyTargetMinutes, settings.workdays, today)
    val r = running
    val paused = r?.entry?.pauseStartedAtMs != null

    Scaffold(
        topBar = {
            TopAppBar(title = {
                Column {
                    Text("Heute", style = MaterialTheme.typography.titleLarge)
                    Text(today.format(headerDate), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline)
                }
            }, actions = {
                Image(
                    painterResource(if (LocalDarkTheme.current) R.drawable.tikr_logo_dark else R.drawable.tikr_logo), contentDescription = "tikr",
                    modifier = Modifier.padding(end = 16.dp).height(28.dp),
                )
            })
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ------------------------------------------------------------ Hauptkarte
            ElevatedCard(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ProgressRing(
                        worked = todaySeconds,
                        target = dailyTarget,
                        paused = paused,
                        active = r != null,
                    ) {
                        Text(Fmt.clock(todaySeconds), fontSize = 36.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (dailyTarget > 0) "von ${Fmt.duration(dailyTarget)}" else "freier Tag",
                            color = MaterialTheme.colorScheme.outline,
                        )
                        Spacer(Modifier.height(6.dp))
                        StatusPill(
                            when {
                                r == null -> "Nicht eingestempelt"
                                paused -> "Pause seit ${Fmt.time(r.entry.pauseStartedAtMs!!)}"
                                else -> "Seit ${Fmt.time(r.entry.startEpochMs)}"
                            },
                            highlight = r != null,
                            paused = paused,
                        )
                    }

                    if (r != null) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .clickable { onEdit(r.entry.id) }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ColorDot(r.project?.project?.color)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.project?.let { projectLabel(it) } ?: "Ohne Projekt",
                                    style = MaterialTheme.typography.titleMedium, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                                val sub = listOfNotNull(
                                    r.entry.note.takeIf { it.isNotBlank() },
                                    r.entry.effectiveBreakSeconds(now).takeIf { it > 0 }
                                        ?.let { "Pause ${Fmt.duration(it)}" },
                                ).joinToString(" · ")
                                if (sub.isNotEmpty()) {
                                    Text(sub, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.outline, maxLines = 1)
                                }
                            }
                            Icon(Icons.Default.Edit, "Bearbeiten", tint = MaterialTheme.colorScheme.outline)
                        }
                    }

                    // Aktionen
                    AnimatedContent(targetState = r == null, label = "aktionen") { idle ->
                        if (idle) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        repo.startTimer(projectId, note.trim())
                                        note = ""
                                    }
                                },
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.fillMaxWidth().height(64.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Login, null)
                                Spacer(Modifier.width(10.dp))
                                Text("Kommen", fontSize = 18.sp)
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                FilledTonalButton(
                                    onClick = { scope.launch { repo.togglePause() } },
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.weight(1f).height(64.dp),
                                ) {
                                    Icon(if (paused) Icons.Default.PlayArrow else Icons.Default.Coffee, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (paused) "Weiter" else "Pause", fontSize = 18.sp)
                                }
                                Button(
                                    onClick = { scope.launch { repo.stopTimer() } },
                                    shape = RoundedCornerShape(20.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError,
                                    ),
                                    modifier = Modifier.weight(1f).height(64.dp),
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Gehen", fontSize = 18.sp)
                                }
                            }
                        }
                    }

                    if (r == null) {
                        TextButton(onClick = { showDetails = !showDetails }) {
                            Text(if (showDetails) "Weniger Optionen" else "Projekt oder Notiz angeben")
                        }
                        if (showDetails) {
                            ProjectDropdown(projects, projectId, { projectId = it })
                            OutlinedTextField(note, { note = it }, label = { Text("Notiz") },
                                modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            // ------------------------------------------------------------ Projekt wechseln
            val recent = recentIds.mapNotNull { id -> projects.firstOrNull { it.project.id == id && !it.project.archived } }
            if (recent.isNotEmpty()) {
                Column {
                    Text(if (r == null) "Schnellstart" else "Projekt wechseln",
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        recent.forEach { p ->
                            val active = r?.entry?.projectId == p.project.id
                            FilterChip(
                                selected = active,
                                onClick = { if (!active) scope.launch { repo.startTimer(p.project.id) } },
                                label = { Text(p.project.name) },
                                leadingIcon = { ColorDot(p.project.color) },
                            )
                        }
                    }
                }
            }

            // ------------------------------------------------------------ Terminvorschläge
            if (suggestions.isNotEmpty()) {
                Card(
                    onClick = onOpenSuggestions,
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.EventAvailable, null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (suggestions.size == 1) "1 Termin als Arbeitszeit übernehmen?"
                                else "${suggestions.size} Termine als Arbeitszeit übernehmen?",
                                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                suggestions.take(3).joinToString(", ") { it.item.title.ifBlank { "Termin" } },
                                style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                        Icon(Icons.Default.ChevronRight, null)
                    }
                }
            }

            // ------------------------------------------------------------ Woche
            WeekCard(
                week = week,
                today = today,
                secondsByDay = weekEntries.groupBy { dayOf(it) }.mapValues { (_, l) -> l.sumOf { netSeconds(it, now) } },
                targetFor = { Reports.dailyTargetSeconds(settings.weeklyTargetMinutes, settings.workdays, it) },
            )

            // ------------------------------------------------------------ Einträge heute
            if (todayEntries.isNotEmpty()) {
                Text("Einträge heute", style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
                Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 12.dp)) {
                        todayEntries.forEach { e -> EntryRow(e, now, onClick = { onEdit(e.entry.id) }, tmetric = tmetric) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ProgressRing(
    worked: Long,
    target: Long,
    paused: Boolean,
    active: Boolean,
    content: @Composable () -> Unit,
) {
    val fraction = if (target > 0) (worked.toFloat() / target).coerceIn(0f, 1f) else if (worked > 0) 1f else 0f
    val animated by animateFloatAsState(fraction, label = "fortschritt")
    val track = MaterialTheme.colorScheme.surfaceVariant
    val color by animateColorAsState(
        when {
            paused -> MaterialTheme.colorScheme.tertiary
            target in 1..worked -> if (LocalDarkTheme.current) Brand.Green else Brand.GreenOnLight
            active -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.outline
        },
        label = "ringfarbe",
    )
    Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 18.dp.toPx()
            val inset = stroke / 2
            val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, 135f, 270f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            if (animated > 0f) {
                drawArc(color, 135f, 270f * animated, false, topLeft, arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

@Composable
private fun StatusPill(text: String, highlight: Boolean, paused: Boolean) {
    val bg = when {
        paused -> MaterialTheme.colorScheme.tertiaryContainer
        highlight -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = when {
        paused -> MaterialTheme.colorScheme.onTertiaryContainer
        highlight -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text,
        color = fg,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun WeekCard(
    week: Period,
    today: LocalDate,
    secondsByDay: Map<LocalDate, Long>,
    targetFor: (LocalDate) -> Long,
) {
    val days = (0L..6L).map { week.from.plusDays(it) }
    val worked = days.filter { it <= today }.sumOf { secondsByDay[it] ?: 0L }
    val target = days.filter { it <= today }.sumOf(targetFor)
    val balance = worked - target
    val max = days.maxOf { maxOf(secondsByDay[it] ?: 0L, targetFor(it)) }.coerceAtLeast(3600)

    Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Diese Woche", style = MaterialTheme.typography.titleMedium)
                    Text("${Fmt.duration(days.sumOf { secondsByDay[it] ?: 0L })} gearbeitet",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                }
                val positive = balance >= 0
                Text(
                    (if (positive) "+" else "") + Fmt.duration(balance),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (positive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(if (positive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                days.forEach { d ->
                    val sec = secondsByDay[d] ?: 0L
                    val isToday = d == today
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.weight(1f).width(18.dp), contentAlignment = Alignment.BottomCenter) {
                            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant))
                            if (sec > 0) {
                                Box(
                                    Modifier.fillMaxWidth().fillMaxHeight((sec.toFloat() / max).coerceIn(0.06f, 1f))
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary),
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.GERMANY).take(2),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
        }
    }
}

fun netSeconds(e: EntryWithDetails, now: Long): Long = e.entry.entryNetSeconds(now)

@Composable
fun EntryRow(e: EntryWithDetails, now: Long, onClick: () -> Unit, tmetric: TMetricConfig? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(4.dp).height(36.dp).clip(RoundedCornerShape(2.dp))
                .background(e.project?.project?.color?.let { Color(it) } ?: MaterialTheme.colorScheme.outlineVariant),
        )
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
                val pause = e.entry.effectiveBreakSeconds(now)
                if (pause > 0) add("Pause ${pause / 60} min")
                if (e.entry.note.isNotBlank()) add(e.entry.note)
                if (e.tags.isNotEmpty()) add(e.tags.joinToString(" ") { "#${it.name}" })
            }.joinToString(" · ")
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (tmetric != null && !tmetric.shouldSend(e.entry.projectId, e.entry.sendToTMetric)) {
            Icon(
                Icons.Default.CloudOff, "Nicht an TMetric",
                tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            Fmt.duration(netSeconds(e, now)),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (e.entry.endEpochMs == null) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
