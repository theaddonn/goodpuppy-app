package dev.theaddonn.goodpuppy.desktop.ui

import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.exceptions.DBusExecutionException
import org.freedesktop.dbus.interfaces.DBus
import org.freedesktop.dbus.interfaces.DBusSigHandler
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import kotlin.time.Duration

private const val WATCHER = "org.kde.StatusNotifierWatcher"
private const val WATCHER_PATH = "/StatusNotifierWatcher"
private const val ITEM = "org.kde.StatusNotifierItem"
private const val ITEM_PATH = "/StatusNotifierItem"
private const val MENU = "com.canonical.dbusmenu"
private const val MENU_PATH = "/MenuBar"

private const val ROOT = 0
private const val OPEN = 1
private const val QUIT = 2
private const val SEPARATOR = 3

/** The first of the lines about the points. */
private const val LINES = 100

/**
 * Linux: the tray of KDE, of GNOME with the AppIndicator extension, and of most panels. Unlike the
 * X11 tray it takes a vector icon of any size and paints it in the panel's own colour.
 */
class StatusNotifierTray(
    private val onOpen: () -> Unit,
    private val onQuit: () -> Unit,
    private val onLost: () -> Unit,
    /** Null for the session bus. */
    private val address: String? = null,
) : Tray {
    private var connection: DBusConnection? = null

    /** Where the panel reads the icons from. */
    private var icons: Path? = null

    @Volatile private var watched = false

    @Volatile private var installed = false

    /** [install] is asked over and over while waiting: one complaint is enough. */
    private var complained = false

    // Read by D-Bus's threads, so each is replaced and never changed.
    @Volatile private var face = TrayFace()

    @Volatile private var labels = "Open" to "Quit"

    @Volatile private var revision = 1

    /** Where signals are acted on, to keep D-Bus's own threads free. */
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "tray").apply { isDaemon = true } }

    override val available: Boolean get() = installed && watched && connection?.isConnected == true

    /** Doesn't wait, whatever [patience] says: see [PreferredTray]. */
    override fun install(patience: Duration): Boolean = try {
        val bus = connection ?: connect().also { connection = it }
        if (hostThere(bus)) {
            if (!installed) export(bus)
            true
        } else {
            false
        }
    } catch (e: Throwable) {
        // Throwable: a runtime packaged without a module that D-Bus needs throws an Error.
        if (!complained) System.err.println("No status notifier tray: $e")
        complained = true
        false
    }

    private fun connect(): DBusConnection {
        val builder = address?.let { DBusConnectionBuilder.forAddress(it) } ?: DBusConnectionBuilder.forSessionBus()
        return builder.withShared(false).build()
    }

    /** Whether something listens for icons, and something shows them. */
    private fun hostThere(bus: DBusConnection): Boolean {
        val dbus = bus.getRemoteObject("org.freedesktop.DBus", "/org/freedesktop/DBus", DBus::class.java)
        // Asked first: calling a name that nobody has is an error.
        if (!dbus.NameHasOwner(WATCHER)) return false
        val watcher = bus.getRemoteObject(WATCHER, WATCHER_PATH, Properties::class.java)
        val host: Any = watcher.Get(WATCHER, "IsStatusNotifierHostRegistered")
        return host == true || (host as? Variant<*>)?.value == true
    }

    private fun export(bus: DBusConnection) {
        icons = Files.createTempDirectory("goodpuppy-tray").also { it.toFile().deleteOnExit() }
        writeIcon()
        bus.exportObject(ITEM_PATH, Item())
        bus.exportObject(MENU_PATH, Menu())
        val name = "$ITEM-${ProcessHandle.current().pid()}-1"
        bus.requestBusName(name)
        bus.addSigHandler(
            DBus.NameOwnerChanged::class.java,
            DBusSigHandler { signal ->
                if (signal.name == WATCHER) worker.execute { watcherChanged(name, signal.newOwner.isNotEmpty()) }
            },
        )
        register(bus, name)
        installed = true
    }

    private fun register(bus: DBusConnection, name: String) {
        bus.getRemoteObject(WATCHER, WATCHER_PATH, StatusNotifierWatcher::class.java).register(name)
        watched = true
    }

    /** A new watcher knows nothing of the icons the old one had. */
    private fun watcherChanged(name: String, there: Boolean) {
        val bus = connection ?: return
        watched = false
        if (there) {
            runCatching { register(bus, name) }.onFailure { System.err.println("Couldn't restore the tray icon: $it") }
        }
        if (!watched) onLost()
    }

    @Synchronized
    override fun label(openLabel: String, quitLabel: String) {
        if (labels == openLabel to quitLabel) return
        labels = openLabel to quitLabel
        menuChanged()
    }

    @Synchronized
    override fun update(face: TrayFace) {
        if (face == this.face) return
        this.face = face
        writeIcon()
        send { StatusNotifierItem.NewIcon(ITEM_PATH) }
        send { StatusNotifierItem.NewToolTip(ITEM_PATH) }
        menuChanged()
    }

    private fun menuChanged() {
        revision++
        send { DBusMenu.LayoutUpdated(MENU_PATH, UInt32(revision.toLong()), ROOT) }
    }

    private fun send(signal: () -> DBusSignal) {
        val bus = connection?.takeIf { installed && it.isConnected } ?: return
        runCatching { bus.sendMessage(signal()) }.onFailure { System.err.println("Couldn't update the tray: $it") }
    }

    /** A name for each picture: panels keep the ones they have read. */
    private val iconName: String get() = "goodpuppy-${face.points?.let(::shortPoints) ?: "paw"}-symbolic"

    private fun writeIcon() {
        val directory = icons ?: return
        val file = directory.resolve("$iconName.svg")
        if (Files.exists(file)) return
        runCatching {
            Files.writeString(file, symbolicSvg(face.points))
            file.toFile().deleteOnExit()
        }.onFailure { System.err.println("Couldn't draw the tray icon: $it") }
    }

    // There are no messages here; the notification server is the way to say something.
    override fun show(title: String, text: String, onClick: () -> Unit) = false

    override fun remove() {
        installed = false
        connection?.disconnect()
        connection = null
        icons?.toFile()?.let { directory ->
            directory.listFiles()?.forEach { it.delete() }
            directory.delete()
        }
        icons = null
    }

    private fun itemProperties(): Map<String, Variant<*>> {
        // A tooltip may be read as markup, and names are typed by users.
        val text = face.lines.joinToString("<br>") {
            it.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        }
        return mapOf(
            "Category" to Variant("ApplicationStatus"),
            "Id" to Variant("goodpuppy"),
            "Title" to Variant("GoodPuppy"),
            "Status" to Variant("Active"),
            "WindowId" to Variant(0),
            "IconThemePath" to Variant(icons?.toString().orEmpty()),
            "IconName" to Variant(iconName),
            "ToolTip" to Variant(ToolTip("", emptyList(), "GoodPuppy", text)),
            "ItemIsMenu" to Variant(false),
            "Menu" to Variant(DBusPath(MENU_PATH)),
        )
    }

    /** The menu's entries in order: the points, which can't be clicked, then what can. */
    private fun entries(): Map<Int, Map<String, Variant<*>>> = buildMap {
        // An underscore marks the next letter as a shortcut; doubled it is just an underscore.
        fun label(text: String) = "label" to Variant(text.replace("_", "__"))

        val lines = face.lines
        lines.forEachIndexed { index, line -> put(LINES + index, mapOf(label(line), "enabled" to Variant(false))) }
        if (lines.isNotEmpty()) put(SEPARATOR, mapOf("type" to Variant("separator")))
        val (open, quit) = labels
        put(OPEN, mapOf(label(open)))
        put(QUIT, mapOf(label(quit)))
    }

    private fun clicked(id: Int, kind: String) {
        if (kind != "clicked") return
        when (id) {
            OPEN -> onOpen()
            QUIT -> onQuit()
        }
    }

    /** Answers for an exported object's properties, which are all read only. */
    private abstract class ReadOnly(private val path: String, private val name: String) : Properties {
        protected abstract fun values(): Map<String, Variant<*>>

        override fun getObjectPath() = path

        @Suppress("UNCHECKED_CAST")
        override fun <A : Any?> Get(interfaceName: String, propertyName: String): A = (
            values()[propertyName].takeIf {
                interfaceName == name
            } ?: throw DBusExecutionException("No such property")
            )
            as A

        override fun <A : Any?> Set(interfaceName: String, propertyName: String, value: A) =
            throw DBusExecutionException("Read only")

        override fun GetAll(interfaceName: String): Map<String, Variant<*>> =
            if (interfaceName == name) values() else emptyMap()
    }

    private inner class Item :
        ReadOnly(ITEM_PATH, ITEM),
        StatusNotifierItem {
        override fun values() = itemProperties()

        override fun activate(x: Int, y: Int) = onOpen()

        override fun secondaryActivate(x: Int, y: Int) = onOpen()

        // The panel shows the menu itself.
        override fun contextMenu(x: Int, y: Int) = Unit

        override fun scroll(delta: Int, orientation: String) = Unit

        override fun activationToken(token: String) = Unit
    }

    private inner class Menu :
        ReadOnly(MENU_PATH, MENU),
        DBusMenu {
        override fun values(): Map<String, Variant<*>> = mapOf(
            "Version" to Variant(UInt32(3)),
            "TextDirection" to Variant("ltr"),
            "Status" to Variant("normal"),
        )

        // There is only one level, so the depth and the names asked for make no difference worth having.
        override fun layout(parent: Int, depth: Int, names: List<String>): LayoutReply<UInt32, MenuNode> {
            val entries = entries()
            val node = if (parent == ROOT) {
                val children = entries.map { (id, properties) -> Variant(MenuNode(id, properties, emptyList())) }
                MenuNode(ROOT, mapOf("children-display" to Variant("submenu")), children)
            } else {
                MenuNode(parent, entries[parent].orEmpty(), emptyList())
            }
            return LayoutReply(UInt32(revision.toLong()), node)
        }

        override fun groupProperties(ids: List<Int>, names: List<String>): List<MenuProperties> = entries().filterKeys {
            ids.isEmpty() || it in ids
        }.map { (id, properties) -> MenuProperties(id, properties) }

        override fun property(id: Int, name: String): Variant<*> =
            entries()[id]?.get(name) ?: throw DBusExecutionException("No such property")

        override fun event(id: Int, kind: String, data: Variant<*>, time: UInt32) = clicked(id, kind)

        override fun eventGroup(events: List<MenuEvent>): List<Int> {
            events.forEach { clicked(it.id, it.kind) }
            return emptyList()
        }

        override fun aboutToShow(id: Int) = false

        override fun aboutToShowGroup(ids: List<Int>) = ShowReply(emptyList<Int>(), emptyList<Int>())
    }
}
