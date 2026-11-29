package dev.theaddonn.goodpuppy.desktop.system

import dev.theaddonn.goodpuppy.desktop.Os
import java.nio.file.Path

/**
 * Where the app keeps its files. A [dev] run gets a place of its own, so that it can never send an
 * installed app's session to another server.
 */
fun dataDirectory(os: Os, dev: Boolean, host: Host = Host()): Path {
    val name = if (os == Os.LINUX) "goodpuppy" else "GoodPuppy"
    val parent = when (os) {
        Os.LINUX -> host.directory("XDG_DATA_HOME", ".local/share")
        Os.WINDOWS -> host.directory("APPDATA", "AppData/Roaming")
        Os.MACOS -> host.home.resolve("Library/Application Support")
    }
    return ownerOnlyDirectory(parent.resolve(if (dev) "$name-dev" else name))
}

/** The directory an environment variable names, else [fallback] in the home directory. */
internal fun Host.directory(variable: String, fallback: String): Path =
    // The XDG specification says to ignore relative paths.
    env(variable)?.let { Path.of(it) }?.takeIf { it.isAbsolute } ?: home.resolve(fallback)
