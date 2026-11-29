package dev.theaddonn.goodpuppy.desktop.system

import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** How other programs are run. */
interface Commands {
    /** Starts a program and leaves it running; false if it can't be started. */
    fun start(command: List<String>): Boolean

    /** Runs a program to its end; true if it succeeded. */
    fun run(command: List<String>): Boolean
}

/** The parts of the machine that a test has to replace. */
class Host(
    val env: (String) -> String? = System::getenv,
    val home: Path = Path.of(System.getProperty("user.home")),
    /** The installed app's launcher, which only jpackage's own launcher sets; null in a run from Gradle. */
    val appPath: String? = System.getProperty("jpackage.app-path"),
    val commands: Commands = Processes,
    val clipboard: (String) -> Unit = ::copyToClipboard,
)

private object Processes : Commands {
    override fun start(command: List<String>): Boolean = launch(command) != null

    override fun run(command: List<String>): Boolean {
        val process = launch(command) ?: return false
        if (process.waitFor(5, TimeUnit.SECONDS)) return process.exitValue() == 0
        process.destroy()
        return false
    }

    // Nobody reads the output, and a full pipe would stall the program.
    private fun launch(command: List<String>): Process? = try {
        ProcessBuilder(command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
            .also { it.outputStream.close() }
    } catch (e: IOException) {
        null
    }
}

private fun copyToClipboard(text: String) {
    try {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    } catch (e: RuntimeException) {
        // No display, or another program is holding the clipboard.
        System.err.println("Couldn't copy: $e")
    }
}
