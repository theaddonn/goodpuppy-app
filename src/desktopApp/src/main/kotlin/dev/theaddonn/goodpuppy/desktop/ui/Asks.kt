package dev.theaddonn.goodpuppy.desktop.ui

import dev.theaddonn.goodpuppy.desktop.NoteActions
import kotlinx.coroutines.channels.Channel

/**
 * What the tray, notifications, the system and a second copy want from the app. They may ask on any
 * thread, even before there is a window; it is all carried out on the UI thread.
 */
class Asks {
    private val queue = Channel<Shell.() -> Unit>(Channel.UNLIMITED)

    fun send(ask: Shell.() -> Unit) {
        queue.trySend(ask)
    }

    /** Call on the UI thread; doesn't return. */
    suspend fun carryOut(shell: Shell) {
        for (ask in queue) shell.ask()
    }

    val noteActions = object : NoteActions {
        override fun open(target: String) = send { open("goodpuppy://open/$target") }

        override fun decide(requestId: String, action: String) = send { decide(requestId, action) }
    }
}
