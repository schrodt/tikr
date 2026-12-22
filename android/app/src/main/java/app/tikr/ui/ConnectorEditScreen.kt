@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.tikr.ui

import app.tikr.integration.Targets
import app.tikr.integration.TargetStep
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import app.tikr.R
import app.tikr.data.db.ConnectorEntity
import app.tikr.i18n.tr
import app.tikr.i18n.trPlural
import app.tikr.integration.BroadcastConfig
import app.tikr.integration.ConnectorFactory
import app.tikr.integration.ConnectorType
import app.tikr.overview.OverviewClient
import app.tikr.overview.OverviewConfig
import app.tikr.integration.DeliveryResult
import app.tikr.integration.EventType
import app.tikr.integration.PayloadJson
import app.tikr.integration.WebhookConfig
import app.tikr.tmetric.TMetricConfig
import kotlinx.coroutines.launch
import java.util.UUID

/** Vorlagen für häufige Ziele; ausgefüllt werden URL, Methode, Inhaltstyp und Body. */
private data class Preset(@StringRes val label: Int, val urlHint: String?, val contentType: String, val body: String)

private val presets = listOf(
    Preset(R.string.conn_preset_full_event, null, "application/json", ""),
    Preset(
        R.string.conn_preset_compact_json, null, "application/json",
        """
        {
          "id": "{{entry.id}}",
          "event": "{{event}}",
          "date": "{{entry.start_date}}",
          "start": "{{entry.start}}",
          "end": {{json:entry.end}},
          "minutes": {{json:entry.duration_minutes}},
          "project": "{{entry.project_name}}",
          "client": "{{entry.client_name}}",
          "reference": {{json:entry.project.external_ref}},
          "note": "{{entry.note}}",
          "tags": {{json:entry.tags}}
        }
        """.trimIndent(),
    ),
    Preset(
        R.string.conn_preset_chat, null, "application/json",
        """{"text": "{{event}}: {{entry.project_name}} {{entry.start_time}}–{{entry.end_time}} ({{entry.duration_hours}} h) {{entry.note}}"}""",
    ),
    Preset(
        R.string.conn_preset_form, null, "application/x-www-form-urlencoded",
        "event={{event}}&id={{entry.id}}&start={{entry.start}}&end={{entry.end}}&minutes={{entry.duration_minutes}}&project={{entry.project_name}}&note={{entry.note}}",
    ),
)

