package dev.theaddonn.goodpuppy.desktop.ui

import dev.theaddonn.goodpuppy.platform.DesktopOptions
import dev.theaddonn.goodpuppy.platform.KeyValueStore
import dev.theaddonn.goodpuppy.platform.Note
import dev.theaddonn.goodpuppy.platform.NoteCategory
import dev.theaddonn.goodpuppy.platform.NotificationPlatform
import dev.theaddonn.goodpuppy.platform.Platform
import java.util.concurrent.ConcurrentHashMap

class MemoryStore : KeyValueStore {
    private val values = ConcurrentHashMap<String, String>()

    override fun get(key: String): String? = values[key]

    override fun set(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }
}

class FakeOptions(
    override val canCloseToTray: Boolean = true,
    override var closeToTray: Boolean = true,
    override val canStartAtLogin: Boolean = true,
    override var startAtLogin: Boolean = false,
    override val hasNotificationSettings: Boolean = true,
) : DesktopOptions

private object NoNotifications : NotificationPlatform {
    override suspend fun allowed() = true

    override fun setUp(
        names: Map<NoteCategory, String>,
        connectionName: String,
        approveLabel: String,
        rejectLabel: String,
    ) = Unit

    override fun post(note: Note) = Unit

    override fun cancel(tag: String) = Unit

    override fun cancelAll() = Unit
}

/** A desktop, or with [desktop] null something like a phone. */
class FakePlatform(override val desktop: DesktopOptions? = FakeOptions()) : Platform {
    override val name = "Test"
    override val store = MemoryStore()
    override val secrets = MemoryStore()
    override val notifications: NotificationPlatform = NoNotifications
    override val supportsInstantNotifications = true

    override fun updateBackgroundWork(signedIn: Boolean, instant: Boolean) = Unit

    override fun keepAwake() = Unit

    override fun openUrl(url: String) = Unit

    override fun share(subject: String, text: String) = false

    override fun copy(text: String) = Unit

    override fun openNotificationSettings() = Unit

    override fun openConnectionNotificationSettings() = Unit

    override fun linksNeedSetup() = false

    override fun openLinkSettings() = Unit
}
