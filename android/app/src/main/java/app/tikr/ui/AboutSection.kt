package app.tikr.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tikr.BuildConfig
import app.tikr.R

const val SPONSOR_URL = "https://github.com/sponsors/schrodt"
const val KOFI_URL = "https://ko-fi.com/schrodt"
const val SOURCE_URL = "https://github.com/schrodt/tikr"
const val LICENSE_URL = "https://github.com/schrodt/tikr/blob/main/LICENSE"

/** Datenschutzerklärung: gibt es auf Deutsch und Englisch, alle anderen Sprachen bekommen die englische. */
fun privacyUrl(language: String) =
    "https://github.com/schrodt/tikr/blob/main/docs/${if (language == "de") "de" else "en"}/privacy.md"

/**
 * Inhalt von „Über tikr“: Unterstützen (Ko-fi, GitHub Sponsors), Lizenz, Quellcode, Datenschutz, Version und Geräte-ID.
 * In der Play-Version entfällt „Unterstützen“ ([showSupport] = false), weil Google Play keine Links zu
 * anderen Bezahlwegen erlaubt.
 */
@Composable
fun AboutSection(deviceId: String, showSupport: Boolean = BuildConfig.SUPPORT_LINKS) {
    val uri = LocalUriHandler.current
    fun open(url: String) { runCatching { uri.openUri(url) } }
    val language = LocalConfiguration.current.locales[0].language
    val cs = MaterialTheme.colorScheme
    val heart = if (LocalDarkTheme.current) Brand.Green else Brand.GreenOnLight

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (showSupport) Surface(
            shape = RoundedCornerShape(16.dp),
            color = cs.surfaceContainer,
            border = BorderStroke(1.dp, heart),
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Favorite, contentDescription = null, tint = heart)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.about_support_title), fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.about_support_text), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(12.dp))
                ButtonPair(spacing = 8.dp,
                    first = { width -> SupportButton("Ko-fi", width) { open(KOFI_URL) } },
                    second = { width -> SupportButton("GitHub Sponsors", width) { open(SPONSOR_URL) } })
            }
        }

        Surface(shape = RoundedCornerShape(16.dp), color = cs.surfaceContainer) {
            Column {
                if (WhatsNew.notesFor(BuildConfig.VERSION_NAME) != null) {
                    val container = LocalContainer.current
                    Surface(onClick = { container.whatsNew.value = true }, color = cs.surfaceContainer) {
                        Text(
                            stringResource(R.string.whats_new_settings, WhatsNew.baseVersion(BuildConfig.VERSION_NAME)),
                            Modifier.fillMaxWidth().padding(16.dp),
                        )
                    }
                    HorizontalDivider(color = cs.outlineVariant)
                }
                LinkRow(stringResource(R.string.about_license), "MIT") { open(LICENSE_URL) }
                HorizontalDivider(color = cs.outlineVariant)
                LinkRow(stringResource(R.string.about_source_code), "github.com/schrodt/tikr") { open(SOURCE_URL) }
                HorizontalDivider(color = cs.outlineVariant)
                LinkRow(stringResource(R.string.about_privacy), "") { open(privacyUrl(language)) }
                HorizontalDivider(color = cs.outlineVariant)
                var reporting by rememberSaveable { mutableStateOf(false) }
                Surface(onClick = { reporting = true }, color = cs.surfaceContainer) {
                    Text(stringResource(R.string.report_title), Modifier.fillMaxWidth().padding(16.dp))
                }
                if (reporting) ReportDialog { reporting = false }
                HorizontalDivider(color = cs.outlineVariant)
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("tikr ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.settings_device_id, deviceId),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.outline,
                    )
                }
            }
        }
    }
}

@Composable
private fun SupportButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = modifier) {
        FitText(label)
    }
}

@Composable
private fun LinkRow(label: String, value: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            val secondary: @Composable () -> Unit = {
                if (value.isNotEmpty()) Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            if (isLargeFont()) {
                Column(Modifier.weight(1f)) { FitText(label); secondary() }
            } else {
                Text(label, modifier = Modifier.weight(1f))
                secondary()
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp),
            )
        }
    }
}
