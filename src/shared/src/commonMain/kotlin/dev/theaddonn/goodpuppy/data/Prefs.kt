package dev.theaddonn.goodpuppy.data

import dev.theaddonn.goodpuppy.platform.KeyValueStore
import kotlinx.atomicfu.locks.reentrantLock
import kotlinx.atomicfu.locks.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

@Serializable
data class Settings(
    /**
     * A [dev.theaddonn.goodpuppy.i18n.Language] code. The website defaults to Spanish until a language is
     * picked. Changing this default would change it for everyone who picked Spanish: defaults aren't stored.
     */
    val lang: String = "es",
    val langChosen: Boolean = false,
    /** Version 1.0's dark mode switch. Only read, to give [mode] its default. */
    val dark: Boolean = false,
    /** "system", "light" or "dark". */
    val mode: String = if (dark) "dark" else "system",
    val palette: String = "rosa",
    val instantNotifications: Boolean = false,
)

@Serializable
data class Session(val token: String, val user: User, val refreshedAt: Long = 0)

/**
 * The app's own storage. The keys and formats are the ones version 1.0 wrote on Android, so an
 * update keeps the user signed in.
 */
class Prefs(private val store: KeyValueStore, private val secrets: KeyValueStore) {
    private val lock = reentrantLock()

    private val _settings = MutableStateFlow(load<Settings>(store, KEY_SETTINGS) ?: Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _session = MutableStateFlow(load<Session>(secrets, KEY_SESSION))
    val session: StateFlow<Session?> = _session.asStateFlow()

    fun updateSettings(change: (Settings) -> Settings) = lock.withLock {
        val next = change(_settings.value)
        store.set(KEY_SETTINGS, GpJson.encodeToString(Settings.serializer(), next))
        _settings.value = next
    }

    fun setSession(session: Session?) = lock.withLock {
        // What was read for one account never outlives it on this device.
        if (session == null || session.user.id != _session.value?.user?.id) cache = null
        secrets.set(KEY_SESSION, session?.let { GpJson.encodeToString(Session.serializer(), it) })
        _session.value = session
    }

    /** Swaps in a renewed session, unless the old one was signed out or replaced meanwhile. */
    fun replaceSession(oldToken: String, session: Session) = lock.withLock {
        if (_session.value?.token == oldToken) setSession(session)
    }

    /** Serialized notification baseline, owned by the sync engine. */
    var snapshot: String?
        get() = store.get(KEY_SNAPSHOT)
        set(value) = store.set(KEY_SNAPSHOT, value)

    /**
     * The last data read, for opening the app without a connection. Owned by the sync engine. In
     * [secrets], so that it is kept out of backups and off other devices like the session is.
     */
    var cache: String?
        get() = secrets.get(KEY_CACHE)
        set(value) = secrets.set(KEY_CACHE, value)

    var askedNotificationPermission: Boolean
        get() = store.get(KEY_ASKED_PERMISSION_V2) == "true"
        set(value) = store.set(KEY_ASKED_PERMISSION_V2, value.toString())

    private inline fun <reified T> load(from: KeyValueStore, key: String): T? =
        from.get(key)?.let { runCatching { GpJson.decodeFromString<T>(it) }.getOrNull() }

    private companion object {
        const val KEY_SETTINGS = "settings"
        const val KEY_SESSION = "session"
        const val KEY_SNAPSHOT = "snapshot"
        const val KEY_CACHE = "cache"

        // 1.0 stored this flag as a boolean, which can't be read as a string.
        const val KEY_ASKED_PERMISSION_V2 = "asked_permission"
    }
}
