@file:OptIn(ExperimentalMaterial3Api::class)

package app.tikr.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import app.tikr.domain.Period
import app.tikr.domain.PeriodKind
import app.tikr.i18n.tr
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun EntriesScreen(onEdit: (String) -> Unit) {
    val repo = LocalContainer.current.repository
    val zone = remember { ZoneId.systemDefault() }
    var kind by rememberSaveable { mutableStateOf(PeriodKind.WEEK) }
    var anchor by rememberSaveable { mutableStateOf(LocalDate.now(zone).toString()) }
    val period = Period.of(kind, LocalDate.parse(anchor))
    val entries by remember(period) { repo.observeRange(period.startMs(zone), period.endMs(zone)) }
        .collectAsStateWithLifecycle(emptyList())
    val now = System.currentTimeMillis()
    val tmetric = rememberTMetricConfig()

    val byDay = entries
        .groupBy { Instant.ofEpochMilli(it.entry.startEpochMs).atZone(zone).toLocalDate() }
        .toSortedMap(compareByDescending { it })

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.entries_title), Modifier.heading()) }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { onEdit("new") }) { Icon(Icons.Default.Add, stringResource(R.string.entries_add)) }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            val kinds = listOf(PeriodKind.DAY, PeriodKind.WEEK, PeriodKind.MONTH)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                kinds.forEachIndexed { i, k ->
                    SegmentedButton(
                        selected = kind == k,
                        onClick = { kind = k },
                        shape = SegmentedButtonDefaults.itemShape(i, kinds.size),
                        icon = { if (!isLargeFont()) SegmentedButtonDefaults.Icon(kind == k) },
                    ) { FitText(k.label) }
                }
            }
            PeriodNavigator(
                label = periodLabel(period),
                onPrev = { anchor = period.shift(-1).from.toString() },
                onNext = { anchor = period.shift(1).from.toString() },
                onLabelClick = { anchor = LocalDate.now(zone).toString() },
            )
            // Summen sind Arbeitszeit; Privates wird je Tag zusätzlich genannt (#63).
            fun work(list: List<app.tikr.data.db.EntryWithDetails>) =
                list.filter { it.project?.project?.isPrivate != true }.sumOf { netSeconds(it, now) }
            val total = work(entries)
            Text(
                pluralStringResource(R.plurals.entries_total, entries.size, Fmt.duration(total), entries.size),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp)
                    .readAs(pluralStringResource(R.plurals.entries_total, entries.size, Fmt.spoken(total), entries.size)),
            )
            if (period.from == period.to) DayOffSwitch(period.from, Modifier.padding(horizontal = 16.dp))
            if (entries.isEmpty()) {
                Text(
                    stringResource(R.string.entries_empty),
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(16.dp),
                )
            }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                byDay.forEach { (day, list) ->
                    item(key = "h$day") {
                        val daySeconds = work(list)
                        val dayPrivate = list.sumOf { netSeconds(it, now) } - daySeconds
                        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp)
                            .readAs("${Fmt.day(day)}, ${Fmt.spoken(daySeconds)}").heading()) {
                            Text(Fmt.day(day), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.primary)
                            if (dayPrivate > 0) {
                                Text(stringResource(R.string.today_private, Fmt.duration(dayPrivate)) + "   ",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                            }
                            Text(Fmt.duration(daySeconds), fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary)
                        }
                        HorizontalDivider()
                    }
                    items(list.sortedBy { it.entry.startEpochMs }, key = { it.entry.id }) { e ->
                        EntryRow(e, now, onClick = { onEdit(e.entry.id) }, tmetric = tmetric)
                        HorizontalDivider()
                    }
                }
                item { androidx.compose.foundation.layout.Spacer(Modifier.padding(40.dp)) }
            }
        }
    }
}

fun periodLabel(p: Period): String = when (p.kind) {
    PeriodKind.DAY -> Fmt.day(p.from)
    PeriodKind.WEEK -> tr(
        R.string.entries_week_label,
        p.from.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR), Fmt.shortDay(p.from), Fmt.shortDay(p.to),
    )
    PeriodKind.MONTH -> Fmt.month(p.from)
    PeriodKind.YEAR -> p.from.year.toString()
}
