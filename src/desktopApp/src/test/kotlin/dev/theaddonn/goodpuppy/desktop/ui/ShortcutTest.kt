package dev.theaddonn.goodpuppy.desktop.ui

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(InternalComposeUiApi::class)
class ShortcutTest {
    private fun down(key: Key, ctrl: Boolean = false, meta: Boolean = false, alt: Boolean = false) =
        KeyEvent(key, KeyEventType.KeyDown, isCtrlPressed = ctrl, isMetaPressed = meta, isAltPressed = alt)

    @Test
    fun `the command key is Ctrl, and Cmd on a Mac`() {
        assertEquals(Shortcut.QUIT, shortcut(down(Key.Q, ctrl = true), mac = false))
        assertEquals(Shortcut.CLOSE, shortcut(down(Key.W, ctrl = true), mac = false))
        assertEquals(Shortcut.REFRESH, shortcut(down(Key.R, meta = true), mac = true))
        assertEquals(Shortcut.REFRESH, shortcut(down(Key.F5), mac = false))
        assertNull(shortcut(down(Key.Q, ctrl = true), mac = true))
        assertNull(shortcut(down(Key.Q, meta = true), mac = false))
    }

    @Test
    fun `leaves typing alone`() {
        assertNull(shortcut(down(Key.Q), mac = false))
        assertNull(shortcut(down(Key.Q, ctrl = true, alt = true), mac = false), "AltGr+Q types @")
        assertNull(shortcut(down(Key.Escape), mac = false), "Compose goes back on Escape by itself")
        assertNull(shortcut(KeyEvent(Key.F5, KeyEventType.KeyUp), mac = false))
    }
}
