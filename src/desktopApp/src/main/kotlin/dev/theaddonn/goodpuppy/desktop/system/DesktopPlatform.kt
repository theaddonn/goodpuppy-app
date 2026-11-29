package dev.theaddonn.goodpuppy.desktop.system

import dev.theaddonn.goodpuppy.desktop.Os
import dev.theaddonn.goodpuppy.platform.DesktopOptions
import dev.theaddonn.goodpuppy.platform.KeyValueStore
import dev.theaddonn.goodpuppy.platform.NotificationPlatform
import dev.theaddonn.goodpuppy.platform.Platform
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

private const val KEY_CLOSE_TO_TRAY = "close_to_tray"

/** The notification page of each Linux desktop that has one, by its name in XDG_CURRENT_DESKTOP. */
private val LINUX_NOTIFICATION_SETTINGS = mapOf(
    "GNOME" to listOf(listOf("gnome-control-center", "notifications")),
    "KDE" to listOf(
        listOf("systemsettings", "kcm_notifications"),
        listOf("systemsettings5", "kcm_notifications"),
    ),
    "X-Cinnamon" to listOf(listOf("cinnamon-settings", "notifications")),
    "XFCE" to listOf(listOf("xfce4-notifyd-config")),
    "MATE" to listOf(listOf("mate-notification-properties")),
)

class DesktopPlatform(
    private val os: Os,
    dataDirectory: Path,
    override val notifications: NotificationPlatform,
    private val trayAvailable: Boolean,
    private val host: Host = Host(),
    /** Starts or stops what keeps the news coming while the app runs. */
    private val backgroundWork: (signedIn: Boolean) -> Unit,
) : Platform {
    override val name = when (os) {
        Os.LINUX -> "Linux"
        Os.WINDOWS -> "Windows"
        Os.MACOS -> "macOS"
    }

    override val store: KeyValueStore = FileStore(dataDirectory.resolve("settings.properties"))

    // Plain files that only the owner can read; deliberately no keychain.
    override val secrets: KeyValueStore = FileStore(dataDirectory.resolve("session.properties"))

    override val supportsInstantNotifications = true

    override fun updateBackgroundWork(signedIn: Boolean, instant: Boolean) = backgroundWork(signedIn)

    override fun keepAwake() = Unit

    // Not AWT's Desktop, which does nothing on many Linux desktops.
    override fun openUrl(url: String) {
        when (os) {
            Os.LINUX -> host.commands.start(listOf("xdg-open", url)) ||
                host.commands.start(listOf("gio", "open", url))

            Os.WINDOWS -> host.commands.start(listOf("rundll32", "url.dll,FileProtocolHandler", url))

            Os.MACOS -> host.commands.start(listOf("open", url))
        }
    }

    override fun share(subject: String, text: String): Boolean = false

    override fun copy(text: String) = host.clipboard(text)

    private val notificationSettings: List<String>? by lazy {
        when (os) {
            Os.LINUX -> host.env("XDG_CURRENT_DESKTOP").orEmpty().split(':')
                .flatMap { LINUX_NOTIFICATION_SETTINGS[it].orEmpty() }
                .firstOrNull { installed(it.first()) }

            Os.WINDOWS -> listOf("explorer", "ms-settings:notifications")

            Os.MACOS -> listOf("open", "x-apple.systempreferences:com.apple.preference.notifications")
        }
    }

    private fun installed(program: String): Boolean = host.env("PATH").orEmpty().split(File.pathSeparatorChar)
        .any { it.isNotEmpty() && Files.isExecutable(Path.of(it, program)) }

    override fun openNotificationSettings() {
        notificationSettings?.let { host.commands.start(it) }
    }

    // There is no permanent notification here.
    override fun openConnectionNotificationSettings() = Unit

    override fun linksNeedSetup(): Boolean = false

    override fun openLinkSettings() = Unit

    override val desktop: DesktopOptions = object : DesktopOptions {
        private val loginItem = LoginItem(os, host)

        override val canCloseToTray = trayAvailable

        // Without a tray there is no way back to a hidden window, whatever was chosen elsewhere.
        override var closeToTray: Boolean
            get() = trayAvailable && store.get(KEY_CLOSE_TO_TRAY) != "false"
            set(value) = store.set(KEY_CLOSE_TO_TRAY, value.toString())

        override val canStartAtLogin = loginItem.available

        override var startAtLogin: Boolean by loginItem::enabled

        override val hasNotificationSettings: Boolean
            get() = notificationSettings != null
    }
}
