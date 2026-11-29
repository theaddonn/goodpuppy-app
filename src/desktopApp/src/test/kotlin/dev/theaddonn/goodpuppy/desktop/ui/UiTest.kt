package dev.theaddonn.goodpuppy.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.theaddonn.goodpuppy.Graph
import dev.theaddonn.goodpuppy.ui.AppViewModel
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
import kotlin.test.assertTrue

/** Renders offscreen; nothing appears on any display. */
private fun ImageComposeScene.frames(count: Int) {
    repeat(count) {
        EventQueue.invokeAndWait { render(System.nanoTime()) }
        Thread.sleep(16)
    }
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

/**
 * The Settings tab against tools/mock-server. Skipped unless GP_MOCK_URL is set; with GP_SCREENSHOTS
 * naming a directory, the pictures are kept there.
 */
class SettingsRenderTest {
    private val url = System.getenv("GP_MOCK_URL")

    private class Owner : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    }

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
                CompositionLocalProvider(LocalLifecycleOwner provides Owner()) { Root(vm) }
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
