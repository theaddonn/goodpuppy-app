package dev.theaddonn.goodpuppy

import dev.theaddonn.goodpuppy.platform.KeyValueStore
import dev.theaddonn.goodpuppy.platform.Note
import dev.theaddonn.goodpuppy.platform.NoteCategory
import dev.theaddonn.goodpuppy.platform.NotificationPlatform
import dev.theaddonn.goodpuppy.platform.Platform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** An environment variable of the test process, or null. */
expect fun testEnvironment(name: String): String?

class MemoryStore : KeyValueStore {
    private val values = MutableStateFlow(emptyMap<String, String>())

    override fun get(key: String): String? = values.value[key]

    override fun set(key: String, value: String?) = values.update {
        if (value ==
            null
        ) {
            it - key
        } else {
            it + (key to value)
        }
    }
}

/** Remembers what would be on screen. */
class RecordingNotifications : NotificationPlatform {
    val shown = MutableStateFlow(emptyMap<String, Note>())

    val titles: List<String> get() = shown.value.values.map { it.title }

    override suspend fun allowed() = true

    override fun setUp(
        names: Map<NoteCategory, String>,
        connectionName: String,
        approveLabel: String,
        rejectLabel: String,
    ) = Unit

    override fun post(note: Note) = shown.update { it + (note.tag to note) }

    override fun cancel(tag: String) = shown.update { it - tag }

    override fun cancelAll() = shown.update { emptyMap() }
}

class FakePlatform : Platform {
    override val name = "Test"
    override val store = MemoryStore()
    override val secrets = MemoryStore()
    override val notifications = RecordingNotifications()
    override val supportsInstantNotifications = true

    override fun openConnectionNotificationSettings() = Unit

    val backgroundWork = MutableStateFlow<List<kotlin.Pair<Boolean, Boolean>>>(emptyList())

    override fun updateBackgroundWork(signedIn: Boolean, instant: Boolean) =
        backgroundWork.update { it + (signedIn to instant) }

    override fun keepAwake() = Unit

    override fun openUrl(url: String) = Unit

    override fun share(subject: String, text: String) = true

    override fun copy(text: String) = Unit

    override fun openNotificationSettings() = Unit

    override fun linksNeedSetup() = false

    override fun openLinkSettings() = Unit
}
