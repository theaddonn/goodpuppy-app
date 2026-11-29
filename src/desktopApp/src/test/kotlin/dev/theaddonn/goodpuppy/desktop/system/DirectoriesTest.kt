package dev.theaddonn.goodpuppy.desktop.system

import dev.theaddonn.goodpuppy.desktop.Os
import kotlin.test.Test
import kotlin.test.assertEquals

class DirectoriesTest : TemporaryHome() {
    @Test
    fun followsEachSystemsConvention() {
        assertEquals(home.resolve(".local/share/goodpuppy"), dataDirectory(Os.LINUX, false, host()))
        assertEquals(home.resolve("AppData/Roaming/GoodPuppy"), dataDirectory(Os.WINDOWS, false, host()))
        assertEquals(home.resolve("Library/Application Support/GoodPuppy"), dataDirectory(Os.MACOS, false, host()))
    }

    @Test
    fun takesAbsoluteDirectoriesFromTheEnvironment() {
        val data = home.resolve("data")
        val roaming = home.resolve("roaming")
        val host = host(mapOf("XDG_DATA_HOME" to "$data", "APPDATA" to "$roaming"))

        assertEquals(data.resolve("goodpuppy"), dataDirectory(Os.LINUX, false, host))
        assertEquals(roaming.resolve("GoodPuppy"), dataDirectory(Os.WINDOWS, false, host))
    }

    @Test
    fun ignoresRelativeAndEmptyVariables() {
        for (value in listOf("", "relative")) {
            val host = host(mapOf("XDG_DATA_HOME" to value))
            assertEquals(home.resolve(".local/share/goodpuppy"), dataDirectory(Os.LINUX, false, host))
        }
    }

    @Test
    fun aDevRunHasItsOwn() {
        assertEquals(home.resolve(".local/share/goodpuppy-dev"), dataDirectory(Os.LINUX, true, host()))
        assertEquals(home.resolve("AppData/Roaming/GoodPuppy-dev"), dataDirectory(Os.WINDOWS, true, host()))
    }

    @Test
    fun isClosedToOtherUsers() {
        val directory = dataDirectory(Os.LINUX, false, host())
        assertPermissions("rwx------", directory)

        permit(directory, "rwxr-xr-x")
        dataDirectory(Os.LINUX, false, host())

        assertPermissions("rwx------", directory)
    }
}
