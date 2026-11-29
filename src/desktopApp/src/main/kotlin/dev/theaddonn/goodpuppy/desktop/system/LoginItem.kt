package dev.theaddonn.goodpuppy.desktop.system

import dev.theaddonn.goodpuppy.desktop.Os
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** Tells a copy started at login to stay out of sight. */
private const val BACKGROUND = "--background"

private const val RUN_KEY = """HKCU\Software\Microsoft\Windows\CurrentVersion\Run"""
private const val NAME = "GoodPuppy"
private const val LABEL = "dev.theaddonn.goodpuppy"

/**
 * The system's own list of what to start at login, which is also where the choice is remembered.
 * Uninstalling doesn't clear the entry: Windows and launchd skip a program that is gone, and the
 * Linux entry says so itself with TryExec.
 */
internal class LoginItem(private val os: Os, private val host: Host) {
    val available = !host.appPath.isNullOrBlank()

    var enabled: Boolean
        get() {
            val app = host.appPath?.takeIf { available } ?: return false
            return when (os) {
                Os.LINUX -> linuxEnabled(app)
                Os.WINDOWS -> host.commands.run(listOf("reg", "query", RUN_KEY, "/v", NAME))
                Os.MACOS -> Files.exists(launchAgent)
            }
        }
        set(value) {
            val app = host.appPath?.takeIf { available } ?: return
            try {
                when (os) {
                    Os.LINUX -> write(autostartEntry, if (value) desktopEntry(app) else null)
                    Os.WINDOWS -> host.commands.run(if (value) addRunValue(app) else deleteRunValue())
                    Os.MACOS -> write(launchAgent, if (value) plist(app) else null)
                }
            } catch (e: IOException) {
                // The switch reads the system's list again, so it shows that nothing changed.
                System.err.println("Couldn't change start at login: $e")
            }
        }

    private val autostartEntry: Path
        get() = host.directory("XDG_CONFIG_HOME", ".config").resolve("autostart/goodpuppy.desktop")

    private val launchAgent: Path
        get() = host.home.resolve("Library/LaunchAgents/$LABEL.plist")

    private fun write(file: Path, content: String?) {
        if (content == null) {
            Files.deleteIfExists(file)
        } else {
            Files.createDirectories(file.parent)
            writeAtomically(file, content.toByteArray())
        }
    }

    /** Desktops switch an entry off by editing it rather than by removing it. */
    private fun linuxEnabled(app: String): Boolean {
        val lines = try {
            Files.readAllLines(autostartEntry)
        } catch (e: IOException) {
            return false
        }
        return "TryExec=${escapeValue(app)}" in lines &&
            lines.none { it.trim() == "Hidden=true" || it.trim() == "X-GNOME-Autostart-enabled=false" }
    }

    private fun desktopEntry(app: String): String {
        // Quoted as an Exec argument first, then escaped like any value; "%" would start a field code.
        val quoted = app.replace(Regex("""["`$\\]""")) { "\\" + it.value }
        return """
            |[Desktop Entry]
            |Type=Application
            |Name=$NAME
            |Exec="${escapeValue(quoted).replace("%", "%%")}" $BACKGROUND
            |TryExec=${escapeValue(app)}
            |Terminal=false
            |X-GNOME-Autostart-enabled=true
            |
        """.trimMargin()
    }

    private fun escapeValue(value: String) = value.replace("\\", "\\\\")

    // Java doesn't escape quotes inside an argument on Windows, so they are escaped here for reg to read.
    private fun addRunValue(app: String) =
        listOf("reg", "add", RUN_KEY, "/v", NAME, "/t", "REG_SZ", "/d", "\\\"$app\\\" $BACKGROUND", "/f")

    private fun deleteRunValue() = listOf("reg", "delete", RUN_KEY, "/v", NAME, "/f")

    private fun plist(app: String): String {
        val path = app.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        return """
            |<?xml version="1.0" encoding="UTF-8"?>
            |<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            |<plist version="1.0">
            |<dict>
            |    <key>Label</key>
            |    <string>$LABEL</string>
            |    <key>ProgramArguments</key>
            |    <array>
            |        <string>$path</string>
            |        <string>$BACKGROUND</string>
            |    </array>
            |    <key>RunAtLoad</key>
            |    <true/>
            |</dict>
            |</plist>
            |
        """.trimMargin()
    }
}
