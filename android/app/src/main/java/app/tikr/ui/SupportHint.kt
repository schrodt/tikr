package app.tikr.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tikr.BuildConfig
import app.tikr.R

/**
 * Dezenter Hinweis „tikr unterstützen“ (#7): erscheint frühestens 30 Tage nach dem ersten Start
 * (bzw. nach dem ersten Start einer Version mit diesem Hinweis). „Später erinnern“ blendet ihn
 * 90 Tage aus, „Nicht mehr anzeigen“ dauerhaft. Der Zustand bleibt auf dem Gerät und gehört
 * nicht ins Backup.
 */
object SupportHint {
    const val FIRST_DELAY_MS = 30L * 24 * 60 * 60 * 1000
    const val SNOOZE_MS = 90L * 24 * 60 * 60 * 1000

    data class State(val firstSeenMs: Long, val snoozeUntilMs: Long, val dismissed: Boolean)

    /** Reine Regel, damit sie ohne Android testbar ist. */
    fun shouldShow(s: State, nowMs: Long): Boolean =
        !s.dismissed && nowMs >= s.firstSeenMs + FIRST_DELAY_MS && nowMs >= s.snoozeUntilMs

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("support_hint", Context.MODE_PRIVATE)

    /** Liest den Zustand; beim allerersten Aufruf wird „erster Start“ auf jetzt gesetzt. */
    fun load(ctx: Context, nowMs: Long): State {
        val p = prefs(ctx)
        val first = p.getLong("first_seen", 0L).takeIf { it > 0 }
            ?: nowMs.also { p.edit().putLong("first_seen", it).apply() }
        return State(first, p.getLong("snooze_until", 0L), p.getBoolean("dismissed", false))
    }

    fun snooze(ctx: Context, nowMs: Long) = prefs(ctx).edit().putLong("snooze_until", nowMs + SNOOZE_MS).apply()
    fun dismiss(ctx: Context) = prefs(ctx).edit().putBoolean("dismissed", true).apply()
}

/** Karte für „Heute“; zeigt sich nur, wenn [SupportHint.shouldShow] es erlaubt. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SupportHintCard(nowMs: () -> Long = System::currentTimeMillis, enabled: Boolean = BuildConfig.SUPPORT_LINKS) {
    if (!enabled) return
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    var visible by remember { mutableStateOf(SupportHint.shouldShow(SupportHint.load(ctx, nowMs()), nowMs())) }
    if (!visible) return
    val cs = MaterialTheme.colorScheme
    val heart = if (LocalDarkTheme.current) Brand.Green else Brand.GreenOnLight

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, heart),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Favorite, contentDescription = null, tint = heart)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.support_hint_title), fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.support_hint_text), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = { SupportHint.dismiss(ctx); visible = false }) {
                    Text(stringResource(R.string.support_hint_never))
                }
                TextButton(onClick = { SupportHint.snooze(ctx, nowMs()); visible = false }) {
                    Text(stringResource(R.string.support_hint_later))
                }
                FilledTonalButton(onClick = {
                    // Nach dem Tippen nicht gleich wieder nachfragen.
                    SupportHint.snooze(ctx, nowMs()); visible = false
                    runCatching { uri.openUri(KOFI_URL) }
                }) { Text(stringResource(R.string.support_hint_support)) }
            }
        }
    }
}
