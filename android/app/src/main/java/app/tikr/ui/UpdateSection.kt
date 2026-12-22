package app.tikr.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** Karte für „Heute“, wenn eine neue Version verfügbar ist (#47). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpdateCard() {
    val container = LocalContainer.current
    val updates = container.updates
    if (!updates.supported) return
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val state by updates.store.state.collectAsStateWithLifecycle()
    if (!settings.checkUpdates) return
    val release = state.hint(updates.version) ?: return
    val uri = LocalUriHandler.current
    val cs = MaterialTheme.colorScheme

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.secondaryContainer,
        border = hcBorderStroke() ?: BorderStroke(1.dp, cs.primary),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SystemUpdate, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.update_available, release.version), fontWeight = FontWeight.SemiBold)
            }
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = { updates.hide(release.version) }) { Text(stringResource(R.string.update_hide)) }
                FilledTonalButton(onClick = { runCatching { uri.openUri(release.url) } }) {
                    Text(stringResource(R.string.update_download))
                }
            }
        }
    }
}

/** Einstellungen und Stand unter „Über tikr“. */
@Composable
fun UpdateSettings() {
    val container = LocalContainer.current
    val updates = container.updates
    if (!updates.supported) return
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val state by updates.store.state.collectAsStateWithLifecycle()
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val cs = MaterialTheme.colorScheme
    fun checkNow() {
        checking = true
        scope.launch { updates.check(); checking = false }
    }

    Surface(shape = RoundedCornerShape(16.dp), color = cs.surfaceContainer) {
        Column {
            UpdateSwitch(stringResource(R.string.update_check_label), settings.checkUpdates) { on ->
                container.settings.update { it.copy(checkUpdates = on) }
                if (on) checkNow()
            }
            if (settings.checkUpdates) {
                UpdateSwitch(stringResource(R.string.update_prereleases_label), settings.updatePrereleases) { on ->
                    container.settings.update { it.copy(updatePrereleases = on) }
                    checkNow()
                }
            }
            HorizontalDivider(color = cs.outlineVariant)
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val release = state.available(updates.version)
                Text(
                    when {
                        checking -> stringResource(R.string.update_checking)
                        release != null -> stringResource(R.string.update_available, release.version)
                        state.failed -> stringResource(R.string.update_failed)
                        state.checkedAt > 0 -> stringResource(R.string.update_current)
                        else -> stringResource(R.string.update_never_checked)
                    },
                )
                if (state.checkedAt > 0) {
                    val at = Instant.ofEpochMilli(state.checkedAt).atZone(ZoneId.systemDefault())
                    Text(
                        stringResource(R.string.update_last_checked, "${Fmt.date(at.toLocalDate())} ${Fmt.time(state.checkedAt)}"),
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = ::checkNow, enabled = !checking) { Text(stringResource(R.string.update_check_now)) }
                    if (release != null) {
                        FilledTonalButton(onClick = { runCatching { uri.openUri(release.url) } }) {
                            Text(stringResource(R.string.update_download))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}
