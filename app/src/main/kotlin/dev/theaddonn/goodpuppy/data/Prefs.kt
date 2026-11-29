package dev.theaddonn.goodpuppy.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

@Serializable
data class Settings(
    /** "es" or "en". The website defaults to Spanish until a language is picked. */
    val lang: String = "es",
    val langChosen: Boolean = false,
    val dark: Boolean = false,
    val palette: String = "rosa",
    val instantNotifications: Boolean = false,
)

@Serializable
data class Session(val token: String, val user: User, val refreshedAt: Long = 0)

/**
 * App-private storage. The manifest disables backup, so the session token never leaves the device.
 */
class Prefs(context: Context) {
    private val prefs = context.getSharedPreferences("goodpuppy", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load<Settings>(KEY_SETTINGS) ?: Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _session = MutableStateFlow(load<Session>(KEY_SESSION))
    val session: StateFlow<Session?> = _session.asStateFlow()

    @Synchronized
    fun updateSettings(change: (Settings) -> Settings) {
        val next = change(_settings.value)
        save(KEY_SETTINGS, GpJson.encodeToString(Settings.serializer(), next))
        _settings.value = next
    }

    @Synchronized
    fun setSession(session: Session?) {
        save(KEY_SESSION, session?.let { GpJson.encodeToString(Session.serializer(), it) })
        _session.value = session
    }

    /** Swaps in a renewed session, unless the old one was signed out or replaced meanwhile. */
    @Synchronized
    fun replaceSession(oldToken: String, session: Session) {
        if (_session.value?.token == oldToken) setSession(session)
    }

    /** Serialized notification baseline, owned by the sync engine. */
    var snapshot: String?
        get() = prefs.getString(KEY_SNAPSHOT, null)
        set(value) = save(KEY_SNAPSHOT, value)

    var askedNotificationPermission: Boolean
        get() = prefs.getBoolean(KEY_ASKED_PERMISSION, false)
        set(value) = prefs.edit { putBoolean(KEY_ASKED_PERMISSION, value) }

    private fun save(key: String, value: String?) = prefs.edit {
        if (value == null) remove(key) else putString(key, value)
    }

    private inline fun <reified T> load(key: String): T? =
        prefs.getString(key, null)?.let { runCatching { GpJson.decodeFromString<T>(it) }.getOrNull() }

    private companion object {
        const val KEY_SETTINGS = "settings"
        const val KEY_SESSION = "session"
        const val KEY_SNAPSHOT = "snapshot"
        const val KEY_ASKED_PERMISSION = "asked_notification_permission"
    }
}
