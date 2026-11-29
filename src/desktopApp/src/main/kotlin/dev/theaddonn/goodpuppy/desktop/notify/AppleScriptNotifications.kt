package dev.theaddonn.goodpuppy.desktop.notify

import dev.theaddonn.goodpuppy.platform.Note
import java.util.concurrent.TimeUnit

private val SCRIPT = """
    on run argv
        display notification (item 2 of argv) with title (item 1 of argv)
    end run
""".trimIndent()

/**
 * macOS: AWT's own messages use an API that Apple is retiring and fail without saying so, while
 * `osascript` is on every Mac and needs no signing. The price is that the notifications count as
 * Script Editor's, and a click on one doesn't reach the app.
 */
internal class AppleScriptNotifications(private val command: String = "/usr/bin/osascript") : NativeNotifications {
    override fun show(note: Note): Boolean {
        // The script arrives on stdin and the texts as its arguments, so they are never read as code.
        val process = ProcessBuilder(command, "-", note.heading, note.body)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        process.outputStream.use { it.write(SCRIPT.toByteArray()) }
        if (process.waitFor(10, TimeUnit.SECONDS)) return process.exitValue() == 0
        process.destroyForcibly()
        return false
    }
}
