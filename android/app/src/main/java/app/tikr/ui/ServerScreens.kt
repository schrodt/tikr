@file:OptIn(ExperimentalMaterial3Api::class)

package app.tikr.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.DeliveryStats
import app.tikr.integration.ConnectorFactory
import app.tikr.integration.ConnectorType
import app.tikr.integration.OwnServer
import app.tikr.integration.PayloadJson
import app.tikr.integration.UrlSafety
import app.tikr.integration.WebhookConfig
import kotlinx.coroutines.launch
import java.util.UUID

/** Kurzfassung für die Zeile „Eigener Server“ auf der Seite „Verbindungen“. */
@Composable
fun ownServerSummary(servers: List<ConnectorEntity>, stats: List<DeliveryStats>): String {
    if (servers.isEmpty()) return stringResource(R.string.srv_not_set_up)
    val failed = servers.sumOf { c -> stats.firstOrNull { it.connectorId == c.id }?.failed ?: 0 }
    return listOfNotNull(
        // Ein Server: seine Adresse; mehrere: ihre Namen.
        servers.singleOrNull()?.let { c -> OwnServer.config(c)?.url?.let { OwnServer.display(OwnServer.baseOf(it)) } }
            ?: servers.joinToString(", ") { it.name },
        if (failed > 0) stringResource(R.string.settings_failed_count, failed) else null,
    ).joinToString(" · ")
}

/** Inhalt der Unterseite „Eigener Server“: alle Server mit Status, Schalter und „Server hinzufügen“. */
@Composable
fun OwnServerSection(onEditServer: (String) -> Unit) {
    val repo = LocalContainer.current.repository
    val scope = rememberCoroutineScope()
    val connectors by repo.observeConnectors().collectAsStateWithLifecycle(emptyList())
    val stats by repo.observeDeliveryStats().collectAsStateWithLifecycle(emptyList())
    val servers = connectors.filter(OwnServer::isOwnServer)

    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(R.string.srv_intro),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.outline,
    )
    Spacer(Modifier.height(8.dp))
    if (servers.isEmpty()) {
        Text(stringResource(R.string.srv_none), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
    }
    servers.forEach { c ->
        val s = stats.firstOrNull { it.connectorId == c.id }
        val base = OwnServer.config(c)?.url?.let(OwnServer::baseOf).orEmpty()
        val status = buildList {
            add(OwnServer.display(base))
            if (s != null) {
                add(stringResource(R.string.settings_sent_count, s.done))
                if (s.pending > 0) add(stringResource(R.string.settings_pending_count, s.pending))
                if (s.failed > 0) add(stringResource(R.string.settings_failed_count, s.failed))
            }
        }.joinToString(" · ")
        Row(
            Modifier.fillMaxWidth()
                .clickable { onEditServer(c.id) }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(c.name, style = MaterialTheme.typography.bodyLarge)
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                if (s != null && (s.pending > 0 || s.failed > 0) && s.lastError != null) {
                    Text(s.lastError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2)
                }
            }
            Switch(c.enabled, { on -> scope.launch { repo.saveConnector(c.copy(enabled = on)) } })
        }
        HorizontalDivider()
    }
    if (servers.any { c -> (stats.firstOrNull { it.connectorId == c.id }?.failed ?: 0) > 0 }) {
        TextButton(onClick = { scope.launch { repo.retryFailedDeliveries() } }) {
            Icon(Icons.Default.Refresh, null)
            Text(stringResource(R.string.settings_retry_failed), Modifier.padding(start = 4.dp))
        }
    }
    Spacer(Modifier.height(12.dp))
    Button(onClick = { onEditServer("new") }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.Add, null)
        Text(stringResource(R.string.srv_add), Modifier.padding(start = 4.dp))
    }
    Spacer(Modifier.height(16.dp))
}

/**
 * Einrichten eines tikr-Servers mit Name, Adresse und Token. Übrige Webhook-Einstellungen
 * (Ereignisse, Signatur, Header) bleiben erhalten und lassen sich über „Als Webhook bearbeiten“ ändern.
 */
