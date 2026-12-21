package app.tikr.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import app.tikr.i18n.tr
import app.tikr.i18n.trPlural
import app.tikr.integration.ConnectorFactory
import app.tikr.nextcloud.NcCalendar
import app.tikr.nextcloud.NextcloudAccount
import app.tikr.nextcloud.NextcloudLoginFlow
import app.tikr.nextcloud.NextcloudScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NextcloudScreen(onBack: () -> Unit, onOpenSuggestions: () -> Unit = {}, onOpenRules: () -> Unit = {}) {
    val container = LocalContainer.current
    val service = container.nextcloud
    val store = container.nextcloudStore
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    val nc by store.settings.collectAsStateWithLifecycle()
    val stats by container.repository.observeDeliveryStats().collectAsStateWithLifecycle(emptyList())
    val calendarStats = stats.firstOrNull { it.connectorId == app.tikr.nextcloud.CalendarConnector.ID }

    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun run(label: String, block: suspend () -> String?) {
        busy = label
        error = null
        scope.launch {
            try {
                block()?.let { snackbar.showSnackbar(it) }
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                busy = null
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Nextcloud") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) } },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val account = nc.account
            if (account == null) {
                LoginCard(onConnected = { acc ->
                    run(tr(R.string.nc_checking_login)) {
                        val full = service.connect(acc)
                        tr(R.string.nc_connected_as, full.displayName.ifBlank { full.userId })
                    }
                }, onError = { error = it })
            } else {
                AccountCard(account, onDisconnect = {
                    run(tr(R.string.nc_disconnecting)) { service.disconnect(); tr(R.string.nc_disconnected) }
                })

                // ------------------------------------------------------ Kalender
                FeatureCard(
                    icon = { Icon(Icons.Default.DateRange, null, tint = MaterialTheme.colorScheme.primary) },
                    title = stringResource(R.string.nc_calendar_write_title),
                    subtitle = if (nc.calendarHref != null) stringResource(R.string.nc_calendar_write_on, nc.calendarName)
                    else stringResource(R.string.nc_off),
                ) {
                    CalendarPicker(
                        selectedHref = nc.calendarHref,
                        load = { service.client().listCalendars() },
                        onSelect = { cal ->
                            run(tr(R.string.nc_calendar_setting_up)) {
                                service.selectCalendar(cal?.href, cal?.name ?: "")
                                if (cal == null) tr(R.string.nc_calendar_write_off) else tr(R.string.nc_calendar_new_entries_to, cal.name)
                            }
                        },
                        onCreate = {
                            run(tr(R.string.nc_calendar_creating)) {
                                val cal = service.createAndSelectCalendar()
                                tr(R.string.nc_calendar_created, cal.name)
                            }
                        },
                        onError = { error = it },
                    )
                    if (nc.calendarHref != null) {
                        calendarStats?.let { s ->
                            val parts = listOfNotNull(
                                stringResource(R.string.nc_stats_done, s.done),
                                if (s.pending > 0) stringResource(R.string.nc_stats_pending, s.pending) else null,
                                if (s.failed > 0) stringResource(R.string.nc_stats_failed, s.failed) else null,
                            )
                            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline)
                            if (s.failed > 0 && s.lastError != null) {
                                Text(s.lastError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                // ------------------------------------------------------ Termine als Arbeitszeit
                FeatureCard(
                    icon = { Icon(Icons.Default.EventAvailable, null, tint = MaterialTheme.colorScheme.primary) },
                    title = stringResource(R.string.nc_import_title),
                    subtitle = if (nc.importCalendars.isEmpty()) stringResource(R.string.nc_off)
                    else stringResource(
                        R.string.nc_import_suggestions_from,
                        nc.importCalendars.joinToString { tr(R.string.nc_quoted, it.name) },
                    ),
                ) {
                    Text(
                        stringResource(R.string.nc_import_explain),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                    )
                    ImportCalendarPicker(
                        selected = nc.importCalendars,
                        load = { service.client().listCalendars() },
                        onChange = { list ->
                            store.update { it.copy(importCalendars = list) }
                            if (list.isNotEmpty()) app.tikr.nextcloud.CalendarImportScheduler.now(context)
                        },
                        onError = { error = it },
                    )
                    if (nc.importCalendars.isNotEmpty()) {
                        SimpleDropdown(
                            label = stringResource(R.string.nc_import_background),
                            options = app.tikr.nextcloud.CalendarImportScheduler.INTERVALS,
                            selected = nc.importIntervalMinutes,
                            optionLabel = { app.tikr.nextcloud.CalendarImportScheduler.label(it) },
                            onSelect = { m -> store.update { it.copy(importIntervalMinutes = m) } },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            stringResource(R.string.nc_import_also_on_open),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        )
                        Text(
                            stringResource(R.string.nc_import_skipped_explain),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        )
                        if (nc.importLastRunAt > 0) {
                            val time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Fmt.locale).format(Date(nc.importLastRunAt))
                            Text(
                                stringResource(R.string.nc_last_run, time, nc.importMessage),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (nc.importFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onOpenSuggestions) { Text(stringResource(R.string.nc_suggestions)) }
                            OutlinedButton(onClick = onOpenRules) { Text(stringResource(R.string.nc_assignment_rules)) }
                        }
                    }
                }

                // ------------------------------------------------------ Dateien
                FeatureCard(
                    icon = { Icon(Icons.Default.Cloud, null, tint = MaterialTheme.colorScheme.primary) },
                    title = stringResource(R.string.nc_files_title),
                    subtitle = stringResource(R.string.nc_files_folder, nc.folder),
                ) {
                    SwitchRow(
                        stringResource(R.string.nc_reports_switch),
                        stringResource(R.string.nc_reports_switch_desc),
                        nc.uploadReports,
                    ) { on -> store.update { it.copy(uploadReports = on) }; if (on) NextcloudScheduler.soon(context) }
                    SwitchRow(
                        stringResource(R.string.nc_sync_switch),
                        stringResource(R.string.nc_sync_switch_desc, nc.folder),
                        nc.syncData,
                    ) { on -> store.update { it.copy(syncData = on) }; if (on) NextcloudScheduler.soon(context) }

                    if (nc.lastRunAt > 0) {
                        val time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Fmt.locale).format(Date(nc.lastRunAt))
                        Text(
                            stringResource(R.string.nc_last_run, time, nc.lastMessage),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (nc.lastFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                        )
                    }
                    Button(
                        enabled = busy == null && (nc.uploadReports || nc.syncData),
                        onClick = {
                            run(tr(R.string.nc_syncing)) {
                                service.runScheduled().getOrThrow().ifBlank { null }
                            }
                        },
                    ) {
                        Icon(Icons.Default.Refresh, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.nc_sync_now))
                    }
                }

                // ------------------------------------------------------ Erweitert
                AdvancedSection {
                        var folder by rememberSaveable(nc.folder) { mutableStateOf(nc.folder) }
                        OutlinedTextField(
                            folder, { folder = it },
                            label = { Text(stringResource(R.string.nc_folder)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            trailingIcon = {
                                if (folder.trim('/', ' ') != nc.folder && folder.isNotBlank()) {
                                    TextButton(onClick = { store.update { it.copy(folder = folder.trim('/', ' ')) } }) { Text(stringResource(R.string.common_apply)) }
                                }
                            },
                        )
                    Text(
                        stringResource(R.string.nc_folder_explain),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                    )
                    if (nc.importCalendars.isNotEmpty()) {
                            var exclude by rememberSaveable(nc.importExclude) { mutableStateOf(nc.importExclude) }
                            OutlinedTextField(
                                exclude, { exclude = it },
                                label = { Text(stringResource(R.string.nc_exclude_label)) },
                                supportingText = { Text(stringResource(R.string.nc_exclude_hint)) },
                                singleLine = true, modifier = Modifier.fillMaxWidth(),
                                trailingIcon = {
                                    if (exclude != nc.importExclude) {
                                        TextButton(onClick = { store.update { it.copy(importExclude = exclude) } }) { Text(stringResource(R.string.common_apply)) }
                                    }
                                },
                            )
                            SimpleDropdown(
                                label = stringResource(R.string.nc_time_range),
                                options = listOf(7, 14, 30, 60),
                                selected = nc.importDays,
                                optionLabel = { trPlural(R.plurals.nc_last_days, it) },
                                onSelect = { d -> store.update { it.copy(importDays = d) } },
                                modifier = Modifier.fillMaxWidth(),
                            )
                    }
                    if (nc.calendarHref != null) {
                        OutlinedButton(
                            enabled = busy == null,
                            onClick = {
                                run(tr(R.string.nc_pushing)) {
                                    val n = service.pushAllToCalendar { i, total -> busy = tr(R.string.nc_pushing_progress, i, total) }
                                    trPlural(R.plurals.nc_entries_in_calendar, n)
                                }
                            },
                        ) { Text(stringResource(R.string.nc_push_all)) }
                        Text(
                            stringResource(R.string.nc_push_all_explain, nc.calendarName),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }

            busy?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(it)
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Text(
                stringResource(R.string.nc_app_password_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun LoginCard(onConnected: (NextcloudAccount) -> Unit, onError: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var server by rememberSaveable { mutableStateOf("") }
    var waiting by remember { mutableStateOf<NextcloudLoginFlow.Started?>(null) }
    var manual by rememberSaveable { mutableStateOf(false) }
    var user by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val flow = remember { NextcloudLoginFlow(ConnectorFactory.sharedHttpClient) }

    // Während der Nutzer im Browser bestätigt: alle 2 s nachfragen, höchstens 20 Minuten.
    LaunchedEffect(waiting) {
        val started = waiting ?: return@LaunchedEffect
        repeat(600) {
            delay(2000)
            val acc = runCatching { flow.poll(started) }.getOrElse { e -> onError(e.message ?: tr(R.string.common_error)); waiting = null; return@LaunchedEffect }
            if (acc != null) {
                waiting = null
                onConnected(acc)
                return@LaunchedEffect
            }
        }
        waiting = null
        onError(tr(R.string.nc_login_timeout))
    }

    Card(
        border = hcBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.nc_connect_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.nc_connect_explain),
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedTextField(
                server, { server = it },
                label = { Text(stringResource(R.string.nc_server_address)) },
                placeholder = { Text("cloud.example.de") },
                supportingText = app.tikr.integration.UrlSafety.cleartextHint(server)?.let { hint ->
                    { Text(hint, color = MaterialTheme.colorScheme.error) }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            if (waiting != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.nc_confirm_in_browser), Modifier.weight(1f))
                    TextButton(onClick = { waiting = null }) { Text(stringResource(R.string.common_cancel)) }
                }
            } else if (!manual) {
                Button(
                    enabled = server.isNotBlank(),
                    onClick = {
                        scope.launch {
                            runCatching { flow.start(server) }
                                .onSuccess {
                                    waiting = it
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it.loginUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }.onFailure { onError(tr(R.string.nc_no_browser)) }
                                }
                                .onFailure { onError(it.message ?: tr(R.string.nc_server_unreachable)) }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.nc_sign_in_browser)) }
                TextButton(onClick = { manual = true }) { Text(stringResource(R.string.nc_enter_app_password)) }
            } else {
                OutlinedTextField(user, { user = it }, label = { Text(stringResource(R.string.nc_username)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    password, { password = it }, label = { Text(stringResource(R.string.nc_app_password)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    supportingText = { Text(stringResource(R.string.nc_app_password_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = server.isNotBlank() && user.isNotBlank() && password.isNotBlank(),
                        onClick = {
                            runCatching { NextcloudAccount(app.tikr.nextcloud.NextcloudClient.normalizeServer(server), user.trim(), password.trim()) }
                                .onSuccess(onConnected).onFailure { onError(tr(R.string.nc_invalid_server)) }
                        },
                    ) { Text(stringResource(R.string.nc_connect)) }
                    TextButton(onClick = { manual = false }) { Text(stringResource(R.string.common_back)) }
                }
            }
        }
    }
}

@Composable
private fun AccountCard(account: NextcloudAccount, onDisconnect: () -> Unit) {
    Card(
        border = hcBorderStroke(),
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(account.displayName.ifBlank { account.userId }, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                Text(account.server.removePrefix("https://"), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onDisconnect) { Text(stringResource(R.string.nc_disconnect)) }
        }
    }
}

@Composable
private fun FeatureCard(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Card(Modifier.fillMaxWidth(), border = hcBorderStroke()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                }
            }
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onChange)
    }
}

@Composable
private fun CalendarPicker(
    selectedHref: String?,
    load: suspend () -> List<NcCalendar>,
    onSelect: (NcCalendar?) -> Unit,
    onCreate: () -> Unit,
    onError: (String) -> Unit,
) {
    var calendars by remember { mutableStateOf<List<NcCalendar>?>(null) }
    LaunchedEffect(selectedHref) {
        calendars = runCatching { load() }.getOrElse { onError(it.message ?: tr(R.string.nc_calendars_unavailable)); emptyList() }
    }
    val list = calendars
    if (list == null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.nc_calendars_loading), style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    CalendarOption(stringResource(R.string.nc_calendar_none), null, selectedHref == null) { onSelect(null) }
    list.filter { it.writable }.forEach { cal ->
        CalendarOption(cal.name, cal.color, cal.href == selectedHref) { onSelect(cal) }
    }
    val defaultName = stringResource(R.string.nc_default_calendar_name)
    // Eigene Kalender erkennt die App auch am Pfad, damit ein Sprachwechsel keinen zweiten anbietet.
    if (list.none { it.name == defaultName || it.href.trimEnd('/').substringAfterLast('/').startsWith("zeiterfassung") }) {
        HorizontalDivider()
        TextButton(onClick = onCreate) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.nc_calendar_create, defaultName))
        }
    }
}

@Composable
private fun ImportCalendarPicker(
    selected: List<app.tikr.nextcloud.ImportCalendar>,
    load: suspend () -> List<NcCalendar>,
    onChange: (List<app.tikr.nextcloud.ImportCalendar>) -> Unit,
    onError: (String) -> Unit,
) {
    var calendars by remember { mutableStateOf<List<NcCalendar>?>(null) }
    LaunchedEffect(Unit) {
        calendars = runCatching { load() }.getOrElse { onError(it.message ?: tr(R.string.nc_calendars_unavailable)); emptyList() }

    }
    val list = calendars ?: return
    // Auch der Kalender, in den die App schreibt, ist wählbar: ihre eigenen Termine erkennt sie an der UID.
    list.forEach { cal ->
        val checked = selected.any { it.href == cal.href }
        Row(
            Modifier.fillMaxWidth().clickable {
                onChange(if (checked) selected.filter { it.href != cal.href } else selected + app.tikr.nextcloud.ImportCalendar(cal.href, cal.name))
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked, null)
            if (cal.color != null) {
                val c = runCatching { Color(android.graphics.Color.parseColor(cal.color.take(7))) }.getOrDefault(Color.Gray)
                Box(Modifier.size(12.dp).background(c, CircleShape))
                Spacer(Modifier.width(8.dp))
            }
            Text(cal.name)
        }
    }
}

@Composable
private fun CalendarOption(name: String, color: String?, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick)
        if (color != null) {
            val c = runCatching { Color(android.graphics.Color.parseColor(color.take(7))) }.getOrDefault(Color.Gray)
            Box(Modifier.size(12.dp).background(c, CircleShape))
            Spacer(Modifier.width(8.dp))
        }
        Text(name)
    }
}
