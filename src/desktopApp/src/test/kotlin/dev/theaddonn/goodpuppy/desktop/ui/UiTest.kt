package dev.theaddonn.goodpuppy.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.theaddonn.goodpuppy.Graph
import dev.theaddonn.goodpuppy.ui.AppViewModel
import dev.theaddonn.goodpuppy.ui.Focused
import dev.theaddonn.goodpuppy.ui.Input
import dev.theaddonn.goodpuppy.ui.LocalDesktop
import dev.theaddonn.goodpuppy.ui.PullState
import dev.theaddonn.goodpuppy.ui.Root
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.rememberPullState
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.awt.EventQueue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Renders offscreen; nothing appears on any display. */
private fun ImageComposeScene.frames(count: Int) {
    repeat(count) {
        EventQueue.invokeAndWait { render(System.nanoTime()) }
        Thread.sleep(16)
    }
}

private class Resumed : LifecycleOwner {
    override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
}

class PullToRefreshTest {
    /** Scrolls down, then wheels back up past the top; returns how far the indicator is left hanging. */
    private fun hanging(desktop: Boolean): Float {
        lateinit var pull: PullState
        val scene = ImageComposeScene(400, 600, Density(1f)) {
            CompositionLocalProvider(LocalDesktop provides desktop) {
                pull = rememberPullState {}
                Box(Modifier.fillMaxSize().nestedScroll(pull)) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Box(Modifier.height(2000.dp))
                    }
                }
            }
        }
        try {
            scene.frames(5)
            for (wheel in listOf(3f, 3f, -10f, -10f, -10f)) {
                EventQueue.invokeAndWait {
                    scene.sendPointerEvent(PointerEventType.Scroll, Offset(200f, 300f), Offset(0f, wheel))
                }
                scene.frames(5)
            }
            scene.frames(60)
            return pull.distance
        } finally {
            scene.close()
        }
    }

    @Test
    fun `the mouse wheel leaves nothing hanging on a desktop`() {
        assertEquals(0f, hanging(desktop = true))
        // Why it is off there: a wheel never lets go.
        assertTrue(hanging(desktop = false) > 0f)
    }
}

class TypingTest {
    @OptIn(InternalComposeUiApi::class)
    @Test
    fun `a field that takes the focus by itself is typed into after what it says`() {
        var text by mutableStateOf("abc")
        val scene = ImageComposeScene(400, 200, Density(1f)) {
            CompositionLocalProvider(LocalDesktop provides true) { Input(text, { text = it }, autoFocus = true) }
        }
        try {
            scene.frames(10)
            EventQueue.invokeAndWait { scene.sendKeyEvent(KeyEvent(Key.Backspace, KeyEventType.KeyDown)) }
            scene.frames(5)
            assertEquals("ab", text)
        } finally {
            scene.close()
        }
    }
}

/**
 * The Settings tab against tools/mock-server. Skipped unless GP_MOCK_URL is set; with GP_SCREENSHOTS
 * naming a directory, the pictures are kept there.
 */
class SettingsRenderTest {
    private val url = System.getenv("GP_MOCK_URL")

