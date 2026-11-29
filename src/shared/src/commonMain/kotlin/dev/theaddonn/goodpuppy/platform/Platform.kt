package dev.theaddonn.goodpuppy.platform

/** Small persistent strings. Android: SharedPreferences. iOS: user defaults or the Keychain. */
interface KeyValueStore {
    fun get(key: String): String?
    fun set(key: String, value: String?)
}

/** What the shared code needs from the operating system. */
interface Platform {
    /** "Android", "iOS", "Linux", "Windows" or "macOS". */
    val name: String

    /** Settings and everything else that isn't secret. */
    val store: KeyValueStore

    /** The session token, and the copy of the last data. */
    val secrets: KeyValueStore

    val notifications: NotificationPlatform

    /** Whether this system lets an app hold a connection open while it is closed. */
    val supportsInstantNotifications: Boolean

    /** Starts or stops background work after a sign-in, a sign-out or a settings change. */
    fun updateBackgroundWork(signedIn: Boolean, instant: Boolean)

    /** Keeps the processor running for a moment, where the system would let it sleep. */
    fun keepAwake()

    fun openUrl(url: String)

    /** Opens the system's share sheet; false if there is none. */
    fun share(subject: String, text: String): Boolean

    fun copy(text: String)

    fun openNotificationSettings()

    /** Where the user can hide the permanent notification of instant notifications. */
    fun openConnectionNotificationSettings()

    /** True while the system sends the site's links to the browser and the user can change that. */
    fun linksNeedSetup(): Boolean

    fun openLinkSettings()

    /** What only a desktop offers; null on phones. */
    val desktop: DesktopOptions? get() = null
}

/** Choices about how the desktop app stays around to notify. */
interface DesktopOptions {
    /** False where there is no notification area to keep running in. */
    val canCloseToTray: Boolean

    /** Closing the window hides it, and notifications keep coming. */
    var closeToTray: Boolean

    /** False where the app wasn't installed, so there is nothing to start. */
    val canStartAtLogin: Boolean

    var startAtLogin: Boolean

    /** Whether [Platform.openNotificationSettings] has somewhere to go. */
    val hasNotificationSettings: Boolean
}

/** The ids double as Android notification channel ids, so they must stay as they are. */
enum class NoteCategory(val id: String) {
    REQUESTS("requests"),
    POINTS("points"),
    SHOP("shop"),
    GROUP("group"),
}

/** One notification, already worded. */
data class Note(
    /** Posting the same tag again replaces the notification. */
    val tag: String,
    val category: NoteCategory,
    val title: String,
    val text: String,
    /** Where a tap leads: "home", "ledger" or "shop". */
    val open: String,
    /** Shown instead of the content where the lock screen hides details. */
    val hiddenTitle: String,
    /** ARGB of the chosen theme. */
    val accent: Int,
    /** Set for a redemption request: offer Approve and Reject for this id. */
    val decision: Decision? = null,
)

data class Decision(val requestId: String, val approveLabel: String, val rejectLabel: String)

interface NotificationPlatform {
    suspend fun allowed(): Boolean

    /** Registers the categories under their names in the app's language. Safe to call repeatedly. */
    fun setUp(names: Map<NoteCategory, String>, connectionName: String, approveLabel: String, rejectLabel: String)

    /** Does nothing if notifications aren't allowed. */
    fun post(note: Note)

    fun cancel(tag: String)

    fun cancelAll()
}
