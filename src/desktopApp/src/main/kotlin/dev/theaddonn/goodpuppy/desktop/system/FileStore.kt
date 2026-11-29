package dev.theaddonn.goodpuppy.desktop.system

import dev.theaddonn.goodpuppy.platform.KeyValueStore
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.Properties

/**
 * Strings in a file only its owner can read. The file is read once; the app being the only writer
 * (see [SingleInstance]), memory is the truth from then on.
 */
class FileStore(private val file: Path) : KeyValueStore {
    private val values = load()

    @Synchronized
    override fun get(key: String): String? = values.getProperty(key)

    @Synchronized
    override fun set(key: String, value: String?) {
        if (value == null) values.remove(key) else values.setProperty(key, value)
        save()
    }

    /** A file that can't be read or parsed counts as empty: signing in again beats not starting. */
    private fun load(): Properties = try {
        Files.newInputStream(file).use { stream -> Properties().apply { load(stream) } }
    } catch (e: NoSuchFileException) {
        Properties()
    } catch (e: IOException) {
        unreadable(e)
    } catch (e: IllegalArgumentException) {
        unreadable(e)
    }

    private fun unreadable(cause: Exception): Properties {
        System.err.println("Ignoring $file: $cause")
        return Properties()
    }

    // Nobody can do anything about a full disk from here; the value stays good until the app quits.
    private fun save() {
        try {
            if (values.isEmpty) {
                // Signing out leaves no file behind, nor a copy from an interrupted write.
                Files.deleteIfExists(temporaryFile(file))
                Files.deleteIfExists(file)
            } else {
                val bytes = ByteArrayOutputStream()
                values.store(bytes, null)
                writeAtomically(file, bytes.toByteArray())
            }
        } catch (e: IOException) {
            System.err.println("Couldn't save $file: $e")
        }
    }
}
