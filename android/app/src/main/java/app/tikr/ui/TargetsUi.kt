package app.tikr.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import app.tikr.data.db.ConnectorEntity
import app.tikr.integration.ConnectorType
import app.tikr.integration.ProjectOrigin
import app.tikr.integration.TargetStep
import app.tikr.integration.Targets
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * Fragt für jeden Schritt nach (#55): entfernen oder belassen bzw. nur künftige oder auch vorhandene.
 * [onDone] bekommt die bejahten Schritte; „Abbrechen“ verwirft die ganze Änderung.
 */
@Composable
fun TargetChangeDialogs(steps: List<TargetStep>, onCancel: () -> Unit, onDone: (List<TargetStep>) -> Unit) {
    var index by remember(steps) { mutableStateOf(0) }
    var confirmed by remember(steps) { mutableStateOf(emptyList<TargetStep>()) }
    val step = steps.getOrNull(index) ?: return

    fun answer(yes: Boolean) {
        if (yes) confirmed = confirmed + step
        if (index + 1 < steps.size) index++ else onDone(confirmed)
    }

    val since = Fmt.date(Instant.ofEpochMilli(step.sinceMs).atZone(ZoneId.systemDefault()).toLocalDate())
    val count = step.entryIds.size
    val text = if (step.remove) {
        buildString {
            append(pluralStringResource(R.plurals.target_remove_text, count, count, step.connectorName, since))
            if (!step.canRemove) append("\n\n").append(stringResource(R.string.target_cannot_remove))
            else if (step.reportOnly) append("\n\n").append(stringResource(R.string.target_report_only))
        }
    } else {
        pluralStringResource(R.plurals.target_add_text, count, count, step.connectorName, since)
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(step.connectorName) },
        text = { Text(text) },
        confirmButton = {
            // Löschen ist nie die hervorgehobene Vorauswahl: beide Antworten sind gleich gestaltet.
            Column(horizontalAlignment = Alignment.End) {
                if (step.remove) {
                    if (step.canRemove) TextButton(onClick = { answer(true) }) { Text(stringResource(R.string.target_remove)) }
                    TextButton(onClick = { answer(false) }) { Text(stringResource(R.string.target_keep)) }
                } else {
                    TextButton(onClick = { answer(false) }) { Text(stringResource(R.string.target_future_only)) }
                    TextButton(onClick = { answer(true) }) { Text(stringResource(R.string.target_existing_too)) }
                }
                TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) }
            }
        },
    )
}

/** Abschnitt „Übertragen an“ im Projekt-Dialog: ein Haken je Verbindung. */
@Composable
fun ProjectTargets(connectors: List<ConnectorEntity>, checked: (ConnectorEntity) -> Boolean, onChange: (ConnectorEntity, Boolean) -> Unit) {
    // Ausgeschaltete Verbindungen werden ausgeblendet; ihre gespeicherte Auswahl bleibt unverändert.
    // Die Projektübersicht bekommt immer genau die geteilten Projekte; dort gibt es nichts zu wählen.
    val active = connectors.filter { it.enabled && !Targets.isOverview(it) }
    if (active.isEmpty()) return
    Column {
        Text(stringResource(R.string.target_title))
        active.forEach { c ->
            Row(
                Modifier.fillMaxWidth().toggleable(checked(c), role = Role.Checkbox) { onChange(c, it) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked(c), onCheckedChange = null)
                Spacer(Modifier.width(8.dp))
                Text(c.name)
            }
        }
    }
}

/**
 * Vorgaben einer vorhandenen Verbindung: neue Projekte und Einträge ohne Projekt. Wirkt sofort.
 * TMetric hat für „ohne Projekt“ einen eigenen Schalter.
 */
@Composable
fun ConnectionProjectDefaults(connectorId: String) {
    val repo = LocalContainer.current.repository
    val scope = rememberCoroutineScope()
    val connectors by repo.observeConnectors().collectAsStateWithLifecycle(emptyList())
    val projects by repo.observeProjects().collectAsStateWithLifecycle(emptyList())
    val connector = connectors.firstOrNull { it.id == connectorId } ?: return
    var pending by remember { mutableStateOf<Pair<ConnectorEntity, List<TargetStep>>?>(null) }

    fun change(next: ConnectorEntity) {
        scope.launch {
            val steps = repo.planTargetChange(connector, next)
            if (steps.isEmpty()) repo.applyTargetChange(listOf(next)) else pending = next to steps
        }
    }
    val rules = Targets.rules(connector)

    Column {
        if (connector.type == ConnectorType.TMETRIC.name) {
            // TMetric ist eine Quelle mit eigener Projektliste; private Projekte gehen nie dorthin.
            DefaultSwitch(stringResource(R.string.target_new_projects), rules.newProjects) { on ->
                val directory = Targets.directory(projects.map { it.project }, connectors)
                scope.launch { repo.saveConnector(Targets.withNewProjects(connector, on, projects.map { it.project.id }, directory)) }
            }
        } else {
            DefaultSwitch(stringResource(R.string.target_kind_own), Targets.kindDefault(rules, ProjectOrigin.OWN)) { on ->
                change(Targets.withRules(connector, rules.copy(own = on)))
            }
            if (connectors.any { it.enabled && it.type == ConnectorType.TMETRIC.name }) {
                DefaultSwitch(stringResource(R.string.target_kind_tmetric), Targets.kindDefault(rules, ProjectOrigin.TMETRIC)) { on ->
                    change(Targets.withRules(connector, rules.copy(fromTMetric = on)))
                }
            }
            if (connectors.any { it.enabled && Targets.isOverview(it) }) {
                DefaultSwitch(stringResource(R.string.target_kind_overview), Targets.kindDefault(rules, ProjectOrigin.OVERVIEW)) { on ->
                    change(Targets.withRules(connector, rules.copy(fromOverview = on)))
                }
            }
            DefaultSwitch(stringResource(R.string.target_kind_private), rules.privateProjects) { on ->
                change(Targets.withRules(connector, rules.copy(privateProjects = on)))
            }
            DefaultSwitch(stringResource(R.string.target_without_project), Targets.includesProject(connector, null)) { on ->
                change(Targets.withProject(connector, null, on))
            }
        }
    }
    pending?.let { (next, steps) ->
        TargetChangeDialogs(steps, onCancel = { pending = null }) { confirmed ->
            pending = null
            scope.launch { repo.applyTargetChange(listOf(next), confirmed) }
        }
    }
}

@Composable
private fun DefaultSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(checked, onCheckedChange = null)
    }
}