@Composable
fun ConnectorEditScreen(idOrNewType: String, onDone: () -> Unit) {
    val container = LocalContainer.current
    val repo = container.repository
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isNew = idOrNewType.startsWith("new-")
    val initialType = if (isNew) ConnectorType.valueOf(idOrNewType.removePrefix("new-")) else null

    var loaded by rememberSaveable { mutableStateOf(isNew) }
    var id by rememberSaveable { mutableStateOf(if (isNew) UUID.randomUUID().toString() else idOrNewType) }
    var createdAt by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    var type by rememberSaveable { mutableStateOf(initialType ?: ConnectorType.WEBHOOK) }
    var name by rememberSaveable { mutableStateOf(initialType?.label ?: "") }
    var enabled by rememberSaveable { mutableStateOf(true) }
    var events by rememberSaveable {
        mutableStateOf("")
    }

    // Webhook
    var url by rememberSaveable { mutableStateOf("") }
    var method by rememberSaveable { mutableStateOf("POST") }
    var contentType by rememberSaveable { mutableStateOf("application/json") }
    var bearer by rememberSaveable { mutableStateOf("") }
    var hmac by rememberSaveable { mutableStateOf("") }
    var headers by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    // Broadcast
    var action by rememberSaveable { mutableStateOf(BroadcastConfig.DEFAULT_ACTION) }
    var targetPackage by rememberSaveable { mutableStateOf("") }
    // TMetric (als JSON gehalten, damit es Bildschirmdrehungen übersteht)
    var tmetricJson by rememberSaveable {
        // Neu eingerichtet: nur Projekte mit Gegenstück in TMetric (#63).
        mutableStateOf(PayloadJson.encodeToString(TMetricConfig.serializer(), TMetricConfig(sendUnmatched = false)))
    }
    val tmetric = PayloadJson.decodeFromString(TMetricConfig.serializer(), tmetricJson)

    // Projektübersicht (als JSON gehalten wie TMetric)
    var overviewJson by rememberSaveable {
        mutableStateOf(PayloadJson.encodeToString(OverviewConfig.serializer(), OverviewConfig()))
    }
    val overview = PayloadJson.decodeFromString(OverviewConfig.serializer(), overviewJson)
    var showSecrets by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(idOrNewType) {
        if (loaded) return@LaunchedEffect
        val c = repo.getConnector(idOrNewType) ?: run { onDone(); return@LaunchedEffect }
        id = c.id
        createdAt = c.createdAt
        type = ConnectorType.valueOf(c.type)
        name = c.name
        enabled = c.enabled
        events = c.eventFilter
        when (type) {
            ConnectorType.WEBHOOK -> {
                val w = PayloadJson.decodeFromString(WebhookConfig.serializer(), c.configJson)
                url = w.url; method = w.method; contentType = w.contentType; bearer = w.bearerToken
                hmac = w.hmacSecret; body = w.bodyTemplate
                headers = w.headers.entries.joinToString("\n") { "${it.key}: ${it.value}" }
            }
            ConnectorType.BROADCAST -> {
                val b = PayloadJson.decodeFromString(BroadcastConfig.serializer(), c.configJson)
                action = b.action; targetPackage = b.targetPackage
            }
            ConnectorType.TMETRIC -> tmetricJson = c.configJson
            ConnectorType.NEXTCLOUD_CALENDAR -> Unit // eigener Bildschirm
            ConnectorType.PROJECT_OVERVIEW -> overviewJson = c.configJson
        }
        loaded = true
    }

    fun build(): ConnectorEntity {
        val config = when (type) {
            ConnectorType.WEBHOOK -> PayloadJson.encodeToString(
                WebhookConfig.serializer(),
                WebhookConfig(
                    url = url.trim(),
                    method = method,
                    contentType = contentType.trim().ifEmpty { "application/json" },
                    headers = headers.lines().mapNotNull { line ->
                        val i = line.indexOf(':')
                        if (i <= 0) null else line.substring(0, i).trim() to line.substring(i + 1).trim()
                    }.toMap(),
                    bearerToken = bearer.trim(),
                    hmacSecret = hmac.trim(),
                    bodyTemplate = body,
                ),
            )
            ConnectorType.BROADCAST -> PayloadJson.encodeToString(
                BroadcastConfig.serializer(),
                BroadcastConfig(action.trim(), targetPackage.trim()),
            )
            ConnectorType.TMETRIC -> tmetricJson
            ConnectorType.NEXTCLOUD_CALENDAR -> error("Wird im Nextcloud-Bildschirm eingerichtet")
            ConnectorType.PROJECT_OVERVIEW -> overviewJson
        }
        return ConnectorEntity(
            id = id, name = name.trim().ifEmpty { type.label }, type = type.name, enabled = enabled,
            configJson = config, eventFilter = events, createdAt = createdAt,
        )
    }

    val valid = when (type) {
        ConnectorType.WEBHOOK -> url.trim().startsWith("http://") || url.trim().startsWith("https://")
        ConnectorType.BROADCAST -> action.isNotBlank()
        ConnectorType.TMETRIC -> tmetric.token.isNotBlank() && tmetric.accountId != 0L
        ConnectorType.NEXTCLOUD_CALENDAR -> false
        ConnectorType.PROJECT_OVERVIEW -> OverviewClient.allowed(overview.url) && overview.token.isNotBlank()
    }

    var pending by remember { mutableStateOf<Triple<ConnectorEntity, ConnectorEntity, List<TargetStep>>?>(null) }

    suspend fun finishTMetric(old: ConnectorEntity, next: ConnectorEntity, confirmed: List<TargetStep>) {
        repo.applyTargetChange(listOf(next), confirmed)
        // Geänderte Zuordnungen auch auf vorhandene Einträge anwenden. An- und Abgewählte sind schon erledigt.
        val before = PayloadJson.decodeFromString(TMetricConfig.serializer(), old.configJson)
        val after = PayloadJson.decodeFromString(TMetricConfig.serializer(), next.configJson)
        val changed = after.changedProjects(before).filter { Targets.includesProject(old, it) == Targets.includesProject(next, it) }
        val n = repo.resendProjects(next.id, changed.toSet(), System.currentTimeMillis() - 30L * 24 * 3600 * 1000)
        if (n > 0) container.appScope.launch { snackbar.showSnackbar(trPlural(R.plurals.tm_resync_entries, n)) }
        onDone()
    }
    pending?.let { (old, next, steps) ->
        TargetChangeDialogs(steps, onCancel = { pending = null }) { confirmed ->
            pending = null
            scope.launch { finishTMetric(old, next, confirmed) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(type.labelRes)) },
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
            Text(stringResource(type.descriptionRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.common_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.conn_active), Modifier.weight(1f))
                Switch(enabled, { enabled = it })
            }

            if (type != ConnectorType.TMETRIC && type != ConnectorType.PROJECT_OVERVIEW) {
            Text(stringResource(R.string.conn_events_hint), style = MaterialTheme.typography.bodyMedium)
            val selected = events.split(',').filter { it.isNotBlank() }.toSet()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EventType.entries.filter { it != EventType.TEST }.forEach { t ->
                    FilterChip(
                        selected = t.wire in selected,
                        onClick = {
                            events = (if (t.wire in selected) selected - t.wire else selected + t.wire).joinToString(",")
                        },
                        label = { Text(stringResource(t.labelRes)) },
                    )
                }
            }
            }

            when (type) {
                ConnectorType.WEBHOOK -> {
                    Text(stringResource(R.string.conn_apply_preset), style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        presets.forEach { p ->
                            AssistChip(onClick = {
                                if (p.urlHint != null && url.isBlank()) url = p.urlHint
                                contentType = p.contentType
                                body = p.body
                                if (method == "GET") method = "POST"
                            }, label = { Text(stringResource(p.label)) })
                        }
                    }
                    OutlinedTextField(url, { url = it }, label = { Text("URL") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        supportingText = {
                            val hint = app.tikr.integration.UrlSafety.cleartextHint(url)
                            if (hint != null) Text(hint, color = MaterialTheme.colorScheme.error)
                            else Text(stringResource(R.string.conn_url_placeholder_hint))
                        },
                        modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SimpleDropdown(stringResource(R.string.conn_method), listOf("POST", "PUT", "PATCH", "GET"), method, { it }, { method = it },
                            Modifier.weight(1f))
                        OutlinedTextField(contentType, { contentType = it }, label = { Text("Content-Type") },
                            singleLine = true, modifier = Modifier.weight(2f))
                    }
                    val secretTransform = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation()
                    OutlinedTextField(bearer, { bearer = it }, label = { Text(stringResource(R.string.conn_bearer)) }, singleLine = true,
                        visualTransformation = secretTransform, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(hmac, { hmac = it }, label = { Text(stringResource(R.string.conn_hmac)) }, singleLine = true,
                        visualTransformation = secretTransform,
                        supportingText = { Text(stringResource(R.string.conn_hmac_hint)) },
                        modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.conn_show_secrets), Modifier.weight(1f))
                        Switch(showSecrets, { showSecrets = it })
                    }
                    OutlinedTextField(headers, { headers = it }, label = { Text(stringResource(R.string.conn_headers)) },
                        minLines = 2, textStyle = TextStyle(fontFamily = FontFamily.Monospace),
                        supportingText = { Text(stringResource(R.string.conn_headers_hint)) },
                        modifier = Modifier.fillMaxWidth())
                    if (method != "GET") {
                        OutlinedTextField(body, { body = it }, label = { Text(stringResource(R.string.conn_body)) },
                            minLines = 4, textStyle = TextStyle(fontFamily = FontFamily.Monospace),
                            supportingText = {
                                Text(stringResource(R.string.conn_body_hint))
                            },
                            modifier = Modifier.fillMaxWidth())
                    }
                }
                ConnectorType.BROADCAST -> {
                    OutlinedTextField(action, { action = it }, label = { Text(stringResource(R.string.conn_intent_action)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(targetPackage, { targetPackage = it }, label = { Text(stringResource(R.string.conn_target_package)) },
                        singleLine = true,
                        supportingText = { Text(stringResource(R.string.conn_target_package_hint)) },
                        modifier = Modifier.fillMaxWidth())
                    Text(
                        stringResource(R.string.conn_broadcast_extras),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                    )
                }
                ConnectorType.TMETRIC -> TMetricSection(
                    config = tmetric,
                    onChange = { tmetricJson = PayloadJson.encodeToString(TMetricConfig.serializer(), it) },
                    connectorId = if (isNew) null else id,
                )
                ConnectorType.NEXTCLOUD_CALENDAR -> Unit
                ConnectorType.PROJECT_OVERVIEW -> {
                    // Nextcloud-Benutzername als Vorschlag für die Person.
                    val nextcloudUser = container.nextcloudStore.current.account?.loginName
                    LaunchedEffect(loaded) {
                        if (isNew && overview.person.isBlank() && !nextcloudUser.isNullOrBlank()) {
                            overviewJson = PayloadJson.encodeToString(OverviewConfig.serializer(), overview.copy(person = nextcloudUser))
                        }
                    }
                    OverviewSection(overview) { overviewJson = PayloadJson.encodeToString(OverviewConfig.serializer(), it) }
                }
            }

            testResult?.let {
                Text(it, color = if (it.startsWith("OK")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            }
            if (!isNew && type != ConnectorType.PROJECT_OVERVIEW) ConnectionProjectDefaults(id)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = valid && !testing,
                    onClick = {
                        testing = true
                        testResult = null
                        scope.launch {
                            val connector = ConnectorFactory.create(context, build())
                            val result = connector?.deliver(repo.buildTestEvent())
                            testResult = when (result) {
                                DeliveryResult.Success -> tr(R.string.conn_test_ok)
                                is DeliveryResult.Retry -> tr(R.string.conn_test_retry, result.message)
                                is DeliveryResult.Fatal -> tr(R.string.conn_test_fatal, result.message)
                                null -> tr(R.string.conn_test_unknown)
                            }
                            testing = false
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(if (testing) R.string.conn_sending else R.string.conn_send_test)) }
                Button(
                    enabled = valid && loaded,
                    onClick = {
                        scope.launch {
                            val built = build()
                            val old = repo.getConnector(built.id)
                            if (type == ConnectorType.TMETRIC && old != null) {
                                val next = Targets.reconcile(old, built.copy(projectRules = old.projectRules))
                                val steps = repo.planTargetChange(old, next)
                                if (steps.isEmpty()) finishTMetric(old, next, emptyList()) else pending = Triple(old, next, steps)
                                return@launch
                            }
                            repo.saveConnector(built)
                            // Wartende Einträge (z. B. fehlende Person) gleich noch einmal versuchen.
                            if (type == ConnectorType.PROJECT_OVERVIEW) repo.retryWaiting(built.id)
                            onDone()
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.common_save)) }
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

/** TMetric braucht nur abgeschlossene Einträge (laufende Timer werden ohnehin übersprungen). */
