package dev.theaddonn.goodpuppy.desktop.notify

import dev.theaddonn.goodpuppy.desktop.NoteActions
import dev.theaddonn.goodpuppy.desktop.Os
import dev.theaddonn.goodpuppy.desktop.TrayMessenger
import dev.theaddonn.goodpuppy.platform.Note
import dev.theaddonn.goodpuppy.platform.NoteCategory
import dev.theaddonn.goodpuppy.platform.NotificationPlatform
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit

internal const val APP_NAME = "GoodPuppy"

/** One system's own notifications. Only ever used from one thread. */
internal interface NativeNotifications {
    /** False, or a throw, if this one couldn't be shown; the tray is asked instead. */
    fun show(note: Note): Boolean

    fun cancel(tag: String) = Unit

    fun cancelAll() = Unit

    /** Takes back what would be useless once the app is gone. */
    fun close() = Unit
}

// A lone sentence (an error, say) would be cut off as a title, and an empty message may not show at all.
internal val Note.heading: String get() = if (text.isEmpty()) APP_NAME else title
internal val Note.body: String get() = text.ifEmpty { title }

/**
 * Everything happens later on a thread of its own: the sync engine posts while holding a lock, and
 * asking a notification server can take seconds or fail.
 */
class DesktopNotifications internal constructor(
    private val actions: NoteActions,
    private val tray: TrayMessenger,
    /** What this system offers besides the tray; it gets the thread to come back to. */
    native: (Executor) -> NativeNotifications?,
) : NotificationPlatform,
    AutoCloseable {
    constructor(os: Os, actions: NoteActions, tray: TrayMessenger) : this(
        actions,
        tray,
        { thread ->
            when (os) {
                Os.LINUX -> DBusNotifications(actions, thread)

                Os.MACOS -> AppleScriptNotifications()

                // Toasts want an installer to register the app first; the tray's balloons need nothing.
                Os.WINDOWS -> null
            }
        },
    )

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "notifications").apply { isDaemon = true } }
    private val native = native(Executor { task -> later(task::run) })

    // No desktop system tells an app reliably whether its notifications are switched off.
    override suspend fun allowed(): Boolean = true

    // No channels here, and the button labels travel with each note.
    override fun setUp(
        names: Map<NoteCategory, String>,
        connectionName: String,
        approveLabel: String,
        rejectLabel: String,
    ) = Unit

    override fun post(note: Note) = later {
        val shown = native != null && attempt { native.show(note) } == true
        if (!shown) tray.show(note.heading, note.body) { attempt { actions.open(note.open) } }
    }

    override fun cancel(tag: String) = later { native?.cancel(tag) }

    override fun cancelAll() = later { native?.cancelAll() }

    override fun close() {
        later { native?.close() }
        worker.shutdown()
        // A hung notification server must not keep the app from quitting.
        worker.awaitTermination(3, TimeUnit.SECONDS)
    }

    private fun later(task: () -> Unit) {
        try {
            worker.execute { attempt(task) }
        } catch (e: RejectedExecutionException) {
            // Closed already.
        }
    }

    // Throwable: a runtime packaged without a module that D-Bus needs throws an Error.
    private fun <T> attempt(task: () -> T): T? =
        runCatching(task).onFailure { System.err.println("Notification failed: $it") }.getOrNull()
}
