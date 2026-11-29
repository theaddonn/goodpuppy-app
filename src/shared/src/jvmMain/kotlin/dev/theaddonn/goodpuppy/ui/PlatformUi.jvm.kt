package dev.theaddonn.goodpuppy.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font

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

/** Desktops have no permission dialog; whatever is off has to be turned on in the system's settings. */
@Composable
actual fun rememberNotificationPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val result = rememberUpdatedState(onResult)
    return { result.value(false) }
}
