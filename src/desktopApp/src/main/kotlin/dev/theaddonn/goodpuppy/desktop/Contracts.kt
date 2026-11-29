package dev.theaddonn.goodpuppy.desktop

/** The name of the launcher entry the Linux package installs, without its ".desktop". */
const val DESKTOP_ENTRY = "goodpuppy-GoodPuppy"

enum class Os {
    LINUX,
    WINDOWS,
    MACOS,
    ;

    companion object {
        val current: Os = System.getProperty("os.name").lowercase().let {
            when {
                it.startsWith("windows") -> WINDOWS
                it.startsWith("mac") -> MACOS
                else -> LINUX
            }
        }
    }
}

/** What a notification can make the app do. May be called on any thread. */
interface NoteActions {
    /** The notification itself was clicked; [target] is "home", "ledger" or "shop". */
    fun open(target: String)

    /** Approve or Reject on a redemption request; [action] is "approve" or "reject". */
    fun decide(requestId: String, action: String)
}

/** A message from the tray icon, for systems where there is nothing better. */
fun interface TrayMessenger {
    /** False if there is no tray icon to speak from. */
    fun show(title: String, text: String, onClick: () -> Unit): Boolean
}
