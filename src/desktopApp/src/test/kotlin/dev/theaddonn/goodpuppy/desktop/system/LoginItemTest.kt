package dev.theaddonn.goodpuppy.desktop.system

import dev.theaddonn.goodpuppy.desktop.Os
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LoginItemTest : TemporaryHome() {
    private val autostart = home.resolve(".config/autostart/goodpuppy.desktop")
    private val agent = home.resolve("Library/LaunchAgents/dev.theaddonn.goodpuppy.plist")

    @Test
    fun isOnlyForAnInstalledApp() {
        for (os in Os.entries) {
            val commands = FakeCommands()
            val item = LoginItem(os, host(commands = commands))
            assertFalse(item.available)

            item.enabled = true

            assertFalse(item.enabled)
            assertTrue(commands.ran.isEmpty())
        }
        assertFalse(Files.exists(autostart))
        assertFalse(Files.exists(agent))
    }

    @Test
    fun linuxWritesAnAutostartEntry() {
        val item = LoginItem(Os.LINUX, host(appPath = "/opt/goodpuppy/bin/GoodPuppy"))
        assertFalse(item.enabled)

        item.enabled = true

        assertTrue(item.enabled)
        val lines = Files.readAllLines(autostart)
        assertEquals("[Desktop Entry]", lines.first())
        assertTrue("Exec=\"/opt/goodpuppy/bin/GoodPuppy\" --background" in lines)
        assertTrue("TryExec=/opt/goodpuppy/bin/GoodPuppy" in lines)

        item.enabled = false

        assertFalse(item.enabled)
        assertFalse(Files.exists(autostart))
    }

    @Test
    fun linuxEscapesAnAwkwardPath() {
        val item = LoginItem(Os.LINUX, host(appPath = """/home/a b/50% $1 \x/GoodPuppy"""))

        item.enabled = true

        val lines = Files.readAllLines(autostart)
        assertTrue("""Exec="/home/a b/50%% \\$1 \\\\x/GoodPuppy" --background""" in lines, "$lines")
        assertTrue("""TryExec=/home/a b/50% $1 \\x/GoodPuppy""" in lines, "$lines")
        assertTrue(item.enabled)
    }

    @Test
    fun linuxNoticesAnEntrySwitchedOffElsewhere() {
        val item = LoginItem(Os.LINUX, host(appPath = "/opt/goodpuppy/bin/GoodPuppy"))
        for (line in listOf("Hidden=true", "X-GNOME-Autostart-enabled=false")) {
            item.enabled = true
            Files.writeString(autostart, Files.readString(autostart) + line + "\n")
            assertFalse(item.enabled, line)
        }
        // An entry left by an installation somewhere else doesn't start this one.
        item.enabled = true
        assertFalse(LoginItem(Os.LINUX, host(appPath = "/usr/bin/GoodPuppy")).enabled)
    }

    @Test
    fun linuxHonoursTheConfigDirectory() {
        val config = home.resolve("config")

        LoginItem(Os.LINUX, host(mapOf("XDG_CONFIG_HOME" to "$config"), "/opt/GoodPuppy")).enabled = true

        assertTrue(Files.exists(config.resolve("autostart/goodpuppy.desktop")))
    }

    @Test
    fun macWritesALaunchAgent() {
        val item = LoginItem(Os.MACOS, host(appPath = "/Applications/Good & <Puppy>.app/Contents/MacOS/GoodPuppy"))

        item.enabled = true

        assertTrue(item.enabled)
        val plist = Files.readString(agent)
        assertTrue("<string>/Applications/Good &amp; &lt;Puppy&gt;.app/Contents/MacOS/GoodPuppy</string>" in plist)
        assertTrue("<string>--background</string>" in plist)
        assertTrue("<key>RunAtLoad</key>" in plist)

        item.enabled = false

        assertFalse(item.enabled)
    }

    @Test
    fun windowsUsesTheRunKey() {
        val commands = FakeCommands()
        val app = """C:\Program Files\GoodPuppy\GoodPuppy.exe"""
        val item = LoginItem(Os.WINDOWS, host(appPath = app, commands = commands))

        item.enabled = true
        item.enabled = false
        assertTrue(item.enabled)

        val key = """HKCU\Software\Microsoft\Windows\CurrentVersion\Run"""
        val value = """\"C:\Program Files\GoodPuppy\GoodPuppy.exe\" --background"""
        assertEquals(
            listOf(
                listOf("reg", "add", key, "/v", "GoodPuppy", "/t", "REG_SZ", "/d", value, "/f"),
                listOf("reg", "delete", key, "/v", "GoodPuppy", "/f"),
                listOf("reg", "query", key, "/v", "GoodPuppy"),
            ),
            commands.ran,
        )
    }
}
