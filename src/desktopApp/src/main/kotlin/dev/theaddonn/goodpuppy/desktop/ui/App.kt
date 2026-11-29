package dev.theaddonn.goodpuppy.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.lifecycle.SavedStateHandle
import dev.theaddonn.goodpuppy.Graph
import dev.theaddonn.goodpuppy.data.ROLE_OWNER
import dev.theaddonn.goodpuppy.desktop.DESKTOP_ENTRY
import dev.theaddonn.goodpuppy.desktop.Os
import dev.theaddonn.goodpuppy.desktop.notify.DesktopNotifications
import dev.theaddonn.goodpuppy.desktop.system.DesktopPlatform
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.ui.AppViewModel
import dev.theaddonn.goodpuppy.ui.KeyboardNav
import dev.theaddonn.goodpuppy.ui.Root
import dev.theaddonn.goodpuppy.ui.trackPointer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.awt.Desktop
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.desktop.AppReopenedListener
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.system.exitProcess
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Puts the app together and shows it, until something quits it. */
fun runApp(os: Os, directory: Path, baseUrl: String, args: List<String>, asks: Asks, instance: AutoCloseable) {
    // Read by AWT as it starts: the name in the macOS menu bar.
    System.setProperty("apple.awt.application.name", "GoodPuppy")
    // The menu bar paints the tray icon's shape itself, light or dark.
    System.setProperty("apple.awt.enableTemplateImages", "true")
    if (os == Os.LINUX) nameWindows()
    val image = ImageIO.read(checkNotNull(Asks::class.java.getResource("/icon.png")) { "No icon.png" })

    val tray = systemTray(
        os,
        image,
        onOpen = { asks.send { show() } },
        onQuit = { asks.send { quit() } },
        onLost = { asks.send { trayLost() } },
    )
    // At login the app can be quicker than the desktop's tray.
    val trayAvailable = tray.install(patience = if (wantsWindow(args)) Duration.ZERO else 10.seconds)

    val notifications = DesktopNotifications(os, asks.noteActions, tray)
    lateinit var background: BackgroundWork
    val platform = DesktopPlatform(os, directory, notifications, trayAvailable) { background.update(it) }
    val graph = Graph(platform, baseUrl)
    background = BackgroundWork(
        graph.scope,
        acquire = graph.realtime::acquire,
        release = graph.realtime::release,
        sync = { graph.backgroundSync() },
    )
    val viewModel = AppViewModel(graph, SavedStateHandle())
    links(args).forEach(viewModel::openLink)

    val memory = WindowMemory(graph.platform.store, screens())
    val shutDown = {
        memory.save()
        tray.remove()
        notifications.close()
        instance.close()
    }
    val shell = Shell(
        viewModel,
        checkNotNull(platform.desktop),
        memory.initialState(),
        hidden = trayAvailable && !wantsWindow(args),
        trayThere = { tray.available },
        quit = {
            shutDown()
            exitProcess(0)
        },
    )
    followSystem(asks, shutDown)
    graph.start()

    val icon = BitmapPainter(image.toComposeImageBitmap())
    application {
        LaunchedEffect(Unit) { asks.carryOut(shell) }
        LaunchedEffect(Unit) {
            val language = graph.prefs.settings.map { it.lang }.distinctUntilChanged()
            // Here and not in the window, which is gone while the app is in the tray.
            combine(language, graph.engine.data) { lang, data -> Strings(lang, data?.state?.pair) to data }
                .collect { (t, data) ->
                    tray.label(t["tray_open"], t["tray_quit"])
                    tray.update(trayLines(data, t))
                }
        }
        LaunchedEffect(Unit) {
            snapshotFlow { shell.window.run { listOf(size, position, placement, isMinimized) } }.collectLatest {
                memory.note(shell.window)
                // Dragging changes it many times a second.
                delay(500)
                memory.save()
            }
        }
        // Like a messenger's, the title counts what waits for an answer, for the taskbar to show.
        val waiting by remember {
            graph.engine.data.map { data -> data?.takeIf { it.state.role == ROLE_OWNER }?.state?.pending ?: 0 }
        }.collectAsState(0)
        Window(
            onCloseRequest = shell::close,
            state = shell.window,
            visible = shell.visible,
            title = if (waiting > 0) "($waiting) GoodPuppy" else "GoodPuppy",
            icon = icon,
            onPreviewKeyEvent = { event ->
                // Tab is Compose's to act on; it only says that the focus is now worth showing.
                if (event.key == Key.Tab && event.type == KeyEventType.KeyDown) KeyboardNav.active = true
                val shortcut = shortcut(event, mac = os == Os.MACOS)
                if (shortcut != null) shell.carryOut(shortcut)
                shortcut != null
            },
        ) {
            LaunchedEffect(Unit) { window.minimumSize = Dimension(MIN_WIDTH, MIN_HEIGHT) }
            // Not requestFocus(): that takes the keyboard from Compose to the bare frame.
            LaunchedEffect(shell.raised) { if (shell.raised > 0) window.toFront() }
            if (shell.visible) SettleSize(memory)
            Box(Modifier.trackPointer()) { Root(viewModel) }
        }
    }
}

/**
 * On Linux AWT guesses how thick the window's frame is until it has been drawn, and keeps the
 * content size that came of the guess, so the window would creep at each start. Asks once more.
 */
@Composable
private fun FrameWindowScope.SettleSize(memory: WindowMemory) {
    LaunchedEffect(Unit) {
        val wanted = memory.unsettledSize() ?: return@LaunchedEffect
        delay(500)
        window.setSize(wanted.width, wanted.height)
        memory.settled()
    }
}

/**
 * Linux desktops match a window to its launcher entry by the window's class, which AWT would take
 * from the main class. Call before the first window; there is no public way to choose it.
 */
private fun nameWindows() {
    runCatching {
        val toolkit = Toolkit.getDefaultToolkit()
        toolkit.javaClass.getDeclaredField("awtAppClassName").apply { isAccessible = true }.set(null, DESKTOP_ENTRY)
    }.onFailure { System.err.println("Couldn't name the windows: $it") }
}

/** The usable area of each screen, the main one first. */
private fun screens(): List<Rectangle> {
    val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
    val main = environment.defaultScreenDevice
    return (listOf(main) + environment.screenDevices.filter { it != main }).map { device ->
        val configuration = device.defaultConfiguration
        val area = configuration.bounds
        val taken = Toolkit.getDefaultToolkit().getScreenInsets(configuration)
        Rectangle(
            area.x + taken.left,
            area.y + taken.top,
            area.width - taken.left - taken.right,
            area.height - taken.top - taken.bottom,
        )
    }
}

/** macOS: clicking the Dock icon brings a hidden window back, and the system's Quit quits. */
private fun followSystem(asks: Asks, shutDown: () -> Unit) {
    if (!Desktop.isDesktopSupported()) return
    val desktop = Desktop.getDesktop()
    if (desktop.isSupported(Desktop.Action.APP_EVENT_REOPENED)) {
        desktop.addAppEventListener(AppReopenedListener { asks.send { show() } })
    }
    if (desktop.isSupported(Desktop.Action.APP_QUIT_HANDLER)) {
        desktop.setQuitHandler { _, response ->
            shutDown()
            // Not cancelled and quit by us: that would also call off a logout or shutdown.
            response.performQuit()
        }
    }
}
