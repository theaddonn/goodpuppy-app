package dev.theaddonn.goodpuppy.desktop.system

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.HexFormat
import kotlin.concurrent.thread

private const val TOKEN_BYTES = 32
private const val MAX_ARGUMENTS = 64
private const val ACCEPTED = 1
private const val TIMEOUT_MS = 2_000

/**
 * Two running copies would notify twice and overwrite each other's settings.
 *
 * Who runs is decided by a file lock, which the system releases however the process ends, so a crash
 * leaves nothing to clean up. The running copy listens on a loopback port. Any user of the machine can
 * connect to that, so a caller must know a token from a file that only the owner can read.
 */
object SingleInstance {
    /**
     * Null if another copy already runs; it has then been handed [args]. Otherwise later copies
     * call [onActivate] with theirs, on any thread, until the result is closed.
     */
    fun acquire(dataDirectory: Path, args: List<String>, onActivate: (List<String>) -> Unit): AutoCloseable? {
        val options = setOf(StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        val lockFile = dataDirectory.resolve("instance.lock")
        val channel = FileChannel.open(lockFile, options, *ownerOnly(lockFile))
        val address = dataDirectory.resolve("instance.address")
        // The other copy may still be starting, or just quitting.
        val deadline = System.nanoTime() + 5_000_000_000
        do {
            if (lock(channel)) return listen(channel, address, onActivate)
            if (handOver(address, args)) break
            Thread.sleep(100)
        } while (System.nanoTime() < deadline)
        // Even a copy that doesn't answer is still a running copy.
        channel.close()
        return null
    }

    private fun lock(channel: FileChannel): Boolean = try {
        channel.tryLock() != null
    } catch (e: OverlappingFileLockException) {
        false
    } catch (e: IOException) {
        // A file system without locks: running unguarded is better than not running.
        true
    }

    private fun listen(channel: FileChannel, address: Path, onActivate: (List<String>) -> Unit): AutoCloseable {
        val server = ServerSocket()
        try {
            // A crashed copy's address must not be taken for ours.
            Files.deleteIfExists(address)
            server.bind(InetSocketAddress(InetAddress.getLoopbackAddress(), 0))
            val token = ByteArray(TOKEN_BYTES).also { SecureRandom().nextBytes(it) }
            writeAtomically(address, "${server.localPort}\n${HexFormat.of().formatHex(token)}".toByteArray())
            thread(name = "single-instance", isDaemon = true) { serve(server, token, onActivate) }
        } catch (e: IOException) {
            // Still the only copy; later ones just can't bring it forward.
            System.err.println("Can't listen for other copies: $e")
            server.close()
        }
        return AutoCloseable {
            server.close()
            Files.deleteIfExists(address)
            // Releases the lock. The lock file stays: removing it would let two copies lock two files.
            channel.close()
        }
    }

    private fun serve(server: ServerSocket, token: ByteArray, onActivate: (List<String>) -> Unit) {
        while (!server.isClosed) {
            val args = try {
                server.accept().use { receive(it, token) }
            } catch (e: IOException) {
                null
            } ?: continue
            runCatching { onActivate(args) }.onFailure { it.printStackTrace() }
        }
    }

    /** The arguments another copy sent, or null if the caller doesn't know the token. */
    private fun receive(socket: Socket, token: ByteArray): List<String>? {
        socket.soTimeout = TIMEOUT_MS
        val input = DataInputStream(socket.getInputStream().buffered())
        if (!MessageDigest.isEqual(input.readNBytes(TOKEN_BYTES), token)) return null
        val count = input.readInt()
        if (count !in 0..MAX_ARGUMENTS) return null
        val args = List(count) { input.readUTF() }
        socket.getOutputStream().write(ACCEPTED)
        return args
    }

    private fun handOver(address: Path, args: List<String>): Boolean = try {
        val (port, token) = Files.readAllLines(address)
        Socket().use { socket ->
            socket.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port.toInt()), TIMEOUT_MS)
            socket.soTimeout = TIMEOUT_MS
            val output = DataOutputStream(socket.getOutputStream().buffered())
            output.write(HexFormat.of().parseHex(token))
            val sent = args.take(MAX_ARGUMENTS)
            output.writeInt(sent.size)
            sent.forEach(output::writeUTF)
            output.flush()
            socket.getInputStream().read() == ACCEPTED
        }
    } catch (e: IOException) {
        false
    } catch (e: RuntimeException) {
        // Half an address file, or one that isn't ours to understand.
        false
    }
}
