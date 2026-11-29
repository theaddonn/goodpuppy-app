package dev.theaddonn.goodpuppy.desktop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.WindowState
import dev.theaddonn.goodpuppy.platform.DesktopOptions
import dev.theaddonn.goodpuppy.ui.AppViewModel
import dev.theaddonn.goodpuppy.ui.Command
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.screens.mainTabs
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

    fun carryOut(shortcut: Shortcut) {
        when (shortcut) {
            Shortcut.CLOSE -> close()

            Shortcut.QUIT -> quit()

            Shortcut.REFRESH -> refresh()

            Shortcut.NEW -> command(Command.NEW)

            Shortcut.SEARCH -> command(Command.SEARCH)

            Shortcut.SETTINGS -> settings()

            Shortcut.PAGE_1,
            Shortcut.PAGE_2,
            Shortcut.PAGE_3,
            Shortcut.PAGE_4,
            Shortcut.PAGE_5,
            -> page(checkNotNull(shortcut.page))
        }
    }

    /** What pulling a page down does on a phone. */
    private fun refresh() {
        if (vm.graph.prefs.session.value == null) return
        // Under the same key as the button on the page, which spins while either of them works.
        vm.once("refresh") { vm.graph.engine.sync() }
    }

    /** The tab that stands [index] places down the navigation, if there is one. */
    private fun page(index: Int) {
        tabs()?.getOrNull(index)?.let(vm::selectTab)
    }

    private fun settings() {
        if (tabs() != null) vm.selectTab("settings")
    }

    /** Left for the page to do: what is new, or searchable, depends on what it shows. */
    private fun command(command: Command) {
        if (tabs() != null) vm.command = command
    }

    /** The tabs on screen; null while there is no navigation to use, as under a dialog. */
    private fun tabs(): List<String>? {
        val state = vm.graph.engine.data.value?.state
        if (vm.modals > 0 || vm.route !is Route.Main || state?.pair == null) return null
        return mainTabs(state.members.size)
    }
}
