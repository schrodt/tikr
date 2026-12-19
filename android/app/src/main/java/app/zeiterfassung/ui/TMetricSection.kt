package app.zeiterfassung.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zeiterfassung.integration.ConnectorFactory
import app.zeiterfassung.tmetric.TMetricAccount
import app.zeiterfassung.tmetric.TMetricClient
import app.zeiterfassung.tmetric.TMetricConfig
import app.zeiterfassung.tmetric.TMetricConnector
import app.zeiterfassung.tmetric.TMetricProject
import kotlinx.coroutines.launch

/** Einstellungen der TMetric-Schnittstelle: Token, Konto, Projektzuordnung. */
@Composable
fun TMetricSection(
    config: TMetricConfig,
    onChange: (TMetricConfig) -> Unit,
    connectorId: String?,
) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    val localProjects by container.repository.observeProjects().collectAsStateWithLifecycle(emptyList())

    var accounts by remember { mutableStateOf<List<TMetricAccount>>(emptyList()) }
    var projects by remember { mutableStateOf<List<TMetricProject>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun load(cfg: TMetricConfig) {
        busy = true
        error = null
        scope.launch {
            try {
                val client = TMetricClient(ConnectorFactory.sharedHttpClient, cfg.token)
                val user = client.user()
                accounts = user.accounts
                val account = user.accounts.firstOrNull { it.id == cfg.accountId }
                    ?: user.accounts.firstOrNull { it.id == user.activeAccountId }
                    ?: user.accounts.firstOrNull()
                    ?: error("Kein TMetric-Konto gefunden")
                val next = cfg.copy(accountId = account.id, accountName = account.name, timeZone = user.timeZone)
                projects = client.projects(account.id)
                if (next != cfg) onChange(next)
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                busy = false
            }
        }
    }

    // Bestehende Einrichtung: Projekte gleich laden
    LaunchedEffect(Unit) { if (config.token.isNotBlank() && config.accountId != 0L) load(config) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            config.token, { onChange(config.copy(token = it.trim())) },
            label = { Text("API-Token") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            supportingText = { Text("TMetric → Mein Profil → „Get new API token“. Gilt ein Jahr.") },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(enabled = config.token.isNotBlank() && !busy, onClick = { load(config) }) {
                Text(if (projects == null) "Verbinden" else "Neu laden")
            }
            if (busy) {
                Spacer(Modifier.width(12.dp))
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        val list = projects
        if (list != null) {
            if (accounts.size > 1) {
                SimpleDropdown(
                    "Konto", accounts, accounts.firstOrNull { it.id == config.accountId } ?: accounts.first(), { it.name },
                    onSelect = { a -> onChange(config.copy(accountId = a.id, accountName = a.name, projectMap = emptyMap())); load(config.copy(accountId = a.id)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text("Konto: ${config.accountName} · ${list.size} Projekte", style = MaterialTheme.typography.bodyMedium)
            }

            Text("Projektzuordnung", style = MaterialTheme.typography.titleSmall)
            Text(
                "Ohne Zuordnung wird das TMetric-Projekt mit gleichem Namen genommen. Gibt es keins, landet der " +
                    "Projektname in der Notiz. Mit „Nicht übertragen“ bleiben die Einträge eines Projekts nur in " +
                    "der App; einzelne Einträge lassen sich beim Bearbeiten abweichend ein- oder ausschließen.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )
            val none = TMetricProject(-1, "", null)
            val skip = TMetricProject(-2, "", null)
            localProjects.filter { !it.project.archived }.forEach { p ->
                val pid = p.project.id
                val explicit = config.projectMap[pid]?.let { id -> list.firstOrNull { it.id == id } }
                val auto = TMetricConnector.matchProject(p.project.name, p.client?.name, list)
                SimpleDropdown(
                    projectLabel(p),
                    listOf(none, skip) + list,
                    if (pid in config.excludedProjects) skip else explicit ?: none,
                    { o ->
                        when (o.id) {
                            -1L -> auto?.let { "Automatisch: ${it.name}" } ?: "Kein TMetric-Projekt"
                            -2L -> "Nicht übertragen"
                            else -> listOfNotNull(o.name, o.client).joinToString(" · ")
                        }
                    },
                    onSelect = { o ->
                        onChange(
                            when (o.id) {
                                -2L -> config.copy(projectMap = config.projectMap - pid, excludedProjects = config.excludedProjects + pid)
                                -1L -> config.copy(projectMap = config.projectMap - pid, excludedProjects = config.excludedProjects - pid)
                                else -> config.copy(projectMap = config.projectMap + (pid to o.id), excludedProjects = config.excludedProjects - pid)
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Einträge ohne Projekt übertragen")
                    Text("Gilt, solange beim Eintrag nichts anderes eingestellt ist", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline)
                }
                Switch(config.sendWithoutProject, { onChange(config.copy(sendWithoutProject = it)) })
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Tags übertragen")
                Text("Fehlende Tags legt TMetric selbst an", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline)
            }
            Switch(config.sendTags, { onChange(config.copy(sendTags = it)) })
        }
        Text(
            "Hinweis: TMetric führt eine lückenlose Zeitleiste. Ein übertragener Eintrag überschreibt dort, was im " +
                "selben Zeitraum liegt. Pausen werden vom Ende abgezogen, Einträge über Mitternacht geteilt.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
        )
        if (connectorId != null) {
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        val from = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
                        val n = container.repository.resendEntries(connectorId, from)
                        snackbar.showSnackbar("$n Einträge werden übertragen")
                    }
                },
            ) { Text("Einträge der letzten 30 Tage übertragen") }
        }
    }
}

/** Einstellungen der eingeschalteten TMetric-Schnittstelle; null, wenn keine eingerichtet ist. */
@Composable
fun rememberTMetricConfig(): TMetricConfig? {
    val connectors by LocalContainer.current.repository.observeConnectors().collectAsStateWithLifecycle(emptyList())
    return remember(connectors) {
        connectors.firstOrNull { it.enabled && it.type == app.zeiterfassung.integration.ConnectorType.TMETRIC.name }?.let {
            runCatching { app.zeiterfassung.integration.PayloadJson.decodeFromString(TMetricConfig.serializer(), it.configJson) }.getOrNull()
        }
    }
}
