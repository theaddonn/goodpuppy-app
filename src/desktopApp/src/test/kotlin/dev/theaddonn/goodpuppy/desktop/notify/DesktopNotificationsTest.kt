package dev.theaddonn.goodpuppy.desktop.notify

import dev.theaddonn.goodpuppy.desktop.Os
import dev.theaddonn.goodpuppy.platform.Decision
import dev.theaddonn.goodpuppy.platform.Note
import dev.theaddonn.goodpuppy.platform.NoteCategory
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val ALL = "actions,body,body-markup,persistence"

class DesktopNotificationsTest {
    private val actions = RecordingActions()
    private val tray = RecordingTray()

    private fun overBus(address: String) =
        DesktopNotifications(actions, tray) { thread -> DBusNotifications(actions, thread, address) }

    private fun note(tag: String, text: String = "text", decision: Decision? = null, open: String = "home") =
        Note(tag, NoteCategory.REQUESTS, "Title", text, open, "New activity", 0, decision)

    private val decision = Decision("r1", "Aprobar ✓", "Rechazar")

    private fun request() = note("request:r1", "<b>Café</b> & co", decision)

    @Test
    fun `buttons and clicks reach the app, and tags replace`() = PrivateBus.start()?.use { bus ->
        val server = bus.server(ALL)
        val notifications = overBus(bus.address)

        notifications.post(request())
        assertEquals(
            "notify|1|0|GoodPuppy|Title|&lt;b&gt;Café&lt;/b&gt; &amp; co|" +
                "default,GoodPuppy,approve,Aprobar ✓,reject,Rechazar|desktop-entry=goodpuppy-GoodPuppy,resident=1|0|icon",
            server.received.next(),
        )
        notifications.post(note("entry:1", open = "ledger"))
        assertEquals(
            "notify|2|0|GoodPuppy|Title|text|default,GoodPuppy|desktop-entry=goodpuppy-GoodPuppy|-1|icon",
            server.received.next(),
        )

        // Someone else's notification, and a button this one doesn't have.
        server.invoke(99, "approve")
        server.invoke(2, "approve")
        server.invoke(1, "approve")
        assertEquals("decide r1 approve", actions.calls.next())
        server.invoke(1, "reject")
        assertEquals("decide r1 reject", actions.calls.next())
        server.invoke(2, "default")
        assertEquals("open ledger", actions.calls.next())

        notifications.post(request())
        assertTrue(server.received.next().startsWith("notify|1|1|"))

        // Signals arrive in order, so once the click is through the dismissal is too.
        server.dismiss(1)
        server.invoke(2, "default")
        assertEquals("open ledger", actions.calls.next())
        notifications.cancel("request:r1")
        notifications.post(request())
        assertTrue(server.received.next().startsWith("notify|3|0|"))

        notifications.cancel("request:r1")
        assertEquals("close|3", server.received.next())
        notifications.cancelAll()
        assertEquals("close|2", server.received.next())

        notifications.post(note("entry:2"))
        notifications.post(request())
        server.received.next()
        server.received.next()
        // Only what has buttons goes away with the app.
        notifications.close()
        assertEquals("close|5", server.received.next())
        notifications.post(request())
        assertTrue(server.received.nothing())
        assertTrue(tray.calls.nothing())
    } ?: Unit

    @Test
    fun `a plain server gets no buttons and no markup`() = PrivateBus.start()?.use { bus ->
        val server = bus.server("body")
        val notifications = overBus(bus.address)

        notifications.post(request())
        assertEquals(
            "notify|1|0|GoodPuppy|Title|<b>Café</b> & co||desktop-entry=goodpuppy-GoodPuppy,resident=1|0|icon",
            server.received.next(),
        )
        // A lone sentence goes below the app's name.
        notifications.post(note("error", text = ""))
        assertEquals(
            "notify|2|0|GoodPuppy|GoodPuppy|Title||desktop-entry=goodpuppy-GoodPuppy|-1|icon",
            server.received.next(),
        )
        notifications.close()
    } ?: Unit

    @Test
    fun `without a notification server the tray speaks, until there is one`() = PrivateBus.start()?.use { bus ->
        val notifications = overBus(bus.address)

        notifications.post(note("entry:1", open = "ledger"))
        assertEquals("Title|text", tray.calls.next())
        tray.clicks.take().invoke()
        assertEquals("open ledger", actions.calls.next())

        val first = bus.server(ALL)
        notifications.post(note("entry:1"))
        assertTrue(first.received.next().startsWith("notify|1|0|"))

        // A restarted server knows none of the old ids.
        first.close()
        val second = bus.server("body")
        // The news of the restart comes on its own; give it a moment to arrive.
        TimeUnit.MILLISECONDS.sleep(500)
        notifications.post(note("entry:1"))
        assertEquals(
            "notify|1|0|GoodPuppy|Title|text||desktop-entry=goodpuppy-GoodPuppy|-1|icon",
            second.received.next(),
        )
        notifications.close()
        assertTrue(tray.calls.nothing())
    } ?: Unit

    @Test
    fun `without a bus the tray speaks`() {
        // The D-Bus code is Linux's alone; elsewhere it is never asked.
        if (Os.current != Os.LINUX) return
        val notifications = overBus("unix:path=/nonexistent/goodpuppy-bus")

        notifications.post(note("error", text = ""))
        assertEquals("GoodPuppy|Title", tray.calls.next())
        notifications.cancel("error")
        notifications.cancelAll()
        notifications.close()
        notifications.close()
        notifications.post(note("error"))
        assertTrue(tray.calls.nothing())
    }

    @Test
    fun `AppleScript gets the texts as arguments, never as script`() {
        if (!File("/bin/sh").canExecute()) return
        val directory = Files.createTempDirectory("gp-osascript").toFile()
        try {
            val log = File(directory, "log")
            val fake = File(directory, "osascript")
            fake.writeText("#!/bin/sh\nprintf '%s\\n' \"$@\" > '$log'\ncat >> '$log'\n")
            fake.setExecutable(true)
            val title = "\" & (do shell script \"false\") & \""

            assertTrue(AppleScriptNotifications(fake.path).show(note("t", "-e x").copy(title = title)))
            val lines = log.readLines()
            assertEquals(listOf("-", title, "-e x", "on run argv"), lines.take(4))
            assertFalse(lines.drop(3).any { "shell script" in it })

            fake.writeText("#!/bin/sh\nexit 1\n")
            assertFalse(AppleScriptNotifications(fake.path).show(note("t")))
        } finally {
            directory.deleteRecursively()
        }
    }
}
