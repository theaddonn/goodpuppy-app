package dev.theaddonn.goodpuppy.desktop.system

import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class FileStoreTest : TemporaryHome() {
    private val file = home.resolve("store.properties")
    private val temporary = home.resolve("store.properties.tmp")

    @Test
    fun keepsAnyStringAcrossRestarts() {
        val value = "{\"name\": \"Señorita \\ 🐶\"}\nsecond line = # !"
        FileStore(file).set("a key: =", value)

        assertEquals(value, FileStore(file).get("a key: ="))
        assertNull(FileStore(file).get("other"))
    }

    @Test
    fun onlyTheOwnerCanReadTheFile() {
        // A leftover that others can read must not lend the new file its permissions.
        Files.createFile(temporary)
        permit(temporary, "rw-r--r--")

        FileStore(file).set("token", "secret")

        assertPermissions("rw-------", file)
        assertFalse(Files.exists(temporary))
    }

    @Test
    fun removingTheLastValueRemovesTheFile() {
        val store = FileStore(file)
        store.set("token", "secret")
        Files.writeString(temporary, "token=secret")

        store.set("token", null)

        assertFalse(Files.exists(file))
        assertFalse(Files.exists(temporary))
        assertNull(store.get("token"))
    }

    @Test
    fun aCorruptFileCountsAsEmptyAndIsReplaced() {
        Files.writeString(file, "token=\\uZZZZ")

        val store = FileStore(file)
        assertNull(store.get("token"))
        store.set("token", "new")

        assertEquals("new", FileStore(file).get("token"))
    }

    @Test
    fun aFailedWriteKeepsTheValueInMemory() {
        val store = FileStore(home.resolve("missing/store.properties"))

        store.set("key", "value")

        assertEquals("value", store.get("key"))
    }

    @Test
    fun writersOnSeveralThreadsLoseNothing() {
        val store = FileStore(file)
        (0 until 4).map { writer ->
            thread { repeat(25) { store.set("$writer-$it", "$it") } }
        }.forEach { it.join() }

        val reread = FileStore(file)
        repeat(4) { writer -> repeat(25) { assertEquals("$it", reread.get("$writer-$it")) } }
    }
}
