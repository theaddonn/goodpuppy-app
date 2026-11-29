package dev.theaddonn.goodpuppy.desktop.notify

import dev.theaddonn.goodpuppy.desktop.DESKTOP_ENTRY
import dev.theaddonn.goodpuppy.desktop.NoteActions
import dev.theaddonn.goodpuppy.platform.Note
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBus
import org.freedesktop.dbus.interfaces.DBusSigHandler
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executor

private const val BUS_NAME = "org.freedesktop.Notifications"
private const val BUS_PATH = "/org/freedesktop/Notifications"

/** The key the specification gives to a click on the notification itself. */
private const val CLICK = "default"

/** The action ids are the ones the server's `redemptions/decide` takes. */
private const val APPROVE = "approve"
private const val REJECT = "reject"

private const val EXPIRE_NEVER = 0
private const val EXPIRE_AS_SERVER_LIKES = -1

/** Linux: the desktop's notification server, over the session bus. */
internal class DBusNotifications(
    private val actions: NoteActions,
    /** The thread that calls in here; signals are moved over to it. */
    private val thread: Executor,
    /** Null for the session bus. */
    private val address: String? = null,
) : NativeNotifications {
    private var connection: DBusConnection? = null
    private var capabilities: List<String>? = null

    /** What the server still knows about, by its ids. */
    private val posted = mutableMapOf<UInt32, Note>()

    override fun show(note: Note): Boolean {
        val server = server(connect())
        val can = capabilities ?: server.capabilities().also { capabilities = it }
        val replaced = idOf(note.tag)
        val decision = note.decision
        val buttons = buildList {
            if ("actions" !in can) return@buildList
            addAll(listOf(CLICK, APP_NAME))
            if (decision != null) addAll(listOf(APPROVE, decision.approveLabel, REJECT, decision.rejectLabel))
        }
        // Resident: if deciding fails (offline, say) the buttons stay; success cancels the notification.
        val hints = buildMap<String, Variant<*>> {
            // Whose notification this is, so the desktop can offer its settings for the app.
            put("desktop-entry", Variant(DESKTOP_ENTRY))
            if (decision != null) put("resident", Variant(true))
        }
        val id = server.post(
            APP_NAME,
            replaced ?: UInt32(0),
            icon,
            note.heading,
            // Names, reasons and reward titles are typed by users.
            if ("body-markup" in can) escapeMarkup(note.body) else note.body,
            buttons,
            hints,
            if (decision != null) EXPIRE_NEVER else EXPIRE_AS_SERVER_LIKES,
        )
        replaced?.let { posted.remove(it) }
        posted[id] = note
        return true
    }

    override fun cancel(tag: String) {
        idOf(tag)?.let(::withdraw)
    }

    override fun cancelAll() = posted.keys.toList().forEach(::withdraw)

    // Buttons do nothing once the app is gone; the rest may stay to be read.
    override fun close() {
        posted.filterValues { it.decision != null }.keys.toList().forEach(::withdraw)
        connection?.disconnect()
        connection = null
    }

    private fun connect(): DBusConnection {
        connection?.let {
            if (it.isConnected) return it
            it.disconnect()
            connection = null
            forget()
        }
        val builder = address?.let { DBusConnectionBuilder.forAddress(it) } ?: DBusConnectionBuilder.forSessionBus()
        val bus = builder.withShared(false).build()
        try {
            listen(bus)
        } catch (e: Exception) {
            bus.disconnect()
            throw e
        }
        connection = bus
        return bus
    }

    private fun listen(bus: DBusConnection) {
        bus.addSigHandler(
            FreedesktopNotifications.ActionInvoked::class.java,
            DBusSigHandler { signal -> thread.execute { invoked(signal.id, signal.key) } },
        )
        bus.addSigHandler(
            FreedesktopNotifications.NotificationClosed::class.java,
            DBusSigHandler { signal -> thread.execute { posted.remove(signal.id) } },
        )
        // A new server numbers from the start again: old ids would hit other apps' notifications.
        bus.addSigHandler(
            DBus.NameOwnerChanged::class.java,
            DBusSigHandler { signal ->
                if (signal.name == BUS_NAME && signal.oldOwner.isNotEmpty()) thread.execute { forget() }
            },
        )
    }

    // Signals are broadcast, so most ids that arrive here may well be other apps'.
    private fun invoked(id: UInt32, key: String) {
        val note = posted[id] ?: return
        when (key) {
            CLICK -> actions.open(note.open)
            APPROVE, REJECT -> note.decision?.let { actions.decide(it.requestId, key) }
        }
    }

    private fun forget() {
        posted.clear()
        capabilities = null
    }

    private fun idOf(tag: String): UInt32? = posted.entries.firstOrNull { it.value.tag == tag }?.key

    private fun withdraw(id: UInt32) {
        posted.remove(id)
        val bus = connection ?: return
        // Some servers answer with an error for a notification that is already gone.
        runCatching { server(bus).withdraw(id) }
    }

    private fun server(bus: DBusConnection): FreedesktopNotifications =
        bus.getRemoteObject(BUS_NAME, BUS_PATH, FreedesktopNotifications::class.java, true)

    private fun escapeMarkup(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** The server reads the icon itself, so it has to be a file. */
    private val icon: String by lazy {
        runCatching {
            val file = Files.createTempFile("goodpuppy-", ".png")
            file.toFile().deleteOnExit()
            javaClass.getResourceAsStream("/icon.png")!!.use {
                Files.copy(it, file, StandardCopyOption.REPLACE_EXISTING)
            }
            file.toUri().toString()
        }.getOrDefault("")
    }
}
