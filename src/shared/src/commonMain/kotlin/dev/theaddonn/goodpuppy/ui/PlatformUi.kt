package dev.theaddonn.goodpuppy.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily

/** The bundled variable font, at the five weights the site uses. */
expect val Nunito: FontFamily

/** Whatever it takes to make text boxes behave like CSS line boxes. */
expect val platformTextStyle: PlatformTextStyle?

/** Keeps the status and navigation bar icons readable on the current theme. */
@Composable
expect fun SystemBars(dark: Boolean, followsSystem: Boolean)

/** False when the user asked the system to reduce motion. */
@Composable
expect fun rememberAnimationsEnabled(): Boolean

/** A desktop's scrollbar for what [state] scrolls. Phones show their own while a finger scrolls. */
@Composable
expect fun Scrollbar(state: ScrollState, modifier: Modifier)

/**
 * Returns a function that asks for permission to notify. [onResult] gets false when the system
 * won't (or can no longer) show its dialog.
 */
@Composable
expect fun rememberNotificationPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit
