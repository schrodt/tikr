@file:OptIn(ExperimentalMaterial3Api::class)

package app.tikr.ui

import androidx.compose.ui.text.style.TextAlign
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tikr.AppContainer
import app.tikr.R
import app.tikr.data.db.ProjectWithClient
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

val LocalContainer = compositionLocalOf<AppContainer> { error("AppContainer fehlt") }

// ------------------------------------------------------------------ Thema


/** Farbauswahl für Projekte. */
val ProjectColors = listOf(
    0xFF1F5F8B, 0xFF2E7D32, 0xFFC62828, 0xFFEF6C00, 0xFF6A1B9A,
    0xFF00838F, 0xFFAD1457, 0xFF5D4037, 0xFF455A64, 0xFF9E9D24,
)

/**
 * Projektfarben, die auch bei Farbsehschwächen unterscheidbar bleiben (Okabe-Ito, Gelb und Schwarz
 * für Punkte auf hellem und dunklem Grund angepasst).
 */
val SafeProjectColors = listOf(
    0xFF0072B2, 0xFFE69F00, 0xFF009E73, 0xFFD55E00, 0xFFCC79A7,
    0xFF56B4E9, 0xFFB8A400, 0xFF6E6E6E,
)

/** Projektfarben passend zur Einstellung für Farbsehschwächen. */
fun projectColorsFor(v: app.tikr.data.ColorVision): List<Long> =
    if (v == app.tikr.data.ColorVision.STANDARD) ProjectColors else SafeProjectColors

/** Projektfarben passend zur Einstellung für Farbsehschwächen (für Oberflächen). */
@Composable
fun projectColors(): List<Long> =
    projectColorsFor(LocalContainer.current.settings.settings.collectAsStateWithLifecycle().value.colorVision)

// ------------------------------------------------------------------ Formatierung

object Fmt {
    private data class Formats(
        val locale: Locale,
        val time: DateTimeFormatter,
        val day: DateTimeFormatter,
        val shortDay: DateTimeFormatter,
        val date: DateTimeFormatter,
        val month: DateTimeFormatter,
        val dayMonth: DateTimeFormatter,
        val weekdayLong: DateTimeFormatter,
    )

    @Volatile private var cached: Formats? = null

    /** Formate passend zur App-Sprache; Muster nach den Gepflogenheiten der Sprache (z. B. 14.12.2026 / 12/14/2026). */
    private val f: Formats
        get() {
            val locale = runCatching { app.tikr.i18n.Lang.locale() }.getOrDefault(Locale.getDefault())
            cached?.let { if (it.locale == locale) return it }
            fun best(skeleton: String) =
                DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton), locale)
            return Formats(
                locale = locale,
                time = DateTimeFormatter.ofPattern("HH:mm", locale),
                day = best("EEEddMMyyyy"),
                shortDay = best("EEEddMM"),
                date = best("ddMMyyyy"),
                month = best("MMMMyyyy"),
                dayMonth = best("EEEdMMM"),
                weekdayLong = best("EEEEdMMMM"),
            ).also { cached = it }
        }

    val locale: Locale get() = f.locale

    fun time(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(ms).atZone(zone).format(f.time)

    fun day(d: LocalDate): String = d.format(f.day)
    fun shortDay(d: LocalDate): String = d.format(f.shortDay)
    fun date(d: LocalDate): String = d.format(f.date)
    fun month(d: LocalDate): String = d.format(f.month).replaceFirstChar { it.uppercase(f.locale) }
    /** z. B. „Mo., 14. Dez.“ */
    fun dayMonth(d: LocalDate): String = d.format(f.dayMonth)
    /** z. B. „Montag, 14. Dezember“ */
    fun weekdayLong(d: LocalDate): String = d.format(f.weekdayLong)
    /** Wochentag kurz, z. B. „Mo“ */
    fun weekdayShort(d: java.time.DayOfWeek): String =
        d.getDisplayName(java.time.format.TextStyle.SHORT, f.locale).removeSuffix(".")

    /** 7:05 h bzw. als Dezimalstunden 7,08 h, je nach Einstellung. */
    fun duration(seconds: Long): String = app.tikr.domain.DurationStyle.format(seconds, f.locale) + " h"

    /**
     * Dauer zum Vorlesen (TalkBack), z. B. „7 Stunden 5 Minuten“ statt „7:05 h“. Vorzeichen bleibt beim
     * Aufrufer (z. B. Saldo plus/minus).
     */
    fun spoken(seconds: Long): String {
        val s = abs(seconds)
        val h = (s / 3600).toInt()
        val m = ((s % 3600) / 60).toInt()
        val hours = if (h > 0) app.tikr.i18n.trPlural(app.tikr.R.plurals.a11y_hours, h, h) else null
        val minutes = if (m > 0 || h == 0) app.tikr.i18n.trPlural(app.tikr.R.plurals.a11y_minutes, m, m) else null
        return listOfNotNull(hours, minutes).joinToString(" ")
    }

    /** 01:02:03 für den laufenden Timer. */
    fun clock(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        return "%02d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60)
    }

    fun money(v: Double): String = String.format(f.locale, "%,.2f €", v)

    fun decimal(v: Double): String = String.format(f.locale, "%.2f", v)
}

