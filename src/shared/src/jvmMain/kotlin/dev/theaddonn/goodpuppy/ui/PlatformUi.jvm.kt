package dev.theaddonn.goodpuppy.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.dp

private fun nunito(weight: Int) = Font(
    resource = "nunito.ttf",
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

actual val Nunito: FontFamily = FontFamily(nunito(400), nunito(500), nunito(600), nunito(700), nunito(800))

actual val platformTextStyle: PlatformTextStyle? = null

// The window's title bar belongs to the system.
@Composable
actual fun SystemBars(dark: Boolean, followsSystem: Boolean) = Unit

// Java has no portable way to ask.
@Composable
actual fun rememberAnimationsEnabled(): Boolean = true

@Composable
actual fun Scrollbar(state: ScrollState, modifier: Modifier) {
    val ink = colors.sub
    VerticalScrollbar(
        rememberScrollbarAdapter(state),
        modifier,
        style = ScrollbarStyle(
            minimalHeight = 48.dp,
            thickness = 8.dp,
            shape = RoundedCornerShape(4.dp),
            hoverDurationMillis = 200,
            unhoverColor = ink.copy(alpha = 0.22f),
            hoverColor = ink.copy(alpha = 0.5f),
        ),
    )
}

/** Desktops have no permission dialog; whatever is off has to be turned on in the system's settings. */
@Composable
actual fun rememberNotificationPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val result = rememberUpdatedState(onResult)
    return { result.value(false) }
}
