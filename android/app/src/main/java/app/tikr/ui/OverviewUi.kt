package app.tikr.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import app.tikr.data.db.ProjectEntity
import app.tikr.overview.OverviewConfig
import app.tikr.overview.OverviewList
import app.tikr.overview.OverviewStore
import app.tikr.overview.overviewFields
import app.tikr.overview.overviewNumber

/** Die Liste der Projektübersicht, solange eine eingerichtet und eingeschaltet ist; sonst null. */
@Composable
fun rememberOverview(): OverviewList? {
    val container = LocalContainer.current
    val connectors by remember { container.repository.observeConnectors() }.collectAsStateWithLifecycle(emptyList())
    val list by container.overviewStore.list.collectAsStateWithLifecycle()
    return list.takeIf { OverviewStore.active(connectors) != null }
}

/** Zugang einrichten: Adresse, Schlüssel und Person (#57, #58). */
@Composable
fun OverviewSection(config: OverviewConfig, onChange: (OverviewConfig) -> Unit) {
    OutlinedTextField(
        config.url, { onChange(config.copy(url = it)) }, label = { Text(stringResource(R.string.overview_url)) },
        supportingText = { Text(stringResource(R.string.overview_url_hint)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        config.token, { onChange(config.copy(token = it)) }, label = { Text(stringResource(R.string.overview_token)) },
        visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        config.person, { onChange(config.copy(person = it)) }, label = { Text(stringResource(R.string.overview_person)) },
        supportingText = { Text(stringResource(R.string.overview_person_hint)) },
        isError = config.person.isBlank(), singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Auftragsposition (#59) und Art der Zeit (#60) eines Eintrags. Zeigt nichts ohne Projektübersicht.
 * [onChange] bekommt beide Werte so, wie sie zum Projekt passen.
 */
@Composable
fun OverviewFields(project: ProjectEntity?, line: String?, type: String?, onChange: (String?, String?) -> Unit) {
    val list = rememberOverview() ?: return
    val number = overviewNumber(project?.externalRef)
    // Eigene und private Projekte werden nicht übertragen.
    if (project != null && number == null) return
    val (currentLine, currentType) = overviewFields(list, project != null, number, line, type)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val remote = number?.let { list.project(it) }
        val lines = remote?.lines.orEmpty().filter { it.active || it.id == currentLine }
        if (lines.isNotEmpty()) {
            val none = stringResource(R.string.overview_no_line)
            SimpleDropdown(
                label = stringResource(R.string.overview_line),
                options = listOf<String?>(null) + lines.map { it.id },
                selected = currentLine,
                optionLabel = { id -> lines.firstOrNull { it.id == id }?.name ?: none },
                onSelect = { onChange(it, currentType) },
            )
        }
        // Ohne Projekt nur die Arten, die das erlauben; eine entfernte Art bleibt sichtbar.
        val types = list.types.filter { project != null || it.withoutProject }
        if (types.isEmpty()) return@Column
        val language = Fmt.locale.language
        Text(stringResource(R.string.overview_type), style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            types.forEach { t ->
                FilterChip(
                    selected = t.id == currentType,
                    // Ohne Projekt lässt sich die Art wieder abwählen; mit Projekt ist immer genau eine gewählt.
                    onClick = { onChange(currentLine, if (project == null && t.id == currentType) null else t.id) },
                    label = { Text(t.label(language)) },
                )
            }
            currentType?.takeIf { id -> types.none { it.id == id } }?.let { old ->
                FilterChip(selected = true, onClick = {}, label = { Text(list.type(old)?.label(language) ?: old) })
            }
        }
    }
}
