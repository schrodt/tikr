package app.tikr.ui

import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp

/** Ab dieser Android-Schriftgröße stellt tikr Nebeneinanderliegendes untereinander (#15). */
const val LargeFontScale = 1.3f

@Composable
fun isLargeFont(): Boolean = LocalDensity.current.fontScale >= LargeFontScale

/**
 * Begrenzt die Schriftvergrößerung für Teile mit festem Platz (Ring, untere Leiste, Segmentknöpfe).
 * Nur dort verwenden; alles andere folgt der Systemschrift vollständig.
 */
@Composable
fun CappedFontScale(max: Float, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, minOf(d.fontScale, max)), content = content)
}

/** Einzeilige Beschriftung mit festem Platz: wird kleiner, statt abgeschnitten zu werden. */
@Composable
fun FitText(text: String, modifier: Modifier = Modifier) {
    // Ohne feste Zeilenhöhe: sonst würde die verkleinerte Schrift trotzdem die große Zeile belegen.
    val style = LocalTextStyle.current.copy(lineHeight = TextUnit.Unspecified)
    val size = if (style.fontSize.isSp) style.fontSize else 14.sp
    Text(
        text, modifier, maxLines = 1, softWrap = false, textAlign = TextAlign.Center, style = style,
        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = size, stepSize = 0.5.sp),
    )
}

/**
 * Zwei Knöpfe nebeneinander, bei großer Schrift untereinander.
 * Die Knöpfe bekommen den Modifier, der ihre Breite bestimmt.
 */
@Composable
fun ButtonPair(
    spacing: Dp = 12.dp,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    if (isLargeFont()) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

/** Beschriftung mit Aktionen dahinter; bei großer Schrift stehen die Aktionen darunter. */
@Composable
fun LabeledActions(label: String, actions: @Composable RowScope.() -> Unit) {
    if (isLargeFont()) {
        Column(Modifier.fillMaxWidth()) {
            Text(label)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            actions()
        }
    }
}

/** Für Projektnamen, die umbrechen dürfen: bevorzugt nach Bindestrichen statt mitten im Wort. */
fun TextStyle.wrapping(): TextStyle = copy(lineBreak = LineBreak.Paragraph)

/** Bei großer Schrift darf ein langer Name zusätzlich nach jedem Bindestrich umbrechen. */
@Composable
fun breakable(name: String): String = if (isLargeFont()) name.replace("-", "-\u200B") else name
