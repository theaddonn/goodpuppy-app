package dev.theaddonn.goodpuppy.desktop.system

import dev.theaddonn.goodpuppy.desktop.Os
import dev.theaddonn.goodpuppy.platform.Note
import dev.theaddonn.goodpuppy.platform.NoteCategory
import dev.theaddonn.goodpuppy.platform.NotificationPlatform
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private object NoNotifications : NotificationPlatform {
    override suspend fun allowed() = false

    override fun setUp(
        names: Map<NoteCategory, String>,
        connectionName: String,
        approveLabel: String,
        rejectLabel: String,
    ) = Unit

    override fun post(note: Note) = Unit

    override fun cancel(tag: String) = Unit

    override fun cancelAll() = Unit
}

class DesktopPlatformTest : TemporaryHome() {
    private fun platform(os: Os, host: Host = host(), tray: Boolean = true) =
        DesktopPlatform(os, home, NoNotifications, tray, host) {}

    @Test
    fun namesTheSystem() {
        assertEquals(listOf("Linux", "Windows", "macOS"), Os.entries.map { platform(it).name })
    }

    @Test
    fun keepsTheTokenApartFromTheSettings() {
        val first = platform(Os.LINUX)
        first.store.set("settings", "s")
        first.secrets.set("session", "t")

        assertFalse("t" == platform(Os.LINUX).store.get("session"))
        assertEquals("t", platform(Os.LINUX).secrets.get("session"))
        assertPermissions("rw-------", home.resolve("session.properties"))
    }

    @Test
    fun opensUrlsWithTheSystemsOwnProgram() {
        val url = "https://example.org/?a=1&b=2"
        val expected = mapOf(
            Os.LINUX to listOf("xdg-open", url),
            Os.WINDOWS to listOf("rundll32", "url.dll,FileProtocolHandler", url),
            Os.MACOS to listOf("open", url),
        )
        for ((os, command) in expected) {
            val commands = FakeCommands()
            platform(os, host(commands = commands)).openUrl(url)
            assertEquals(listOf(command), commands.ran)
        }
    }

    @Test
    fun triesGioWhereThereIsNoXdgOpen() {
        val commands = FakeCommands { it.first() != "xdg-open" }

        platform(Os.LINUX, host(commands = commands)).openUrl("https://example.org")

        assertEquals(listOf("gio", "open", "https://example.org"), commands.ran.last())
    }

    @Test
    fun copiesButCannotShare() {
        var copied = ""
        val platform = platform(Os.LINUX, host(clipboard = { copied = it }))

        platform.copy("text")

        assertEquals("text", copied)
        assertFalse(platform.share("subject", "text"))
    }

    @Test
    fun offersNotificationSettingsOnlyWhereTheirProgramIsInstalled() {
        val bin = Files.createDirectory(home.resolve("bin"))
        val program = Files.createFile(bin.resolve("systemsettings"))
        permit(program, "rwx------")
        val path = "/nonexistent${File.pathSeparator}$bin"
        val commands = FakeCommands()
        fun on(desktop: String) =
            platform(Os.LINUX, host(mapOf("XDG_CURRENT_DESKTOP" to desktop, "PATH" to path), commands = commands))

        val kde = on("KDE")
        assertTrue(kde.desktop.let { it!!.hasNotificationSettings })
        kde.openNotificationSettings()
        assertEquals(listOf(listOf("systemsettings", "kcm_notifications")), commands.ran)

        // GNOME's program isn't there, and nobody knows what sway would open.
        for (other in listOf("ubuntu:GNOME", "sway", "")) {
            val platform = on(other)
            assertFalse(platform.desktop!!.hasNotificationSettings)
            platform.openNotificationSettings()
        }
        assertEquals(1, commands.ran.size)
    }

    @Test
    fun windowsAndMacAlwaysHaveNotificationSettings() {
        for (os in listOf(Os.WINDOWS, Os.MACOS)) {
            assertTrue(platform(os).desktop!!.hasNotificationSettings)
        }
    }

    @Test
    fun closingToTheTrayIsOnUntilSwitchedOff() {
        val options = platform(Os.LINUX).desktop!!
        assertTrue(options.canCloseToTray)
        assertTrue(options.closeToTray)

        options.closeToTray = false

        assertFalse(platform(Os.LINUX).desktop!!.closeToTray)
    }

    @Test
    fun nothingClosesToAMissingTray() {
        val options = platform(Os.LINUX, tray = false).desktop!!

        assertFalse(options.canCloseToTray)
        assertFalse(options.closeToTray)
    }
}
