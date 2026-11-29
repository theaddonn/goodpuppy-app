package dev.theaddonn.goodpuppy.desktop.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

enum class Shortcut {
    CLOSE,
    QUIT,
    REFRESH,

    /** A new entry in the ledger, or a new reward in the shop. */
    NEW,
    SEARCH,
    SETTINGS,

    // The tabs from the first on. Their numbers are where they stand in the navigation.
    PAGE_1,
    PAGE_2,
    PAGE_3,
    PAGE_4,
    PAGE_5,
    ;

    /** Which tab is asked for, counted from 0; null for the others. */
    val page: Int? get() = (ordinal - PAGE_1.ordinal).takeIf { it >= 0 }
}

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
        Key.N -> Shortcut.NEW
        Key.F -> Shortcut.SEARCH
        Key.Comma -> Shortcut.SETTINGS
        Key.One, Key.NumPad1 -> Shortcut.PAGE_1
        Key.Two, Key.NumPad2 -> Shortcut.PAGE_2
        Key.Three, Key.NumPad3 -> Shortcut.PAGE_3
        Key.Four, Key.NumPad4 -> Shortcut.PAGE_4
        Key.Five, Key.NumPad5 -> Shortcut.PAGE_5
        else -> null
    }
}
