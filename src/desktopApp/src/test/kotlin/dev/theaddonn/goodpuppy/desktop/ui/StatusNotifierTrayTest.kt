package dev.theaddonn.goodpuppy.desktop.ui

import dev.theaddonn.goodpuppy.desktop.notify.Log
import dev.theaddonn.goodpuppy.desktop.notify.PrivateBus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The desktop's half of a tray, in Python, so that the wire format is checked by someone else's D-Bus. */
private class FakePanel(address: String, host: Boolean = true) : AutoCloseable {
    private val process = ProcessBuilder("python3", "-I", "-c", PANEL, address, if (host) "host" else "")
        .redirectError(ProcessBuilder.Redirect.INHERIT)
        .start()

    /** One line per thing seen, fields separated by `|`. */
    val seen = Log()

    init {
        Thread { process.inputStream.bufferedReader().forEachLine(seen::add) }.apply { isDaemon = true }.start()
        check(seen.next() == "ready")
    }

    fun send(command: String) {
        process.outputStream.write("$command\n".toByteArray())
        process.outputStream.flush()
    }

    override fun close() {
        process.destroy()
        process.waitFor()
    }
}

private val PANEL = """
import sys, threading
import dbus, dbus.service
from dbus.mainloop.glib import DBusGMainLoop
from gi.repository import GLib

NAME = "org.kde.StatusNotifierWatcher"
ITEM, MENU = "org.kde.StatusNotifierItem", "com.canonical.dbusmenu"
sys.stdout.reconfigure(encoding="utf-8")
DBusGMainLoop(set_as_default=True)
bus = dbus.bus.BusConnection(sys.argv[1])
loop = GLib.MainLoop()
items = []

def log(*fields):
    print("|".join(str(f) for f in fields), flush=True)

class Watcher(dbus.service.Object):
    @dbus.service.method(NAME, in_signature="s")
    def RegisterStatusNotifierItem(self, service):
        items.append(service)
        log("registered")

    @dbus.service.method(dbus.PROPERTIES_IFACE, in_signature="ss", out_signature="v")
    def Get(self, interface, prop):
        return dbus.Boolean(sys.argv[2] == "host", variant_level=1)

def signal(*args, member=None):
    log("signal", member)

for interface in (ITEM, MENU):
    bus.add_signal_receiver(signal, dbus_interface=interface, member_keyword="member")

def item(path, interface):
    return dbus.Interface(bus.get_object(items[-1], path, introspect=False), interface)

def command(words):
    if words[0] == "read":
        p = item("/StatusNotifierItem", dbus.PROPERTIES_IFACE).GetAll(ITEM)
        name = str(p["IconName"])
        with open(f"{p['IconThemePath']}/{name}.svg") as f:
            drawn = "svg" if "ColorScheme-Text" in f.read() else "?"
        one = item("/StatusNotifierItem", dbus.PROPERTIES_IFACE).Get(ITEM, "Id")
        log("item", one, p["Status"], name, drawn, p["ToolTip"][3], p["Menu"])
    elif words[0] == "menu":
        revision, (root, _, children) = item("/MenuBar", MENU).GetLayout(0, -1, dbus.Array([], signature="s"))
        shown = []
        for number, properties, _ in children:
            label = properties.get("label", properties.get("type", ""))
            shown.append(f"{number}:{label}" + ("" if properties.get("enabled", True) else " (off)"))
        log("menu", *shown)
    elif words[0] == "open":
        menu = item("/MenuBar", MENU)
        nothing = dbus.Array([], signature="s")
        known = [int(n) for n, _ in menu.GetGroupProperties(dbus.Array([], signature="i"), nothing)]
        changed, unknown = menu.AboutToShowGroup(dbus.Array([0], signature="i"))
        version = item("/MenuBar", dbus.PROPERTIES_IFACE).Get(MENU, "Version")
        log("opened", known, bool(menu.AboutToShow(0)), len(changed), len(unknown), menu.GetProperty(2, "label"), version)
    elif words[0] == "group":
        click = dbus.Struct((1, "clicked", dbus.Int32(0, variant_level=1), dbus.UInt32(0)), signature="isvu")
        item("/MenuBar", MENU).EventGroup(dbus.Array([click], signature="(isvu)"))
    elif words[0] == "click":
        item("/MenuBar", MENU).Event(int(words[1]), "clicked", dbus.Int32(0, variant_level=1), dbus.UInt32(0))
    elif words[0] == "activate":
        item("/StatusNotifierItem", ITEM).Activate(10, 20)
    elif words[0] == "restart":
        bus.release_name(NAME)
        bus.request_name(NAME)
    elif words[0] == "leave":
        bus.release_name(NAME)

def commands():
    for line in sys.stdin:
        GLib.idle_add(command, line.split())
    GLib.idle_add(loop.quit)

bus.request_name(NAME)
watcher = Watcher(bus, "/StatusNotifierWatcher")
threading.Thread(target=commands, daemon=True).start()
log("ready")
loop.run()
"""

