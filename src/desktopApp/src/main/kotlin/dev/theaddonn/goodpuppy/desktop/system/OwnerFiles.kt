package dev.theaddonn.goodpuppy.desktop.system

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.FileAttribute
import java.nio.file.attribute.PosixFilePermissions

/**
 * Attributes that create a file as its owner's alone, so that it is never readable by others, not even
 * briefly. None on Windows, where the user's profile folders are private already.
 */
internal fun ownerOnly(path: Path, permissions: String = "rw-------"): Array<FileAttribute<*>> =
    if ("posix" in path.fileSystem.supportedFileAttributeViews()) {
        arrayOf(PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(permissions)))
    } else {
        emptyArray()
    }

/** Creates [directory] for its owner alone, and closes it to others if it was already there. */
internal fun ownerOnlyDirectory(directory: Path): Path {
    directory.parent?.let { Files.createDirectories(it) }
    try {
        Files.createDirectory(directory, *ownerOnly(directory, "rwx------"))
    } catch (e: FileAlreadyExistsException) {
        if (!Files.isDirectory(directory)) throw e
        if ("posix" in directory.fileSystem.supportedFileAttributeViews()) {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"))
        }
    }
    return directory
}

/** Replaces [file] in one step: a crash leaves either the old content or the new, never part of one. */
internal fun writeAtomically(file: Path, bytes: ByteArray) {
    val temporary = temporaryFile(file)
    // A leftover of a crash may have other permissions; only a new file is sure to have ours.
    Files.deleteIfExists(temporary)
    val options = setOf(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
    FileChannel.open(temporary, options, *ownerOnly(file)).use { channel ->
        val buffer = ByteBuffer.wrap(bytes)
        while (buffer.hasRemaining()) channel.write(buffer)
        channel.force(true)
    }
    try {
        Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE)
    } catch (e: AtomicMoveNotSupportedException) {
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
    }
}

internal fun temporaryFile(file: Path): Path = file.resolveSibling("${file.fileName}.tmp")
