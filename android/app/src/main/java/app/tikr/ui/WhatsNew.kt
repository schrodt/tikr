package app.tikr.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tikr.R

/** Kurze Hinweise, die nach einem Update einmal erscheinen (wie in clikr). */
object WhatsNew {
    /** Hinweise je Version (ohne Zusatz wie „-rc1“). Für eine neue Version hier und in strings_whats_new.xml ergänzen. */
    val notes: Map<String, Int> = mapOf(
        "0.7.0" to R.array.whats_new_0_7_0,
        "0.8.0" to R.array.whats_new_0_8_0,
    )

    private const val PREFS = "whats_new"
    private const val KEY_LAST_SEEN = "last_seen"

    /** 0.7.0-rc1 → 0.7.0: Vorabversionen zeigen die Hinweise ihrer Version. */
    fun baseVersion(version: String): String = version.substringBefore('-')

    fun notesFor(version: String): Int? = notes[baseVersion(version)]

    /** Eintrag „Überschrift\nText“ → (Überschrift, Text); ohne Zeilenumbruch nur Text. */
    fun split(item: String): Pair<String?, String> {
        val i = item.indexOf('\n')
        return if (i < 0) null to item.trim() else item.substring(0, i).trim() to item.substring(i + 1).trim()
    }

    /**
     * Hinweise zeigen? Nur wenn es welche gibt, die App schon vorher benutzt wurde ([existingUser])
     * und sie für diese Version noch nicht gezeigt wurden.
     */
    fun pending(current: String, lastSeen: String?, existingUser: Boolean): Boolean =
        existingUser && notesFor(current) != null && lastSeen?.let(::baseVersion) != baseVersion(current)

    fun lastSeen(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_SEEN, null)

    fun markSeen(context: Context, version: String) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAST_SEEN, version).apply()

    /** Wurde tikr auf diesem Gerät schon vor diesem Start benutzt? (Einstellungen, Unterstützen-Hinweis) */
    fun usedBefore(context: Context): Boolean =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).all.keys.any { it !in WRITTEN_AT_LAUNCH } ||
            context.getSharedPreferences("support_hint", Context.MODE_PRIVATE).contains("first_seen")

    /** Werden schon beim ersten Start gespeichert, bevor geprüft wird – sagen also nichts über frühere Nutzung. */
    private val WRITTEN_AT_LAUNCH = setOf("device_id", "app_language")
}

@Composable
fun WhatsNewDialog(version: String, onDismiss: () -> Unit) {
    val res = WhatsNew.notesFor(version) ?: return
    val items = stringArrayResource(res)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.whats_new_title, WhatsNew.baseVersion(version)), Modifier.heading()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items.forEach { item ->
                    val (head, body) = WhatsNew.split(item)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("•", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Column(Modifier.semantics(mergeDescendants = true) {}) {
                            if (head != null) Text(head, fontWeight = FontWeight.Bold)
                            Text(body)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.whats_new_ok)) } },
    )
}