fun LocalDate.toEpochMsAtUtc(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
fun Long.utcMsToLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

// ------------------------------------------------------------------ Bausteine

@Composable
fun ColorDot(color: Long?, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(12.dp)
            .background(color?.let { Color(it) } ?: MaterialTheme.colorScheme.outlineVariant, CircleShape),
    )
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(top = 16.dp, bottom = 8.dp).heading(),
    )
}

@Composable
fun PeriodNavigator(label: String, onPrev: () -> Unit, onNext: () -> Unit, onLabelClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(onClick = onPrev) { Icon(Icons.Default.ChevronLeft, stringResource(R.string.common_back)) }
        // Die Beschriftung nimmt nur den Rest ein, damit „weiter“ auch bei großer Schrift sichtbar bleibt.
        TextButton(onClick = { onLabelClick?.invoke() }, enabled = onLabelClick != null, modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        }
        IconButton(onClick = onNext) { Icon(Icons.Default.ChevronRight, stringResource(R.string.ui_next)) }
    }
}

@Composable
fun ProjectDropdown(
    projects: List<ProjectWithClient>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.common_project),
) {
    var expanded by remember { mutableStateOf(false) }
    val noProject = stringResource(R.string.common_no_project)
    val active = projects.filter { !it.project.archived || it.project.id == selectedId }
    val selected = projects.firstOrNull { it.project.id == selectedId }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = selected?.let { projectLabel(it) } ?: noProject,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            leadingIcon = { ColorDot(selected?.project?.color) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(noProject) },
                leadingIcon = { ColorDot(null) },
                onClick = { onSelect(null); expanded = false },
            )
            active.forEach { p ->
                DropdownMenuItem(
                    text = { Text(projectLabel(p)) },
                    leadingIcon = { ColorDot(p.project.color) },
                    onClick = { onSelect(p.project.id); expanded = false },
                )
            }
        }
    }
}

fun projectLabel(p: ProjectWithClient) = p.client?.let { "${p.project.name} · ${it.name}" } ?: p.project.name

@Composable
fun <T> SimpleDropdown(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = optionLabel(selected),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { o ->
                DropdownMenuItem(text = { Text(optionLabel(o)) }, onClick = { onSelect(o); expanded = false })
            }
        }
    }
}

@Composable
fun DatePickerDialogField(initial: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.toEpochMsAtUtc())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(it.utcMsToLocalDate()) }
                onDismiss()
            }) { Text(stringResource(R.string.common_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    ) { DatePicker(state = state) }
}

@Composable
fun TimePickerDialogField(initial: LocalTime, title: String, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)); onDismiss() }) { Text(stringResource(R.string.common_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

/** Eingeklappter Bereich „Erweitert“ für selten gebrauchte Einstellungen. */
@Composable
fun AdvancedSection(
    title: String = stringResource(R.string.common_advanced),
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Icon(
                if (open) androidx.compose.material.icons.Icons.Default.ExpandLess
                else androidx.compose.material.icons.Icons.Default.ExpandMore,
                stringResource(if (open) R.string.ui_collapse else R.string.ui_expand),
            )
        }
        if (open) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

/** Markiert einen Text als Überschrift, damit TalkBack-Nutzer von Abschnitt zu Abschnitt springen können. */
fun Modifier.heading(): Modifier = semantics { heading() }

/** Liest eine Dauer als Wörter vor („1 Stunde 5 Minuten“) statt „1:05 h“. */
fun Modifier.spokenDuration(seconds: Long): Modifier = semantics { contentDescription = Fmt.spoken(seconds) }

/**
 * Fasst eine Zeile für TalkBack zu einem Satz zusammen: Die Kinder werden zu einem Element verbunden, TalkBack
 * liest [description] statt der einzelnen Texte. Die sichtbaren Texte bleiben für Tests und Suche erhalten.
 * Ist [onClick] gesetzt, bleibt die Zeile als Knopf mit Aktionsbeschreibung [onClickLabel] bedienbar.
 * Symbole innerhalb sollten keine eigene Beschreibung haben, sonst wird sie angehängt.
 */
fun Modifier.readAs(description: String, onClickLabel: String? = null, onClick: (() -> Unit)? = null): Modifier =
    semantics(mergeDescendants = true) {
        contentDescription = description
        if (onClick != null) {
            role = Role.Button
            onClick(label = onClickLabel) { onClick(); true }
        }
    }
