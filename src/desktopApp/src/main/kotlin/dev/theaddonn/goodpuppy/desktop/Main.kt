package dev.theaddonn.goodpuppy.desktop

import dev.theaddonn.goodpuppy.desktop.system.SingleInstance
import dev.theaddonn.goodpuppy.desktop.system.dataDirectory
import dev.theaddonn.goodpuppy.desktop.ui.Asks
import dev.theaddonn.goodpuppy.desktop.ui.runApp

private const val SITE = "https://goodpuppy.app"

fun main(args: Array<String>) {
    // A run from Gradle may use a mock server; an installed app only ever talks to the site.
    val override = System.getenv("GP_BASE_URL")?.trimEnd('/')?.ifEmpty { null }
        ?.takeIf { System.getProperty("goodpuppy.dev") == "true" }
    val directory = dataDirectory(Os.current, dev = override != null)

    // Before anything reads or writes there: a second copy only hands over its arguments and leaves.
    val asks = Asks()
    val instance = SingleInstance.acquire(directory, args.toList()) { theirs ->
        asks.send { launchedAgain(theirs) }
    } ?: return

    runApp(Os.current, directory, override ?: SITE, args.toList(), asks, instance)
}
