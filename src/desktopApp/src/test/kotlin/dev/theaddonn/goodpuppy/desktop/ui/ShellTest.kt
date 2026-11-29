package dev.theaddonn.goodpuppy.desktop.ui

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.lifecycle.SavedStateHandle
import dev.theaddonn.goodpuppy.Graph
import dev.theaddonn.goodpuppy.ui.AppViewModel
import dev.theaddonn.goodpuppy.ui.Route
import java.awt.Rectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShellTest {
    private var quits = 0
    private var trayThere = true
    private val options = FakeOptions()
    private val vm = AppViewModel(Graph(FakePlatform(options), "http://127.0.0.1:1"), SavedStateHandle())

    private fun shell(hidden: Boolean = false) =
        Shell(vm, options, WindowState(), hidden, trayThere = { trayThere }, quit = { quits++ })

    @Test
    fun `closing hides to the tray`() {
        val shell = shell()
        shell.close()
        assertFalse(shell.visible)
        assertEquals(0, quits)
        shell.window.isMinimized = true
        shell.show()
        assertTrue(shell.visible)
        assertFalse(shell.window.isMinimized)
    }

    @Test
    fun `closing quits if that was chosen or the tray is gone`() {
        val shell = shell()
        options.closeToTray = false
        shell.close()
        assertEquals(1, quits)
        options.closeToTray = true
        trayThere = false
        shell.close()
        assertEquals(2, quits)
        assertTrue(shell.visible)
    }

    @Test
    fun `losing the tray brings a hidden window back, minimized`() {
        val shell = shell(hidden = true)
        shell.trayLost()
        assertTrue(shell.visible)
        assertTrue(shell.window.isMinimized)
    }

    @Test
    fun `a second launch opens its link and shows the window`() {
        val shell = shell(hidden = true)
        shell.launchedAgain(listOf(BACKGROUND))
        assertFalse(shell.visible)
        shell.launchedAgain(listOf("goodpuppy://join?c=ABC123", "--other"))
        assertTrue(shell.visible)
        assertEquals(Route.Join("ABC123"), vm.route)
    }

    @Test
    fun `page keys do nothing where there is no navigation`() {
        val shell = shell()
        val before = vm.route
        shell.carryOut(Shortcut.PAGE_2)
        shell.carryOut(Shortcut.SETTINGS)
        shell.carryOut(Shortcut.NEW)
        assertEquals(before, vm.route)
        assertNull(vm.command)
    }

    @Test
    fun `only a plain background launch wants no window`() {
        assertTrue(wantsWindow(emptyList()))
        assertFalse(wantsWindow(listOf(BACKGROUND)))
        assertTrue(wantsWindow(listOf(BACKGROUND, "goodpuppy://open/shop")))
        assertEquals(emptyList(), links(listOf("https://example.com", BACKGROUND)))
    }
}

class WindowMemoryTest {
    private val screens = listOf(Rectangle(0, 0, 1920, 1040), Rectangle(-1280, 0, 1280, 1024))

    @Test
    fun `starts wide, and no bigger than the screen`() {
        assertEquals(Bounds(1180, 780), restoreBounds(null, screens))
        assertEquals(Bounds(1024, 720), restoreBounds("nonsense", listOf(Rectangle(0, 0, 1024, 720))))
        assertEquals(Bounds(MIN_WIDTH, MIN_HEIGHT), restoreBounds(null, listOf(Rectangle(0, 0, 320, 480))))
    }

    @Test
    fun `restores what was saved`() {
        val bounds = Bounds(500, 700, -900, 30, maximized = true)
        assertEquals(bounds, restoreBounds(bounds.encode(), screens))
        assertEquals(Bounds(500, 700), restoreBounds(Bounds(500, 700).encode(), screens))
    }

    @Test
    fun `forgets a position on a screen that is gone, and keeps the minimum size`() {
        assertEquals(Bounds(440, 600), restoreBounds("440,600,4000,100,false", screens))
        assertEquals(Bounds(440, 600), restoreBounds("440,600,100,-300,false", screens))
        assertEquals(Bounds(MIN_WIDTH, MIN_HEIGHT, 10, 10), restoreBounds("1,1,10,10,false", screens))
    }

    @Test
    fun `a maximized window keeps the size it goes back to`() {
        val store = MemoryStore()
        val memory = WindowMemory(store, screens)
        memory.settled()
        val state = WindowState(position = WindowPosition.PlatformDefault)
        state.size = DpSize(500.dp, 700.dp)
        state.position = WindowPosition(40.dp, 50.dp)
        memory.note(state)
        state.placement = WindowPlacement.Maximized
        state.size = DpSize(1920.dp, 1040.dp)
        memory.note(state)
        memory.save()
        assertEquals(Bounds(500, 700, 40, 50, maximized = true), restoreBounds(store.get("window"), screens))
    }
}
