@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.tikr.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.heightIn
import app.tikr.i18n.tr
import app.tikr.R
import app.tikr.timer.Haptics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.tikr.i18n.trPlural
import androidx.compose.foundation.Image
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.material.icons.filled.CheckCircle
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

fun secondTicker() = flow {
    while (true) {
        emit(System.currentTimeMillis())
        delay(1000 - System.currentTimeMillis() % 1000)
    }
}.flowOn(Dispatchers.Default)

/** Heute-Ansicht: Kommen/Gehen, Pause, Fortschritt zum Tagessoll, Woche im Überblick. */
@Composable
fun TimerScreen(onEdit: (String) -> Unit, onOpenSuggestions: () -> Unit = {}) {
    val container = LocalContainer.current
    val repo = container.repository
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    val today = LocalDate.now(zone)
    val week = Period.of(PeriodKind.WEEK, today)
    val running by repo.observeRunning().collectAsStateWithLifecycle(null)
    val projects by repo.observeProjects().collectAsStateWithLifecycle(emptyList())
    val recentIds by repo.observeRecentProjectIds(QuickSwitchSize + 4).collectAsStateWithLifecycle(emptyList())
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
    // Arbeitszeit; Privates (#63) läuft getrennt und zählt nicht zum Soll.
    val todaySeconds = todayEntries.filter { !isPrivate(it) }.sumOf { netSeconds(it, now) }
    val privateSeconds = todayEntries.filter { isPrivate(it) }.sumOf { netSeconds(it, now) }
    val daysOff by remember { repo.observeDaysOff() }.collectAsStateWithLifecycle(emptyList())
    val dailyTarget = Reports.dailyTargetSeconds(settings.weeklyTargetMinutes, settings.workdays, today, daysOff.toSet())
    val r = running
    val paused = r?.entry?.pauseStartedAtMs != null
    val snackbar = LocalSnackbar.current
    LaunchedEffect(repo) {
        repo.discardedShort.collect {
            val m = container.settings.current.minEntryMinutes
            snackbar.showSnackbar(trPlural(R.plurals.today_entry_discarded, m, m))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = {
                Column {
                    Text(stringResource(R.string.today_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.heading())
                    Text(Fmt.weekdayLong(today), style = MaterialTheme.typography.bodyMedium,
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
        val wide = isWideLayout()
        // ------------------------------------------------------------ Hauptkarte
        val mainCard: @Composable () -> Unit = {
            ElevatedCard(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
                modifier = Modifier.fillMaxWidth().hcBorder(RoundedCornerShape(28.dp)),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    val ringStatus = when {
                        r == null -> stringResource(R.string.today_not_clocked_in)
                        paused -> stringResource(R.string.a11y_paused_since, Fmt.time(r.entry.pauseStartedAtMs!!),
                            Fmt.spoken((now - r.entry.pauseStartedAtMs!!) / 1000))
                        else -> stringResource(R.string.a11y_running_since, Fmt.time(r.entry.startEpochMs), Fmt.spoken(netSeconds(r, now)))
                    }
                    val ringWorked = if (dailyTarget > 0) stringResource(R.string.a11y_ring, Fmt.spoken(todaySeconds), Fmt.spoken(dailyTarget))
                    else stringResource(R.string.a11y_ring_day_off, Fmt.spoken(todaySeconds))
                    val spokenPrivate =
                        if (privateSeconds > 0) ". " + stringResource(R.string.today_private, Fmt.spoken(privateSeconds)) else ""
                    val large = isLargeFont()
                    val statusPill: @Composable () -> Unit = {
                        StatusPill(
                            when {
                                r == null -> stringResource(R.string.today_not_clocked_in)
                                paused -> stringResource(R.string.today_paused_since, Fmt.time(r.entry.pauseStartedAtMs!!),
                                    Fmt.duration((now - r.entry.pauseStartedAtMs!!) / 1000))
                                isPrivate(r) -> stringResource(R.string.today_private_since, Fmt.time(r.entry.startEpochMs), Fmt.duration(netSeconds(r, now)))
                                else -> stringResource(R.string.today_running_since, Fmt.time(r.entry.startEpochMs), Fmt.duration(netSeconds(r, now)))
                            },
                            highlight = r != null,
                            paused = paused,
                        )
                    }
                    ProgressRing(
                        privateSeconds = privateSeconds,
                        worked = todaySeconds,
                        target = dailyTarget,
                        paused = paused,
                        active = r != null,
                        description = "$ringWorked. $ringStatus$spokenPrivate",
                    ) {
                        CappedFontScale(LargeFontScale) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(Fmt.clock(todaySeconds), fontSize = if (isCompactHeight()) 30.sp else 36.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (dailyTarget > 0) stringResource(R.string.today_of_target, Fmt.duration(dailyTarget)) else stringResource(R.string.today_day_off),
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                        if (!large) {
                            Spacer(Modifier.height(6.dp))
                            statusPill()
                        }
                    }
                    if (large) statusPill()

                    if (privateSeconds > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(Brand.GreenOnLight))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.today_private, Fmt.duration(privateSeconds)),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    if (r != null) {
                        val editLabel = stringResource(R.string.common_edit)
                        val runningBreak = r.entry.effectiveBreakSeconds(now)
                        val runningSpoken = listOfNotNull(
                            r.project?.let { projectLabel(it) } ?: stringResource(R.string.common_no_project),
                            r.entry.note.takeIf { it.isNotBlank() },
                            if (runningBreak > 0) stringResource(R.string.today_break_duration, Fmt.spoken(runningBreak)) else null,
                        ).joinToString(", ")
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .clickable { onEdit(r.entry.id) }
                                .readAs(runningSpoken, onClickLabel = editLabel) { onEdit(r.entry.id) }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ColorDot(r.project?.project?.color)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(breakable(r.project?.let { projectLabel(it) } ?: stringResource(R.string.common_no_project)),
                                    style = MaterialTheme.typography.titleMedium.wrapping(), maxLines = if (large) 4 else 2,
                                    overflow = TextOverflow.Ellipsis)
                                val breakSeconds = r.entry.effectiveBreakSeconds(now)
                                val breakLabel = if (breakSeconds > 0) stringResource(R.string.today_break_duration, Fmt.duration(breakSeconds)) else null
                                val sub = listOfNotNull(
                                    r.entry.note.takeIf { it.isNotBlank() },
                                    breakLabel,
                                ).joinToString(" · ")
                                if (sub.isNotEmpty()) {
                                    Text(sub, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.outline, maxLines = if (large) 4 else 2)
                                }
                            }
                            Icon(Icons.Default.Edit, null, tint = MaterialTheme.colorScheme.outline)
                        }
                        OverviewFields(r.project?.project, r.entry.orderLine, r.entry.timeType) { line, type ->
                            scope.launch { repo.setOverviewFields(r.entry.id, line, type) }
                        }
                    }

                    // Aktionen
                    val reduceMotion = LocalReduceMotion.current
                    AnimatedContent(
                        targetState = r == null,
                        transitionSpec = {
                            if (reduceMotion) androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                            else androidx.compose.animation.fadeIn() togetherWith androidx.compose.animation.fadeOut()
                        },
                        label = "aktionen",
                    ) { idle ->
                        if (idle) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        Haptics.around(context) { repo.startTimer(projectId, note.trim()) }
                                        note = ""
                                    }
                                },
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Login, null)
                                Spacer(Modifier.width(10.dp))
                                Text(stringResource(R.string.timer_clock_in), fontSize = 18.sp)
                            }
                        } else {
                            ButtonPair(first = { width ->
                                FilledTonalButton(
                                    onClick = { scope.launch { Haptics.around(context) { repo.togglePause() } } },
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = width.heightIn(min = 64.dp),
                                ) {
                                    Icon(if (paused) Icons.Default.PlayArrow else Icons.Default.Coffee, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (paused) stringResource(R.string.timer_resume) else stringResource(R.string.timer_break), fontSize = 18.sp)
                                }
                            }, second = { width ->
                                Button(
                                    onClick = { scope.launch { Haptics.around(context) { repo.stopTimer() } } },
                                    shape = RoundedCornerShape(20.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError,
                                    ),
                                    modifier = width.heightIn(min = 64.dp),
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.timer_clock_out), fontSize = 18.sp)
                                }
                            })
                        }
                    }

                    if (r == null) {
                        TextButton(onClick = { showDetails = !showDetails }) {
                            Text(if (showDetails) stringResource(R.string.today_fewer_options) else stringResource(R.string.today_add_project_or_note))
                        }
                        if (showDetails) {
                            ProjectDropdown(projects, projectId, { projectId = it })
                            OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.common_note)) },
                                modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        val details: @Composable () -> Unit = {
            // ------------------------------------------------------------ Neue Version (#47)
            UpdateCard()

            // ------------------------------------------------------------ Schnellstart / Projekt wechseln
            QuickSwitch(
                recent = recentIds.mapNotNull { id -> projects.firstOrNull { it.project.id == id && !it.project.archived } }
                    .take(QuickSwitchSize),
                all = projects,
                runningProjectId = r?.entry?.projectId,
                running = r != null,
            )

            // ------------------------------------------------------------ Terminvorschläge
            if (suggestions.isNotEmpty()) {
                Card(border = hcBorderStroke(),                    onClick = onOpenSuggestions,
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.EventAvailable, null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            val appointment = stringResource(R.string.today_appointment)
                            Text(
                                pluralStringResource(R.plurals.today_suggestions_title, suggestions.size, suggestions.size),
                                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                suggestions.take(3).joinToString(", ") { it.item.title.ifBlank { appointment } },
                                style = MaterialTheme.typography.bodySmall, maxLines = 2,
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
                secondsByDay = weekEntries.filter { !isPrivate(it) }.groupBy { dayOf(it) }.mapValues { (_, l) -> l.sumOf { netSeconds(it, now) } },
                targetFor = { Reports.dailyTargetSeconds(settings.weeklyTargetMinutes, settings.workdays, it, daysOff.toSet()) },
            )

            // ------------------------------------------------------------ Projekte heute
            if (todayEntries.isNotEmpty()) {
                TodayByProject(todayEntries, now, runningProjectId = r?.entry?.projectId, running = r != null)
            }

            // ------------------------------------------------------------ Unterstützen (#7)
            SupportHintCard()
        }
        if (wide) {
            // Querformat: links Uhr und Stempeln, rechts Schnellstart, Woche und Projekte.
            Row(
                Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) { mainCard(); Spacer(Modifier.height(16.dp)) }
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) { details(); Spacer(Modifier.height(16.dp)) }
            }
        } else {
            Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                mainCard()
                details()
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ProgressRing(
    privateSeconds: Long,
    worked: Long,
    target: Long,
    paused: Boolean,
    active: Boolean,
    description: String,
    content: @Composable () -> Unit,
) {
    val fraction = if (target > 0) (worked.toFloat() / target).coerceIn(0f, 1f) else if (worked > 0) 1f else 0f
    val reduce = LocalReduceMotion.current
    val animated by animateFloatAsState(
        fraction, animationSpec = if (reduce) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(),
        label = "fortschritt",
    )
    val track = MaterialTheme.colorScheme.surfaceVariant
    val highContrast = LocalHighContrast.current
    val color by animateColorAsState(
        when {
            paused -> MaterialTheme.colorScheme.tertiary
            target in 1..worked -> LocalStatusColors.current.positive
            active -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.outline
        },
        animationSpec = if (reduce) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(),
        label = "ringfarbe",
    )
    // TalkBack liest den Ring als einen Satz vor; die sekündlich laufende Uhr wird nicht einzeln angesagt.
    val reached = if (target in 1..worked) stringResource(R.string.a11y_target_reached) else null
    val spoken = listOfNotNull(description, reached).joinToString(". ")
    // Der Ring wächst mit der Schrift mit, soweit die Karte Platz hat.
    val grow = LocalDensity.current.fontScale.coerceIn(1f, 1.15f)
    Box(Modifier.size((if (isCompactHeight()) 200.dp else 240.dp) * grow).readAs(spoken), contentAlignment = Alignment.Center) {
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
            // Innerer Ring für private Zeit, gleicher Maßstab wie der Arbeitsring (an freien Tagen 8 h).
            if (privateSeconds > 0) {
                val thin = 8.dp.toPx()
                val margin = stroke + 5.dp.toPx() + thin / 2
                val innerSize = androidx.compose.ui.geometry.Size(size.width - 2 * margin, size.height - 2 * margin)
                val innerTopLeft = androidx.compose.ui.geometry.Offset(margin, margin)
                val share = (privateSeconds.toFloat() / (if (target > 0) target else 8 * 3600L)).coerceIn(0f, 1f)
                drawArc(Brand.GreenOnLight.copy(alpha = if (highContrast) 0.4f else 0.2f), 135f, 270f, false,
                    innerTopLeft, innerSize, style = Stroke(thin, cap = StrokeCap.Round))
                drawArc(Brand.GreenOnLight, 135f, 270f * share, false, innerTopLeft, innerSize,
                    style = Stroke(thin, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
        // Soll erreicht: zusätzlich ein Häkchen in der Lücke des Rings, damit es nicht nur an der Farbe hängt.
        if (target in 1..worked) {
            Icon(
                Icons.Default.CheckCircle, contentDescription = null, // im Ring-Text enthalten
                tint = LocalStatusColors.current.positive,
                modifier = Modifier.align(Alignment.BottomCenter).size(32.dp),
            )
        }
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

    Card(shape = RoundedCornerShape(20.dp), border = hcBorderStroke(), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.today_this_week), style = MaterialTheme.typography.titleMedium, modifier = Modifier.heading())
                    val weekSeconds = days.sumOf { secondsByDay[it] ?: 0L }
                    Text(stringResource(R.string.today_worked, Fmt.duration(weekSeconds)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.readAs(stringResource(R.string.today_worked, Fmt.spoken(weekSeconds))))
                }
                BalanceChip(balance)
            }
            Spacer(Modifier.height(12.dp))
            val labelGrow = 16.dp * (LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)
            Row(Modifier.fillMaxWidth().height(96.dp + labelGrow), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                days.forEach { d ->
                    val sec = secondsByDay[d] ?: 0L
                    val isToday = d == today
                    Column(
                        Modifier.weight(1f).fillMaxHeight().readAs("${Fmt.weekdayLong(d)}: ${Fmt.spoken(sec)}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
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
                            Fmt.weekdayShort(d.dayOfWeek),
                            maxLines = 1, softWrap = false,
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

/**
 * Saldo als Chip: ▲ für Plus, ▼ für Minus, damit die Bedeutung nicht nur an der Farbe hängt.
 * Farben aus [LocalStatusColors] bzw. errorContainer, passend zur Einstellung für Farbsehschwächen.
 */
@Composable
fun BalanceChip(balance: Long) {
    val positive = balance >= 0
    val st = LocalStatusColors.current
    val cs = MaterialTheme.colorScheme
    Text(
        (if (positive) "▲ +" else "▼ ") + Fmt.duration(balance),
        style = MaterialTheme.typography.labelLarge,
        color = if (positive) st.onPositiveContainer else cs.onErrorContainer,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (positive) st.positiveContainer else cs.errorContainer)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .semantics { contentDescription = tr(if (positive) R.string.a11y_balance_plus else R.string.a11y_balance_minus, Fmt.spoken(balance)) },
    )
}

fun netSeconds(e: EntryWithDetails, now: Long): Long = e.entry.entryNetSeconds(now)

private fun isPrivate(e: EntryWithDetails) = e.project?.project?.isPrivate == true

@Composable
fun EntryRow(e: EntryWithDetails, now: Long, onClick: () -> Unit, tmetric: TMetricConfig? = null) {
    // Bei privaten Einträgen versteht es sich, dass sie nicht bei TMetric landen.
    val notSent = tmetric != null && !isPrivate(e) && !tmetric.shouldSend(e.entry.projectId, e.entry.sendToTMetric)
    val spokenPause = e.entry.effectiveBreakSeconds(now)
    val spoken = listOfNotNull(
        e.project?.let { projectLabel(it) } ?: stringResource(R.string.common_no_project),
        stringResource(R.string.a11y_time_range, Fmt.time(e.entry.startEpochMs),
            e.entry.endEpochMs?.let { Fmt.time(it) } ?: stringResource(R.string.today_running)),
        if (spokenPause > 0) stringResource(R.string.today_break_duration, Fmt.spoken(spokenPause)) else null,
        e.entry.note.takeIf { it.isNotBlank() },
        if (e.tags.isNotEmpty()) stringResource(R.string.a11y_tags, e.tags.joinToString(", ") { it.name }) else null,
        if (notSent) stringResource(R.string.today_not_sent_to_tmetric) else null,
        Fmt.spoken(netSeconds(e, now)),
    ).joinToString(", ")
    val editLabel = stringResource(R.string.common_edit)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .readAs(spoken, onClickLabel = editLabel, onClick = onClick)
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
                breakable(e.project?.let { projectLabel(it) } ?: stringResource(R.string.common_no_project)),
                style = MaterialTheme.typography.bodyLarge.wrapping(),
                maxLines = if (isLargeFont()) 4 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            val runningLabel = stringResource(R.string.today_running)
            val pause = e.entry.effectiveBreakSeconds(now)
            val pauseLabel = if (pause > 0) stringResource(R.string.today_break_minutes, pause / 60) else null
            val detail = buildList {
                add(Fmt.time(e.entry.startEpochMs) + " – " + (e.entry.endEpochMs?.let { Fmt.time(it) } ?: runningLabel))
                if (pauseLabel != null) add(pauseLabel)
                if (e.entry.note.isNotBlank()) add(e.entry.note)
                if (e.tags.isNotEmpty()) add(e.tags.joinToString(" ") { "#${it.name}" })
            }.joinToString(" · ")
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (notSent) {
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Default.CloudOff, null,
                tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            Fmt.duration(netSeconds(e, now)),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (e.entry.endEpochMs == null) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

/** Gesamtzeit heute je Projekt, das laufende Projekt zählt live mit. */
@Composable
private fun TodayByProject(entries: List<EntryWithDetails>, now: Long, runningProjectId: String?, running: Boolean) {
    data class Row(val key: String?, val project: app.tikr.data.db.ProjectWithClient?, val seconds: Long, val count: Int)
    val rows = entries.groupBy { it.entry.projectId }
        .map { (key, list) -> Row(key, list.first().project, list.sumOf { netSeconds(it, now) }, list.size) }
        .sortedByDescending { it.seconds }
    val max = rows.maxOfOrNull { it.seconds }?.coerceAtLeast(1) ?: 1
    Text(stringResource(R.string.today_projects_today), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.heading())
    Card(shape = RoundedCornerShape(20.dp), border = hcBorderStroke(), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            rows.forEach { row ->
                val active = running && row.key == runningProjectId
                val color = row.project?.project?.color?.let { androidx.compose.ui.graphics.Color(it) }
                    ?: MaterialTheme.colorScheme.outline
                val rowSpoken = listOfNotNull(
                    row.project?.project?.name ?: stringResource(R.string.common_no_project),
                    row.project?.client?.name,
                    pluralStringResource(R.plurals.today_entry_count, row.count, row.count),
                    if (active) stringResource(R.string.today_running) else null,
                    Fmt.spoken(row.seconds),
                ).joinToString(", ")
                Column(Modifier.readAs(rowSpoken), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(row.project?.project?.color)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                breakable(row.project?.project?.name ?: stringResource(R.string.common_no_project)),
                                style = MaterialTheme.typography.bodyLarge.wrapping(), maxLines = if (isLargeFont()) 4 else 2, overflow = TextOverflow.Ellipsis,
                            )
                            val sub = listOfNotNull(
                                if (row.project?.project?.isPrivate == true) stringResource(R.string.label_private_short) else null,
                                row.project?.client?.name,
                                pluralStringResource(R.plurals.today_entry_count, row.count, row.count),
                                if (active) stringResource(R.string.today_running) else null,
                            ).joinToString(" · ")
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        }
                        Text(
                            Fmt.duration(row.seconds),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { row.seconds.toFloat() / max },
                        color = color,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        drawStopIndicator = {},
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    )
                }
            }
        }
    }
}
