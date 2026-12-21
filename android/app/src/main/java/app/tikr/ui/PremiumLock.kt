package app.tikr.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tikr.R
import app.tikr.premium.PremiumStore

/** Kleines „Premium“-Schild mit Schloss, z. B. neben einer gesperrten Option. */
@Composable
fun PremiumBadge(modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = modifier) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.premium_badge), style = MaterialTheme.typography.labelMedium)
        }
    }
}

/**
 * Premium-Sperre für einen Bereich der Oberfläche. Ist Premium aktiv (in der foss-Variante immer), wird [content]
 * normal gezeigt. Sonst erscheint er abgeblendet mit „Premium“-Schild; Antippen erklärt, dass die Funktion zu
 * Premium gehört, statt sie auszuführen.
 */
@Composable
fun PremiumLock(store: PremiumStore = LocalContainer.current.premium, content: @Composable () -> Unit) {
    val unlocked by store.unlocked.collectAsState()
    if (unlocked) {
        content()
        return
    }
    var info by remember { mutableStateOf(false) }
    val lockedLabel = stringResource(R.string.premium_title)
    Box {
        // Abgeblendet und für TalkBack ausgeblendet; bedienbar ist nur die Abdeckung darüber
        Box(Modifier.alpha(0.4f).clearAndSetSemantics {}) { content() }
        // Deckt den Inhalt ab, damit er nicht bedient werden kann
        Surface(
            onClick = { info = true },
            color = androidx.compose.ui.graphics.Color.Transparent,
            modifier = Modifier.matchParentSize().semantics { role = Role.Button; contentDescription = lockedLabel },
        ) {}
        PremiumBadge(Modifier.align(Alignment.TopEnd).padding(4.dp))
    }
    if (info) {
        AlertDialog(
            onDismissRequest = { info = false },
            icon = { Icon(Icons.Filled.Lock, contentDescription = null) },
            title = { Text(stringResource(R.string.premium_title)) },
            text = { Text(stringResource(R.string.premium_locked_text)) },
            confirmButton = { TextButton(onClick = { info = false }) { Text(stringResource(R.string.common_ok)) } },
        )
    }
}
