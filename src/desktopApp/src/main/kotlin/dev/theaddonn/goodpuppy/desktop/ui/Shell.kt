package dev.theaddonn.goodpuppy.desktop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.WindowState
import dev.theaddonn.goodpuppy.platform.DesktopOptions
import dev.theaddonn.goodpuppy.ui.AppViewModel
import kotlinx.coroutines.launch

/** Starts the app without a window, as at login. */
const val BACKGROUND = "--background"

/** The links among a launch's arguments. */
fun links(args: List<String>): List<String> = args.filter { it.startsWith("goodpuppy://") }

/** False for a launch that only wants the app running. */
fun wantsWindow(args: List<String>): Boolean = BACKGROUND !in args || links(args).isNotEmpty()

/** The window's state and what can be asked of it. Only for the UI thread. */
class Shell(
    private val vm: AppViewModel,
    private val options: DesktopOptions,
    val window: WindowState,
    hidden: Boolean,
    private val trayThere: () -> Boolean,
    val quit: () -> Unit,
) {
    var visible by mutableStateOf(!hidden)
        private set

    /** Counts the times the window was asked to come to the front. */
    var raised by mutableIntStateOf(0)
        private set

    private var refreshing = false

    fun show() {
        visible = true
        window.isMinimized = false
        raised++
    }

    /** The close button: hides to the tray if that is wanted and there is one to come back from. */
    fun close() {
        if (options.closeToTray && trayThere()) visible = false else quit()
    }

    /** Nobody may be left with a running app they can't see. */
    fun trayLost() {
        if (visible) return
        window.isMinimized = true
        visible = true
    }

    fun open(link: String) {
        show()
        vm.openLink(link)
    }

    fun launchedAgain(args: List<String>) {
        links(args).forEach(vm::openLink)
        if (wantsWindow(args)) show()
    }

    fun decide(requestId: String, action: String) {
        vm.graph.scope.launch { vm.graph.decide(requestId, action) }
    }

    /** What pulling a page down does on a phone. */
    fun refresh() {
        if (refreshing || vm.graph.prefs.session.value == null) return
        refreshing = true
        vm.request {
            try {
                vm.graph.engine.sync()
            } finally {
                refreshing = false
            }
        }
    }
}
