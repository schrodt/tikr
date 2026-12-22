package app.tikr.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Schalter „Tag ohne Soll“ für genau einen Tag (#64). */
@Composable
fun DayOffSwitch(day: LocalDate, modifier: Modifier = Modifier) {
    val repo = LocalContainer.current.repository
    val scope = rememberCoroutineScope()
    val daysOff by remember { repo.observeDaysOff() }.collectAsStateWithLifecycle(emptyList())
    val off = day in daysOff
    Row(
        modifier.fillMaxWidth().toggleable(off, role = Role.Switch) { on -> scope.launch { repo.setDayOff(day, on) } }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.day_off_switch), Modifier.weight(1f))
        Switch(off, onCheckedChange = null)
    }
}

/** Liste der markierten Tage unter *Optionen → Arbeitszeit*; hier auch für Zukunft und Vergangenheit anlegen. */
@Composable
fun DaysOffSetting() {
    val repo = LocalContainer.current.repository
    val scope = rememberCoroutineScope()
    val daysOff by remember { repo.observeDaysOff() }.collectAsStateWithLifecycle(emptyList())
    var picking by rememberSaveable { mutableStateOf(false) }
    var showAll by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.days_off_title))
        Text(stringResource(R.string.days_off_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline)
        // Kommende zuerst sichtbar; ältere nur auf Wunsch, damit die Liste kurz bleibt.
        val recent = LocalDate.now().minusDays(14)
        daysOff.filter { showAll || it >= recent }.forEach { day ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(Fmt.day(day), Modifier.weight(1f))
                IconButton(onClick = { scope.launch { repo.setDayOff(day, false) } }) {
                    Icon(Icons.Default.Close, stringResource(R.string.days_off_remove, Fmt.day(day)))
                }
            }
        }
        if (!showAll && daysOff.any { it < recent }) {
            TextButton(onClick = { showAll = true }) { Text(stringResource(R.string.days_off_show_older)) }
        }
        OutlinedButton(onClick = { picking = true }) { Text(stringResource(R.string.days_off_add)) }
    }
    if (picking) {
        DatePickerDialogField(LocalDate.now(), { picking = false }) { day ->
            picking = false
            scope.launch { repo.setDayOff(day, true) }
        }
    }
}
