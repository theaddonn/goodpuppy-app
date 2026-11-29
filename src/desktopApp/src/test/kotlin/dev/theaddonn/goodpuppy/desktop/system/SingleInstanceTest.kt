package dev.theaddonn.goodpuppy.desktop.system

import java.io.DataOutputStream
import java.net.InetAddress
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** A first copy in a process of its own, which prints what later copies hand it. */
object FirstCopy {
    @JvmStatic
    fun main(args: Array<String>) {
        SingleInstance.acquire(Path.of(args[0]), emptyList()) { println(it.joinToString("|")) } ?: return
        println("ready")
        Thread.sleep(60_000)
    }
}

class SingleInstanceTest : TemporaryHome() {
    private val received = LinkedBlockingQueue<List<String>>()
    private val address = home.resolve("instance.address")

    private fun next() = received.poll(5, TimeUnit.SECONDS)

    @Test
    fun aSecondCopyHandsItsArgumentsToTheFirst() {
        val first = assertNotNull(SingleInstance.acquire(home, emptyList(), received::add))
        first.use {
            val args = listOf("--background", "goodpuppy://join?c=A B\nñ")

            assertNull(SingleInstance.acquire(home, args) {})

            assertEquals(args, next())
            assertPermissions("rw-------", address)
            assertPermissions("rw-------", home.resolve("instance.lock"))
        }
    }

    @Test
    fun aCallerWithoutTheTokenIsIgnored() {
        assertNotNull(SingleInstance.acquire(home, emptyList(), received::add)).use {
            val port = Files.readAllLines(address).first().toInt()
            Socket(InetAddress.getLoopbackAddress(), port).use { socket ->
                val output = DataOutputStream(socket.getOutputStream())
                output.write(ByteArray(32))
                output.writeInt(1)
                output.writeUTF("intruder")
                // Closed without an answer.
                assertEquals(-1, runCatching { socket.getInputStream().read() }.getOrDefault(-1))
            }

            // Still listening to those who may.
            SingleInstance.acquire(home, listOf("owner")) {}
            assertEquals(listOf("owner"), next())
            assertNull(received.poll())
        }
    }

    @Test
    fun closingLetsTheNextCopyRun() {
        assertNotNull(SingleInstance.acquire(home, emptyList()) {}).close()

        assertNotNull(SingleInstance.acquire(home, emptyList()) {}).close()
    }

    @Test
    fun survivesACrashedFirstCopy() {
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val child = ProcessBuilder(
            java,
            "-cp",
            System.getProperty("java.class.path"),
            FirstCopy::class.java.name,
            home.toString(),
        ).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        try {
            val lines = child.inputStream.bufferedReader()
            assertEquals("ready", lines.readLine())

            assertNull(SingleInstance.acquire(home, listOf("a", "b")) {})
            assertEquals("a|b", lines.readLine())

            child.destroyForcibly().waitFor()
            // Its address file is still there, and now points nowhere.
            assertNotNull(SingleInstance.acquire(home, emptyList(), received::add)).use {
                assertNull(SingleInstance.acquire(home, listOf("again")) {})
                assertEquals(listOf("again"), next())
            }
        } finally {
            child.destroyForcibly()
        }
    }
}
