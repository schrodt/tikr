package app.tikr.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import app.tikr.timer.Reminders
import java.time.LocalTime

/** Erinnerungen unter *Optionen → Arbeitszeit* (#24); alle standardmäßig aus. */
@Composable
fun ReminderSettings() {
    val store = LocalContainer.current.settings
    val settings by store.settings.collectAsStateWithLifecycle()

    // Ohne Berechtigung käme nie eine Erinnerung: beim Einschalten danach fragen.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun ask(on: Boolean) {
        if (on && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    SectionHeader(stringResource(R.string.remind_title))

    ReminderSwitch(stringResource(R.string.remind_long), settings.remindLong) { on -> ask(on); store.update { it.copy(remindLong = on) } }
    if (settings.remindLong) {
        SimpleDropdown(
            label = stringResource(R.string.remind_after),
            options = (4..16).toList(),
            selected = settings.remindLongHours,
            optionLabel = { "$it h" },
            onSelect = { h -> store.update { it.copy(remindLongHours = h) } },
            modifier = Modifier.fillMaxWidth(),
        )
    }

    ReminderSwitch(stringResource(R.string.remind_out), settings.remindClockOut) { on -> ask(on); store.update { it.copy(remindClockOut = on) } }
    if (settings.remindClockOut) {
        ReminderTime(stringResource(R.string.remind_out), settings.remindClockOutMinute) { m -> store.update { it.copy(remindClockOutMinute = m) } }
    }

    ReminderSwitch(stringResource(R.string.remind_in), settings.remindClockIn) { on -> ask(on); store.update { it.copy(remindClockIn = on) } }
    if (settings.remindClockIn) {
        ReminderTime(stringResource(R.string.remind_in), settings.remindClockInMinute) { m -> store.update { it.copy(remindClockInMinute = m) } }
    }

    if (settings.remindLong || settings.remindClockOut || settings.remindClockIn) {
        Text(
            stringResource(R.string.remind_hint),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
        )
    }
}

@Composable
private fun ReminderSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) { Text(label) }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun ReminderTime(title: String, minute: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val time: LocalTime = Reminders.minuteOfDay(minute)
    OutlinedButton(onClick = { open = true }) { Text(stringResource(R.string.remind_time, time.toString())) }
    if (open) TimePickerDialogField(time, title, { open = false }) { onPick(it.hour * 60 + it.minute) }
}
