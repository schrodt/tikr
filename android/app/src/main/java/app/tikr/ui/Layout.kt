package app.tikr.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/** Querformat (oder Tablet): Navigation an der Seite statt unten, „Heute“ zweispaltig. */
@Composable
fun isWideLayout(): Boolean {
    val c = LocalConfiguration.current
    return isWideLayoutFor(c.screenWidthDp, c.screenHeightDp)
}

fun isWideLayoutFor(widthDp: Int, heightDp: Int): Boolean = widthDp >= 600 && widthDp > heightDp

/** Wenig Höhe (Handy quer): Elemente wie der Ring werden kleiner. */
@Composable
fun isCompactHeight(): Boolean = LocalConfiguration.current.screenHeightDp < 480

/** Größte sinnvolle Inhaltsbreite; breitere Bildschirme zeigen den Inhalt zentriert. */
val MaxContentWidth = 1000.dp

@Composable
fun CenteredContent(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = MaxContentWidth).fillMaxSize(), content = content)
    }
}
