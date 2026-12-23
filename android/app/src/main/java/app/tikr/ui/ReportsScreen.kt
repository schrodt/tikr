@file:OptIn(ExperimentalMaterial3Api::class)

package app.tikr.ui

import androidx.compose.material3.Switch
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import app.tikr.domain.GroupTotal
import app.tikr.domain.Period
import app.tikr.domain.PeriodKind
import app.tikr.domain.ReportItem
import app.tikr.domain.Reports
import app.tikr.domain.effectiveBreakSeconds
import app.tikr.export.ExportFormat
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun ReportsScreen() {
    val container = LocalContainer.current
    val repo = container.repository
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf(PeriodKind.WEEK) }
    var anchor by rememberSaveable { mutableStateOf(LocalDate.now(zone).toString()) }
    var group by rememberSaveable { mutableStateOf(0) }
    var includePrivate by rememberSaveable { mutableStateOf(false) }
    val period = Period.of(kind, LocalDate.parse(anchor))
    val entries by remember(period) { repo.observeRange(period.startMs(zone), period.endMs(zone)) }
        .collectAsStateWithLifecycle(emptyList())

    val daysOff by remember { repo.observeDaysOff() }.collectAsStateWithLifecycle(emptyList())

    val report = Reports.build(
        items = entries.map {
            ReportItem(
                startMs = it.entry.startEpochMs,
                endMs = it.entry.endEpochMs,
                breakSeconds = it.entry.effectiveBreakSeconds(System.currentTimeMillis()),
                zone = runCatching { ZoneId.of(it.entry.zoneId) }.getOrDefault(zone),
                projectKey = it.project?.project?.id,
                projectName = it.project?.project?.name,
                clientName = it.project?.client?.name,
                color = it.project?.project?.color,
                billable = it.entry.billable,
                hourlyRate = it.project?.project?.hourlyRate,
                tags = it.tags.map { t -> t.name },
                isPrivate = it.project?.project?.isPrivate == true,
            )
        },
        period = period,
        weeklyTargetMinutes = settings.weeklyTargetMinutes,
        workdays = settings.workdays,
        today = LocalDate.now(zone),
        nowMs = System.currentTimeMillis(),
        includePrivate = includePrivate,
        daysOff = daysOff.toSet(),
    )

    var pendingSave by remember { mutableStateOf<Pair<ExportFormat, ByteArray>?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val p = pendingSave
        if (uri != null && p != null) scope.launch { ExportActions.save(context, uri, p.second) }
        pendingSave = null
    }
    val baseName = "tikr_${period.from}_${period.to}"

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.reports_title), Modifier.heading()) }) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            val kinds = listOf(PeriodKind.WEEK, PeriodKind.MONTH, PeriodKind.YEAR)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                kinds.forEachIndexed { i, k ->
                    SegmentedButton(selected = kind == k, onClick = { kind = k },
                        shape = SegmentedButtonDefaults.itemShape(i, kinds.size),
                        icon = { if (!isLargeFont()) SegmentedButtonDefaults.Icon(kind == k) }) { FitText(k.label) }
                }
            }
            PeriodNavigator(
                periodLabel(period),
                onPrev = { anchor = period.shift(-1).from.toString() },
                onNext = { anchor = period.shift(1).from.toString() },
                onLabelClick = { anchor = LocalDate.now(zone).toString() },
            )

            if (report.privateSeconds > 0 || includePrivate) {
                Row(
                    Modifier.fillMaxWidth().toggleable(includePrivate, role = Role.Switch) { includePrivate = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.reports_include_private))
                        Text(stringResource(R.string.today_private, Fmt.duration(report.privateSeconds)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    }
                    Switch(includePrivate, onCheckedChange = null)
                }
            }

            ButtonPair(spacing = 8.dp, first = { width ->
                StatCard(stringResource(R.string.reports_actual), Fmt.duration(report.totalSeconds), width,
                    spokenValue = Fmt.spoken(report.totalSeconds))
            }, second = { width ->
                StatCard(stringResource(R.string.reports_target), Fmt.duration(report.targetSeconds), width,
                    spokenValue = Fmt.spoken(report.targetSeconds))
            })
            Spacer(Modifier.height(8.dp))
            ButtonPair(spacing = 8.dp, first = { width ->
                StatCard(
                    stringResource(R.string.reports_balance),
                    when {
                        report.balanceSeconds > 0 -> "▲ +"
                        report.balanceSeconds < 0 -> "▼ "
                        else -> ""
                    } + Fmt.duration(report.balanceSeconds),
                    width,
                    spokenValue = when {
                        report.balanceSeconds > 0 -> stringResource(R.string.a11y_plus, Fmt.spoken(report.balanceSeconds))
                        report.balanceSeconds < 0 -> stringResource(R.string.a11y_minus, Fmt.spoken(report.balanceSeconds))
                        else -> Fmt.spoken(0)
                    },
                    valueColor = when {
                        report.balanceSeconds < 0 -> MaterialTheme.colorScheme.error
                        report.balanceSeconds > 0 -> LocalStatusColors.current.positive
                        else -> null
                    },
                )
            }, second = { width ->
                StatCard(stringResource(R.string.common_billable), Fmt.money(report.amount), width)
            })

            SectionHeader(stringResource(R.string.reports_distribution))
            val groups = listOf(
                stringResource(R.string.reports_group_projects),
                stringResource(R.string.reports_group_clients),
                stringResource(R.string.common_tags),
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                groups.forEachIndexed { i, g ->
                    SegmentedButton(selected = group == i, onClick = { group = i },
                        shape = SegmentedButtonDefaults.itemShape(i, groups.size),
                        icon = { if (!isLargeFont()) SegmentedButtonDefaults.Icon(group == i) }) { FitText(g) }
                }
            }
            Spacer(Modifier.height(8.dp))
            val list = when (group) {
                0 -> report.byProject
                1 -> report.byClient
                else -> report.byTag
            }
            if (list.isEmpty()) Text(stringResource(R.string.reports_empty), color = MaterialTheme.colorScheme.outline)
            val max = list.maxOfOrNull { it.seconds }?.coerceAtLeast(1) ?: 1
            list.forEach { GroupRow(it, max) }

            if (kind != PeriodKind.YEAR) {
                SectionHeader(stringResource(R.string.reports_per_day))
                val dayMax = report.byDay.maxOfOrNull { maxOf(it.seconds, it.targetSeconds) }?.coerceAtLeast(1) ?: 1
                val large = isLargeFont()
                report.byDay.forEach { d ->
                    val bar: @Composable (Modifier) -> Unit = { m ->
                        LinearProgressIndicator(progress = { d.seconds.toFloat() / dayMax }, modifier = m.height(8.dp))
                    }
                    val row = Modifier.fillMaxWidth().padding(vertical = 4.dp).readAs("${Fmt.weekdayLong(d.date)}: ${Fmt.spoken(d.seconds)}")
                    if (large) {
                        // Datum und Dauer in einer Zeile, der Balken darunter.
                        Column(row) {
                            Row {
                                Text(Fmt.shortDay(d.date), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                Text(Fmt.duration(d.seconds), style = MaterialTheme.typography.bodySmall)
                            }
                            bar(Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(row, verticalAlignment = Alignment.CenterVertically) {
                            Text(Fmt.shortDay(d.date), Modifier.width(96.dp), style = MaterialTheme.typography.bodySmall)
                            bar(Modifier.weight(1f))
                            Text(Fmt.duration(d.seconds), Modifier.width(72.dp).padding(start = 8.dp),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            SectionHeader(stringResource(R.string.reports_export))
            ExportFormat.entries.forEach { format ->
                LabeledActions(format.label) {
                    OutlinedButton(onClick = {
                        scope.launch {
                            val content = container.exporter.render(format, period.from, period.to, includePrivate)
                            ExportActions.share(context, content, format, baseName)
                        }
                    }) { Icon(Icons.Default.Share, format.label + ": " + stringResource(R.string.export_share)) }
                    OutlinedButton(onClick = {
                        scope.launch {
                            val content = container.exporter.render(format, period.from, period.to, includePrivate)
                            pendingSave = format to content
                            saveLauncher.launch("$baseName.${format.extension}")
                        }
                    }) { Icon(Icons.Default.Save, format.label + ": " + stringResource(R.string.common_save)) }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color? = null, spokenValue: String = value) {
    Card(modifier.readAs("$label: $spokenValue"), border = hcBorderStroke()) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                color = valueColor ?: MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun GroupRow(g: GroupTotal, max: Long) {
    val spoken = listOfNotNull(g.label, if (g.amount > 0) Fmt.money(g.amount) else null, Fmt.spoken(g.seconds)).joinToString(", ")
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).readAs(spoken)) {
        val large = isLargeFont()
        val values: @Composable () -> Unit = {
            if (g.amount > 0) {
                Text(Fmt.money(g.amount), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(end = 12.dp))
            }
            Text(Fmt.duration(g.seconds), fontWeight = FontWeight.Medium)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            ColorDot(g.color)
            Spacer(Modifier.width(8.dp))
            Text(g.label, Modifier.weight(1f))
            if (!large) values()
        }
        if (large) Row { values() }
        LinearProgressIndicator(
            progress = { g.seconds.toFloat() / max },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(6.dp),
            color = g.color?.let { Color(it) } ?: MaterialTheme.colorScheme.primary,
        )
    }
}