    private fun render(name: String, platform: FakePlatform, lang: String) {
        check("goodpuppy.app" !in url!!) { "Mock only." }
        val graph = Graph(platform, url)
        graph.prefs.updateSettings { it.copy(lang = lang, langChosen = true) }
        runBlocking { graph.api.login("owner@test.local", "password123") }
        val vm = AppViewModel(graph, SavedStateHandle())
        vm.reset(Route.Main("settings"))
        // Composed where the frames are drawn: the lifecycle takes observers from one thread only.
        lateinit var scene: ImageComposeScene
        EventQueue.invokeAndWait {
            scene = ImageComposeScene(440, 1900, Density(1f)) {
                CompositionLocalProvider(LocalLifecycleOwner provides Resumed()) { Root(vm) }
            }
        }
        try {
            scene.frames(90)
            assertEquals(Route.Main("settings"), vm.route)
            assertTrue(graph.engine.data.value != null, "the mock was read")
            val directory = System.getenv("GP_SCREENSHOTS") ?: return
            EventQueue.invokeAndWait {
                val png = scene.render(System.nanoTime()).encodeToData(EncodedImageFormat.PNG)!!.bytes
                File(directory, "$name.png").writeBytes(png)
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun `desktop and phone settings render`() {
        if (url == null) {
            println("GP_MOCK_URL is not set; skipped")
            return
        }
        render("settings-desktop-es", FakePlatform(), "es")
        render("settings-desktop-en", FakePlatform(), "en")
        render("settings-desktop-bare", FakePlatform(FakeOptions(false, false, false, false, false)), "en")
        render("settings-phone", FakePlatform(desktop = null), "en")
    }
}

/**
 * The signed-in app at each class of window, got about by its keys, against tools/mock-server. Skipped
 * unless GP_MOCK_URL is set.
 */
class NavigationRenderTest {
    private val url = System.getenv("GP_MOCK_URL")

    /** An Owner's signed-in app in a window of this size, its home loaded. */
    private fun owner(width: Int, height: Int, use: ImageComposeScene.(AppViewModel, Shell) -> Unit) {
        check("goodpuppy.app" !in url!!) { "Mock only." }
        val options = FakeOptions()
        val graph = Graph(FakePlatform(options), url)
        graph.prefs.updateSettings { it.copy(lang = "en", langChosen = true) }
        runBlocking { graph.api.login("owner@test.local", "password123") }
        val vm = AppViewModel(graph, SavedStateHandle())
        vm.reset(Route.Main())
        val shell = Shell(vm, options, WindowState(), hidden = false, trayThere = { false }, quit = {})
        lateinit var scene: ImageComposeScene
        EventQueue.invokeAndWait {
            scene = ImageComposeScene(width, height, Density(1f)) {
                CompositionLocalProvider(LocalLifecycleOwner provides Resumed()) { Root(vm) }
            }
        }
        try {
            var waited = 0
            while (graph.engine.data.value == null && waited++ < 100) scene.frames(5)
            assertTrue(graph.engine.data.value != null, "the mock was read")
            scene.use(vm, shell)
        } finally {
            scene.close()
        }
    }

    private fun use(width: Int, height: Int) {
        owner(width, height) { vm, shell ->
            fun press(shortcut: Shortcut) {
                EventQueue.invokeAndWait { shell.carryOut(shortcut) }
                frames(30)
            }
            press(Shortcut.PAGE_2)
            assertEquals(Route.Main("ledger"), vm.route)
            press(Shortcut.PAGE_3)
            assertEquals(Route.Main("shop"), vm.route)
            // The shop's own new reward. Under its form the keys for getting about wait.
            press(Shortcut.NEW)
            assertNull(vm.command, "the shop took it")
            assertEquals(1, vm.modals)
            press(Shortcut.PAGE_1)
            press(Shortcut.SEARCH)
            assertEquals(Route.Main("shop"), vm.route, "a form being filled in stays")
            assertNull(vm.command)
            // Leaving the page by other means takes its form along, and frees the keys.
            EventQueue.invokeAndWait { vm.selectTab("home") }
            frames(30)
            assertEquals(0, vm.modals)
            press(Shortcut.SEARCH)
            assertEquals(Route.Main("ledger"), vm.route)
            assertNull(vm.command, "the ledger took it")
            press(Shortcut.PAGE_1)
            assertEquals(Route.Main("home"), vm.route)
            press(Shortcut.NEW)
            assertNull(vm.command)
            assertEquals(1, vm.modals, "an entry to be written")
            press(Shortcut.SETTINGS)
            assertEquals(Route.Main("home"), vm.route)
        }
    }

    @OptIn(InternalComposeUiApi::class)
    @Test
    fun `a closed dialog hands the focus back`() {
        if (url == null) {
            println("GP_MOCK_URL is not set; skipped")
            return
        }
        owner(1280, 800) { vm, shell ->
            repeat(2) {
                EventQueue.invokeAndWait { sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown)) }
                frames(5)
            }
            val opener = assertNotNull(Focused.item, "the keyboard is on something")
            EventQueue.invokeAndWait { shell.carryOut(Shortcut.NEW) }
            frames(30)
            assertEquals(1, vm.modals)
            assertNotEquals(opener, Focused.item, "the dialog has the keyboard")
            // A click beside the dialog closes it.
            EventQueue.invokeAndWait {
                sendPointerEvent(PointerEventType.Press, Offset(8f, 8f))
                sendPointerEvent(PointerEventType.Release, Offset(8f, 8f))
            }
            frames(30)
            assertEquals(0, vm.modals)
            assertSame(opener, Focused.item)
        }
    }

    @OptIn(InternalComposeUiApi::class)
    @Test
    fun `tab goes round inside a dialog, both ways`() {
        if (url == null) {
            println("GP_MOCK_URL is not set; skipped")
            return
        }
        owner(1280, 800) { vm, shell ->
            EventQueue.invokeAndWait { shell.carryOut(Shortcut.NEW) }
            frames(30)
            assertEquals(1, vm.modals)
            for (back in listOf(false, true)) {
                // The dialog's three buttons; its two fields don't say that they have the focus.
                val visited = (1..12).mapNotNull {
                    EventQueue.invokeAndWait {
                        sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown, isShiftPressed = back))
                    }
                    frames(5)
                    Focused.item
                }
                assertEquals(3, visited.distinct().size, "nothing outside the dialog, backwards: $back")
                assertTrue(visited.count { it === visited.first() } > 1, "round again, backwards: $back")
            }
        }
    }

    @Test
    fun `the keys get around at every size`() {
        if (url == null) {
            println("GP_MOCK_URL is not set; skipped")
            return
        }
        use(1280, 800)
        use(760, 700)
        use(440, 760)
    }
}
