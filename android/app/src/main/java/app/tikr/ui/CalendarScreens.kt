@file:OptIn(ExperimentalMaterial3Api::class)

package app.tikr.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tikr.R
import app.tikr.calendars.CalDav
import app.tikr.calendars.CalDavAccount
import app.tikr.calendars.DeviceCalendar
import app.tikr.calendars.DeviceCalendarRef
import app.tikr.calendars.DeviceCalendars
import app.tikr.i18n.trPlural
import app.tikr.integration.ConnectorFactory
import app.tikr.nextcloud.CalendarImportScheduler
import app.tikr.nextcloud.ImportCalendar
import app.tikr.nextcloud.NextcloudException
import app.tikr.nextcloud.NcCalendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.UUID

/** Routen, die die Kalender-Seite über `onEditConnector` öffnet. */
const val ROUTE_SUGGESTIONS = "suggestions"
const val ROUTE_RULES = "rules"
fun caldavRoute(id: String?) = "caldav/${id ?: "new"}"

/** Wie viele Kalender insgesamt für Vorschläge gewählt sind (alle Quellen). */
@Composable
fun calendarSummary(): Pair<String, Boolean> {
    val container = LocalContainer.current
    val nc by container.nextcloudStore.settings.collectAsStateWithLifecycle()
    val more by container.calendarSources.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val n = (if (nc.connected) nc.importCalendars.size else 0) +
        (if (DeviceCalendars.hasPermission(context)) more.device.size else 0) +
        more.caldav.sumOf { it.calendars.size }
    val text = if (n == 0) stringResource(R.string.cal_summary_none) else pluralStringResource(R.plurals.cal_summary_calendars, n, n)
    return text to (n > 0 && nc.importFailed)
}

