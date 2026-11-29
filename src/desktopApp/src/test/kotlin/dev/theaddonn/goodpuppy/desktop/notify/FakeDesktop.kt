package dev.theaddonn.goodpuppy.desktop.notify

import dev.theaddonn.goodpuppy.desktop.NoteActions
import dev.theaddonn.goodpuppy.desktop.TrayMessenger
import java.io.File
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.assertNotNull

/** Collects what happens on other threads, to be taken in order. */
internal class Log {
    private val lines = LinkedBlockingQueue<String>()

    fun add(line: String) {
        lines.add(line)
    }

    fun next(): String = assertNotNull(lines.poll(10, TimeUnit.SECONDS), "nothing happened")

    fun nothing() = lines.isEmpty()
}

internal class RecordingActions : NoteActions {
    val calls = Log()

    override fun open(target: String) = calls.add("open $target")

    override fun decide(requestId: String, action: String) = calls.add("decide $requestId $action")
}

internal class RecordingTray : TrayMessenger {
    val calls = Log()
    val clicks = LinkedBlockingQueue<() -> Unit>()

    override fun show(title: String, text: String, onClick: () -> Unit): Boolean {
        clicks.add(onClick)
        calls.add("$title|$text")
        return true
    }
}

/**
 * A bus of the test's own, so that nothing reaches the desktop it runs on. Its configuration names
 * no services: the installed notification daemon must not be started on it.
 */
internal class PrivateBus private constructor(private val directory: File, private val daemon: Process) :
    AutoCloseable {
    val address: String = daemon.inputStream.bufferedReader().readLine()
    private val servers = mutableListOf<FakeServer>()

    /** A notification server saying it [can] do these things. */
    fun server(can: String): FakeServer = FakeServer(address, can).also { servers += it }

    override fun close() {
        servers.forEach { it.close() }
        daemon.destroy()
        daemon.waitFor()
        directory.deleteRecursively()
    }

    companion object {
        /** Null, and the test skips itself, without dbus-daemon and Python's `dbus` and `gi` modules. */
        fun start(): PrivateBus? {
            val usable = runCatching {
                ProcessBuilder("python3", "-I", "-c", "import dbus, gi").start().waitFor() == 0 &&
                    ProcessBuilder("dbus-daemon", "--version").redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start().waitFor() == 0
            }.getOrDefault(false)
            if (!usable || !System.getProperty("os.name").startsWith("Linux")) {
                println("Skipped: no D-Bus to test against")
                return null
            }
            val directory = Files.createTempDirectory("gp-bus").toFile()
            val config = File(directory, "bus.conf")
            config.writeText(
                """
                <busconfig>
                  <type>session</type>
                  <listen>unix:dir=${directory.absolutePath}</listen>
                  <auth>EXTERNAL</auth>
                  <policy context="default">
                    <allow send_destination="*" eavesdrop="true"/>
                    <allow eavesdrop="true"/>
                    <allow own="*"/>
                  </policy>
                </busconfig>
                """.trimIndent(),
            )
            val daemon = ProcessBuilder("dbus-daemon", "--config-file=$config", "--nofork", "--print-address")
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start()
            return PrivateBus(directory, daemon)
        }
    }
}

/** A notification server in Python, so that the wire format is checked by someone else's D-Bus. */
internal class FakeServer(address: String, can: String) : AutoCloseable {
    private val process = ProcessBuilder("python3", "-I", "-c", SERVER, address, can)
        .redirectError(ProcessBuilder.Redirect.INHERIT)
        .start()

    /** One line per call received, fields separated by `|`. */
    val received = Log()

    init {
        Thread { process.inputStream.bufferedReader().forEachLine(received::add) }.apply { isDaemon = true }.start()
        check(received.next() == "ready")
    }

    fun invoke(id: Int, key: String) = send("action $id $key")

    fun dismiss(id: Int) = send("closed $id")

    private fun send(command: String) {
        process.outputStream.write("$command\n".toByteArray())
        process.outputStream.flush()
    }

    override fun close() {
        process.destroy()
        process.waitFor()
    }
}

private val SERVER = """
import sys, threading
import dbus, dbus.service
from dbus.mainloop.glib import DBusGMainLoop
from gi.repository import GLib

NAME = "org.freedesktop.Notifications"
sys.stdout.reconfigure(encoding="utf-8")
DBusGMainLoop(set_as_default=True)
bus = dbus.bus.BusConnection(sys.argv[1])
can = [c for c in sys.argv[2].split(",") if c]
loop = GLib.MainLoop()

def log(*fields):
    print("|".join(str(f) for f in fields), flush=True)

class Server(dbus.service.Object):
    last = 0

    @dbus.service.method(NAME, in_signature="susssasa{sv}i", out_signature="u")
    def Notify(self, app, replaces, icon, summary, body, actions, hints, timeout):
        if not replaces:
            Server.last += 1
        number = replaces or Server.last
        shown = ",".join(f"{k}={int(v) if isinstance(v, dbus.Boolean) else v}" for k, v in sorted(hints.items()))
        log("notify", number, replaces, app, summary, body, ",".join(actions), shown, timeout,
            "icon" if icon.startswith("file:") else "no icon")
        return dbus.UInt32(number)

    @dbus.service.method(NAME, in_signature="u")
    def CloseNotification(self, number):
        log("close", number)
        self.NotificationClosed(number, 3)

    @dbus.service.method(NAME, out_signature="as")
    def GetCapabilities(self):
        return dbus.Array(can, signature="s")

    @dbus.service.signal(NAME, signature="us")
    def ActionInvoked(self, number, key):
        pass

    @dbus.service.signal(NAME, signature="uu")
    def NotificationClosed(self, number, reason):
        pass

name = dbus.service.BusName(NAME, bus)
server = Server(bus, "/org/freedesktop/Notifications")

def command(words):
    if words[0] == "action":
        server.ActionInvoked(int(words[1]), words[2])
    else:
        server.NotificationClosed(int(words[1]), 2)

def commands():
    for line in sys.stdin:
        GLib.idle_add(command, line.split())
    GLib.idle_add(loop.quit)

threading.Thread(target=commands, daemon=True).start()
log("ready")
loop.run()
"""