@Composable
fun ServerEditScreen(serverId: String?, onDone: () -> Unit, onEditAsWebhook: (String) -> Unit) {
    val container = LocalContainer.current
    val repo = container.repository
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val isNew = serverId == null
    val defaultName = stringResource(R.string.srv_title)

    var loaded by rememberSaveable { mutableStateOf(isNew) }
    var id by rememberSaveable { mutableStateOf(serverId ?: UUID.randomUUID().toString()) }
    var createdAt by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    var name by rememberSaveable { mutableStateOf(if (isNew) defaultName else "") }
    var enabled by rememberSaveable { mutableStateOf(true) }
    var events by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var token by rememberSaveable { mutableStateOf("") }
    var otherJson by rememberSaveable { mutableStateOf(PayloadJson.encodeToString(WebhookConfig.serializer(), WebhookConfig())) }
    var showToken by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var check by remember { mutableStateOf<OwnServer.Check?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(serverId) {
        if (loaded || serverId == null) return@LaunchedEffect
        val c = repo.getConnector(serverId) ?: run { onDone(); return@LaunchedEffect }
        val w = OwnServer.config(c) ?: WebhookConfig()
        id = c.id; createdAt = c.createdAt; name = c.name; enabled = c.enabled; events = c.eventFilter
        address = OwnServer.baseOf(w.url); token = w.bearerToken
        otherJson = PayloadJson.encodeToString(WebhookConfig.serializer(), w)
        loaded = true
    }

    fun build(): ConnectorEntity {
        val other = PayloadJson.decodeFromString(WebhookConfig.serializer(), otherJson)
        val config = other.copy(url = OwnServer.eventsUrl(address), bearerToken = token.trim(),
            method = "POST", contentType = "application/json", bodyTemplate = "")
        return ConnectorEntity(
            id = id, name = name.trim().ifEmpty { defaultName }, type = ConnectorType.WEBHOOK.name, enabled = enabled,
            configJson = PayloadJson.encodeToString(WebhookConfig.serializer(), config), eventFilter = events, createdAt = createdAt,
        )
    }

    val valid = OwnServer.isValidBase(address)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.srv_title), Modifier.heading()) },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) } },
                actions = {
                    if (!isNew) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, stringResource(R.string.common_delete)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.srv_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.common_name)) }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.conn_active), Modifier.weight(1f))
                Switch(enabled, { enabled = it })
            }
            OutlinedTextField(
                address, { address = it; check = null },
                label = { Text(stringResource(R.string.srv_address)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                supportingText = {
                    val hint = if (valid) UrlSafety.cleartextHint(OwnServer.normalizeBase(address)) else null
                    if (hint != null) Text(hint, color = MaterialTheme.colorScheme.error)
                    else Text(stringResource(R.string.srv_address_hint))
                },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                token, { token = it; check = null },
                label = { Text(stringResource(R.string.srv_token)) }, singleLine = true,
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                supportingText = { Text(stringResource(R.string.srv_token_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.conn_show_secrets), Modifier.weight(1f))
                Switch(showToken, { showToken = it })
            }

            check?.let { result ->
                val (text, ok) = when (result) {
                    is OwnServer.Check.Ok -> stringResource(R.string.srv_check_ok, result.version) to true
                    is OwnServer.Check.TokenRejected -> stringResource(R.string.srv_check_token, result.version) to false
                    OwnServer.Check.NotTikr -> stringResource(R.string.srv_check_not_tikr) to false
                    is OwnServer.Check.Unreachable -> stringResource(R.string.srv_check_unreachable, result.message) to false
                }
                Text(text, color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            }
            if (!isNew) ConnectionProjectDefaults(id)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = valid && !checking,
                    onClick = {
                        checking = true; check = null
                        scope.launch {
                            check = OwnServer.check(ConnectorFactory.sharedHttpClient, address, token)
                            checking = false
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(if (checking) R.string.srv_checking else R.string.srv_check)) }
                Button(
                    enabled = valid && loaded,
                    onClick = { scope.launch { repo.saveConnector(build()); onDone() } },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.common_save)) }
            }
            TextButton(enabled = valid, onClick = { runCatching { uri.openUri(OwnServer.normalizeBase(address) + "/") } }) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null)
                Text(stringResource(R.string.srv_open_web), Modifier.padding(start = 4.dp))
            }
            if (!isNew) {
                TextButton(onClick = { onEditAsWebhook(id) }) {
                    Text(stringResource(R.string.srv_edit_as_webhook))
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            stringResource(R.string.conn_delete_title),
            stringResource(R.string.conn_delete_text),
            stringResource(R.string.common_delete),
            onDismiss = { confirmDelete = false },
        ) {
            scope.launch { repo.deleteConnector(build()); onDone() }
        }
    }
}

/**
 * Öffnet eine vorhandene Verbindung im passenden Bildschirm: eigene Server im Server-Bildschirm,
 * alles andere (und „Als Webhook bearbeiten“, [raw]) im allgemeinen Verbindungs-Bildschirm.
 */
@Composable
fun ConnectorRoute(id: String, raw: Boolean, onDone: () -> Unit, onEditAsWebhook: (String) -> Unit) {
    if (raw || id.startsWith("new-")) {
        ConnectorEditScreen(idOrNewType = id, onDone = onDone)
        return
    }
    val repo = LocalContainer.current.repository
    var server by remember(id) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(id) { server = repo.getConnector(id)?.let(OwnServer::isOwnServer) ?: false }
    when (server) {
        null -> Unit
        true -> ServerEditScreen(serverId = id, onDone = onDone, onEditAsWebhook = onEditAsWebhook)
        false -> ConnectorEditScreen(idOrNewType = id, onDone = onDone)
    }
}