/** Inhalt der Unterseite „Kalender“: Nextcloud-Kalender, Gerätekalender, CalDAV-Konten, gemeinsame Einstellungen. */
@Composable
fun CalendarSourcesSection(onOpenNextcloud: () -> Unit, onOpen: (String) -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val ncStore = container.nextcloudStore
    val nc by ncStore.settings.collectAsStateWithLifecycle()
    val sources = container.calendarSources
    val more by sources.settings.collectAsStateWithLifecycle()
    var permission by remember { mutableStateOf(DeviceCalendars.hasPermission(context)) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var device by remember { mutableStateOf<List<DeviceCalendar>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permission = granted
        denied = !granted
    }
    LaunchedEffect(permission) {
        if (permission) device = withContext(Dispatchers.IO) { runCatching { DeviceCalendars.list(context.contentResolver) }.getOrDefault(emptyList()) }
    }

    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.cal_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)

    // ---------------------------------------------------------------- Nextcloud
    // Nextcloud-Kalender werden nur hier gewählt (gleiche Einstellung wie bisher: importCalendars).
    var ncCalendars by remember { mutableStateOf<List<NcCalendar>?>(null) }
    var ncError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(nc.account) {
        ncCalendars = null; ncError = null
        if (nc.connected) runCatching { container.nextcloud.client().listCalendars() }
            .onSuccess { ncCalendars = it }
            .onFailure { ncError = resources.getString(R.string.nc_calendars_unavailable) }
    }
    SectionHeader("Nextcloud")
    if (!nc.connected) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onOpenNextcloud).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Cloud, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.cal_nextcloud_connect), style = MaterialTheme.typography.bodyMedium)
        }
    } else {
        ncError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        // Solange die Liste lädt oder nicht abrufbar ist, die bisherige Auswahl zeigen.
        val shown = ncCalendars ?: nc.importCalendars.map { NcCalendar(it.href, it.name, null, false) }
        if (ncCalendars == null && ncError == null) CircularProgressIndicator(Modifier.padding(8.dp).size(20.dp), strokeWidth = 2.dp)
        shown.forEach { cal ->
            val checked = nc.importCalendars.any { it.href == cal.href }
            Row(
                Modifier.fillMaxWidth().clickable {
                    ncStore.update { st ->
                        st.copy(importCalendars = if (checked) st.importCalendars.filter { it.href != cal.href } else st.importCalendars + ImportCalendar(cal.href, cal.name))
                    }
                    if (!checked) CalendarImportScheduler.now(context)
                }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked, null)
                val c = cal.color?.let { col -> runCatching { Color(android.graphics.Color.parseColor(col.take(7))) }.getOrNull() }
                Box(Modifier.size(12.dp).background(c ?: Color.Transparent, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(cal.name, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }

    // ---------------------------------------------------------------- Gerätekalender
    SectionHeader(stringResource(R.string.cal_device_title))
    Text(stringResource(R.string.cal_device_explain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
    if (!permission) {
        if (denied) {
            Text(stringResource(R.string.cal_device_denied), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        OutlinedButton(onClick = { launcher.launch(Manifest.permission.READ_CALENDAR) }, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.cal_device_allow))
        }
    } else {
        val list = device
        when {
            list == null -> CircularProgressIndicator(Modifier.padding(8.dp).size(20.dp), strokeWidth = 2.dp)
            list.isEmpty() -> Text(stringResource(R.string.cal_device_none), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
            else -> list.forEach { cal ->
                // Derselbe Kalender wie in Nextcloud (z. B. über DAVx⁵): wird dort gewählt und abgerufen.
                val viaNc = nc.connected && (ncCalendars ?: nc.importCalendars.map { NcCalendar(it.href, it.name, null, false) })
                    .any { DeviceCalendars.sameCalendar(cal, nc.account?.server, it.href) }
                val checked = !viaNc && more.device.any { it.id == cal.id }
                Row(
                    Modifier.fillMaxWidth().alpha(if (viaNc) 0.5f else 1f).clickable(enabled = !viaNc) {
                        sources.update { s ->
                            s.copy(device = if (checked) s.device.filter { it.id != cal.id } else s.device + DeviceCalendarRef(cal.id, cal.name, cal.account))
                        }
                        if (!checked) CalendarImportScheduler.now(context)
                    }.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked, null)
                    Box(Modifier.size(12.dp).background(cal.color?.let { Color(it) } ?: Color.Transparent, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(cal.name, style = MaterialTheme.typography.bodyLarge)
                        if (cal.account.isNotBlank() && cal.account != cal.name) {
                            Text(cal.account, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        }
                        if (viaNc) {
                            Text(stringResource(R.string.cal_device_via_nc), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- CalDAV-Konten
    SectionHeader(stringResource(R.string.cal_caldav_title))
    Text(stringResource(R.string.cal_caldav_explain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
    more.caldav.forEach { acc ->
        Column(Modifier.fillMaxWidth().clickable { onOpen(caldavRoute(acc.id)) }.padding(vertical = 10.dp)) {
            Text(acc.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (acc.calendars.isEmpty()) stringResource(R.string.cal_caldav_no_selection) else acc.calendars.joinToString { it.name },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )
        }
        HorizontalDivider()
    }
    TextButton(onClick = { onOpen(caldavRoute(null)) }) {
        Icon(Icons.Default.Add, null)
        Text(stringResource(R.string.cal_caldav_add), Modifier.padding(start = 4.dp))
    }

    // ---------------------------------------------------------------- Gemeinsame Einstellungen
    val any = (nc.connected && nc.importCalendars.isNotEmpty()) || (permission && more.device.isNotEmpty()) || more.caldav.any { it.calendars.isNotEmpty() }
    if (any) {
        SectionHeader(stringResource(R.string.cal_settings_title))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SimpleDropdown(
                label = stringResource(R.string.nc_time_range),
                options = listOf(7, 14, 30, 60),
                selected = nc.importDays,
                optionLabel = { trPlural(R.plurals.nc_last_days, it) },
                onSelect = { d -> ncStore.update { it.copy(importDays = d) } },
                modifier = Modifier.fillMaxWidth(),
            )
            var exclude by rememberSaveable(nc.importExclude) { mutableStateOf(nc.importExclude) }
            OutlinedTextField(
                exclude, { exclude = it },
                label = { Text(stringResource(R.string.nc_exclude_label)) },
                supportingText = { Text(stringResource(R.string.nc_exclude_hint)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    if (exclude != nc.importExclude) {
                        TextButton(onClick = { ncStore.update { it.copy(importExclude = exclude) } }) { Text(stringResource(R.string.common_apply)) }
                    }
                },
            )
            SimpleDropdown(
                label = stringResource(R.string.nc_import_background),
                options = CalendarImportScheduler.INTERVALS,
                selected = nc.importIntervalMinutes,
                optionLabel = { CalendarImportScheduler.label(it) },
                onSelect = { m -> ncStore.update { it.copy(importIntervalMinutes = m) } },
                modifier = Modifier.fillMaxWidth(),
            )
            if (nc.importLastRunAt > 0) {
                val time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Fmt.locale).format(Date(nc.importLastRunAt))
                Text(
                    stringResource(R.string.nc_last_run, time, nc.importMessage),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (nc.importFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { onOpen(ROUTE_SUGGESTIONS) }) { Text(stringResource(R.string.nc_suggestions)) }
                OutlinedButton(onClick = { onOpen(ROUTE_RULES) }) { Text(stringResource(R.string.nc_assignment_rules)) }
                IconButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch { container.calendarImport.fetchAndRecord(); busy = false }
                }) { Icon(Icons.Default.Refresh, stringResource(R.string.nc_fetch)) }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
}

/** Ein CalDAV-Konto einrichten: Adresse, Benutzer, Passwort, dann Kalender suchen und wählen. */
@Composable
fun CalDavAccountScreen(accountId: String?, onDone: () -> Unit) {
    val container = LocalContainer.current
    val store = container.calendarSources
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val existing = remember(accountId) { store.current.caldav.firstOrNull { it.id == accountId } }
    val defaultName = stringResource(R.string.cal_caldav_account)

    val id = rememberSaveable { existing?.id ?: UUID.randomUUID().toString() }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: defaultName) }
    var server by rememberSaveable { mutableStateOf(existing?.server.orEmpty()) }
    var user by rememberSaveable { mutableStateOf(existing?.user.orEmpty()) }
    var password by rememberSaveable { mutableStateOf(existing?.password.orEmpty()) }
    var showPassword by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(existing?.calendars.orEmpty()) }
    var found by remember { mutableStateOf<List<NcCalendar>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun load() {
        loading = true; error = null
        scope.launch {
            runCatching { CalDav(ConnectorFactory.sharedHttpClient, server, user.trim(), password).calendars() }
                .onSuccess { found = it; if (it.isEmpty()) error = resources.getString(R.string.cal_caldav_found_none) }
                .onFailure {
                    error = when (it) {
                        is NextcloudException -> if (it.code == 0) resources.getString(R.string.nc_server_unreachable) else it.message
                        is java.io.IOException -> resources.getString(R.string.nc_server_unreachable)
                        else -> null
                    } ?: it.javaClass.simpleName
                }
            loading = false
        }
    }
    LaunchedEffect(Unit) { if (existing != null && server.isNotBlank()) load() }

    val valid = server.isNotBlank() && user.isNotBlank() && password.isNotBlank()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.cal_caldav_account), Modifier.heading()) },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) } },
                actions = {
                    if (existing != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, stringResource(R.string.common_delete)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.cal_caldav_providers), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.common_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                server, { server = it; found = null },
                label = { Text(stringResource(R.string.cal_caldav_server)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                supportingText = { Text(stringResource(R.string.cal_caldav_server_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(user, { user = it; found = null }, label = { Text(stringResource(R.string.cal_caldav_user)) }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                password, { password = it; found = null },
                label = { Text(stringResource(R.string.cal_caldav_password)) }, singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.conn_show_secrets), Modifier.weight(1f))
                Switch(showPassword, { showPassword = it })
            }
            OutlinedButton(enabled = valid && !loading, onClick = { load() }) {
                Text(stringResource(if (loading) R.string.cal_caldav_loading else R.string.cal_caldav_load))
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            // Ohne (erfolgreiche) Suche die bisher gewählten Kalender zeigen, damit die Auswahl sichtbar bleibt.
            (found ?: selected.map { NcCalendar(it.href, it.name, null, false) }).forEach { cal ->
                val checked = selected.any { it.href == cal.href }
                Row(
                    Modifier.fillMaxWidth().clickable {
                        selected = if (checked) selected.filter { it.href != cal.href } else selected + ImportCalendar(cal.href, cal.name)
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked, null)
                    cal.color?.let { col ->
                        val c = runCatching { Color(android.graphics.Color.parseColor(col.take(7))) }.getOrNull()
                        if (c != null) { Box(Modifier.size(12.dp).background(c, CircleShape)); Spacer(Modifier.width(8.dp)) }
                    }
                    Text(cal.name)
                }
            }
            Button(
                enabled = valid,
                onClick = {
                    // Nur Kalender behalten, die es (noch) gibt, falls gesucht wurde.
                    val keep = found?.let { f -> selected.filter { s -> f.any { it.href == s.href } } } ?: selected
                    val account = CalDavAccount(id, name.trim().ifEmpty { defaultName }, server.trim(), user.trim(), password, keep)
                    store.update { s -> s.copy(caldav = s.caldav.filter { it.id != id } + account) }
                    if (keep.isNotEmpty()) CalendarImportScheduler.now(context)
                    onDone()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.common_save)) }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            stringResource(R.string.conn_delete_title),
            stringResource(R.string.conn_delete_text),
            stringResource(R.string.common_delete),
            onDismiss = { confirmDelete = false },
        ) {
            store.update { s -> s.copy(caldav = s.caldav.filter { it.id != id }) }
            onDone()
        }
    }
}
