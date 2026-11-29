package dev.theaddonn.goodpuppy.desktop.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

enum class Shortcut { CLOSE, QUIT, REFRESH }

/** The app's own keys. Escape and Enter are Compose's job already. */
fun shortcut(event: KeyEvent, mac: Boolean): Shortcut? {
    if (event.type != KeyEventType.KeyDown) return null
    if (event.key == Key.F5) return Shortcut.REFRESH
    val command = if (mac) event.isMetaPressed else event.isCtrlPressed
    // Windows reports AltGr as Ctrl+Alt, and AltGr+Q types "@" on some keyboards.
    if (!command || event.isAltPressed) return null
    return when (event.key) {
        Key.R -> Shortcut.REFRESH
        Key.W -> Shortcut.CLOSE
        Key.Q -> Shortcut.QUIT
        else -> null
    }
}