class StatusNotifierTrayTest {
    private val calls = Log()

    private fun tray(address: String) =
        StatusNotifierTray({ calls.add("open") }, { calls.add("quit") }, { calls.add("lost") }, address)

    /** The next line from the panel that isn't about a signal. */
    private fun FakePanel.answer(): String {
        var line = seen.next()
        while (line.startsWith("signal|")) line = seen.next()
        return line
    }

    @Test
    fun `the panel gets the points, a menu and the clicks`() = PrivateBus.start()?.use { bus ->
        FakePanel(bus.address).use { panel ->
            val tray = tray(bus.address)
            tray.label("Open_it", "Quit")
            assertTrue(tray.install())
            assertTrue(tray.available)
            assertEquals("registered", panel.answer())

            panel.send("read")
            assertEquals("item|goodpuppy|Active|goodpuppy-paw-symbolic|svg||/MenuBar", panel.answer())
            panel.send("menu")
            assertEquals("menu|1:Open__it|2:Quit", panel.answer())

            tray.update(TrayFace(105, listOf("<Luna>: 105 PuppyPoints")))
            val signals = List(3) { panel.seen.next() }.toSet()
            assertEquals(setOf("signal|NewIcon", "signal|NewToolTip", "signal|LayoutUpdated"), signals)
            panel.send("read")
            assertEquals(
                "item|goodpuppy|Active|goodpuppy-105-symbolic|svg|&lt;Luna&gt;: 105 PuppyPoints|/MenuBar",
                panel.answer(),
            )
            panel.send("menu")
            assertEquals("menu|100:<Luna>: 105 PuppyPoints (off)|3:separator|1:Open__it|2:Quit", panel.answer())

            panel.send("activate")
            assertEquals("open", calls.next())
            panel.send("click 100")
            panel.send("click 2")
            assertEquals("quit", calls.next())
            panel.send("click 1")
            assertEquals("open", calls.next())
            panel.send("group")
            assertEquals("open", calls.next())
            // What a panel may ask as the menu opens.
            panel.send("open")
            assertEquals("opened|[100, 3, 1, 2]|False|0|0|Quit|3", panel.answer())
            assertFalse(tray.show("title", "text") {}, "there are no messages here")
            tray.remove()
            assertFalse(tray.available)
        }
    } ?: Unit

    @Test
    fun `a new watcher is told again, and losing it is reported`() = PrivateBus.start()?.use { bus ->
        FakePanel(bus.address).use { panel ->
            val tray = tray(bus.address)
            assertTrue(tray.install())
            assertEquals("registered", panel.answer())

            panel.send("restart")
            // Gone for a moment, then back.
            assertEquals("lost", calls.next())
            assertEquals("registered", panel.answer())
            panel.send("leave")
            assertEquals("lost", calls.next())
            assertFalse(tray.available)
            tray.remove()
        }
    } ?: Unit

    @Test
    fun `there is no tray without something to show it`() = PrivateBus.start()?.use { bus ->
        val tray = tray(bus.address)
        assertFalse(tray.install(), "no watcher")
        FakePanel(bus.address, host = false).use {
            assertFalse(tray.install(), "no host")
        }
        tray.remove()
    } ?: Unit
}

class PreferredTrayTest {
    private class FakeTray(private var failures: Int) : Tray {
        val log = mutableListOf<String>()
        override var available = false

        override fun install(patience: Duration): Boolean {
            available = failures-- <= 0
            return available
        }

        override fun label(openLabel: String, quitLabel: String) {
            log += openLabel
        }

        override fun update(face: TrayFace) {
            log += "${face.points}"
        }

        override fun show(title: String, text: String, onClick: () -> Unit) = true

        override fun remove() {
            log += "removed"
        }
    }

    @Test
    fun `waits for the first, and keeps what it was told before`() {
        val first = FakeTray(failures = 2)
        val second = FakeTray(failures = 0)
        val tray = PreferredTray(first, second)
        tray.label("Open", "Quit")
        tray.update(TrayFace(3))
        assertTrue(tray.install(10.seconds))
        assertEquals(listOf("Open", "3"), first.log)
        assertTrue(tray.available)
    }

    @Test
    fun `makes do with the second`() {
        val first = FakeTray(failures = Int.MAX_VALUE)
        val second = FakeTray(failures = 0)
        val tray = PreferredTray(first, second)
        assertTrue(tray.install())
        tray.update(TrayFace(7))
        assertEquals(listOf("removed"), first.log)
        assertEquals("7", second.log.last())
        assertFalse(PreferredTray(FakeTray(1), FakeTray(1)).install())
    }
}
