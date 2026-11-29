package dev.theaddonn.goodpuppy

import dev.theaddonn.goodpuppy.data.Api
import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.Part
import dev.theaddonn.goodpuppy.data.Prefs
import dev.theaddonn.goodpuppy.data.Realtime
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.notify.Notifier
import dev.theaddonn.goodpuppy.notify.SyncEngine
import dev.theaddonn.goodpuppy.notify.concerns
import dev.theaddonn.goodpuppy.platform.Platform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

const val APP_VERSION = "2.0.0"

/** The handful of process-wide objects that the screens and the background work share. */
class Graph(val platform: Platform, baseUrl: String) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val prefs = Prefs(platform.store, platform.secrets)
    val api = Api(baseUrl, prefs, userAgent = "GoodPuppy-${platform.name}/$APP_VERSION")
    val notifier = Notifier(platform.notifications, prefs)
    val engine = SyncEngine(api, prefs, notifier, onSessionRejected = ::signOut)
    val realtime = Realtime(api, prefs, scope, keepAwake = platform::keepAwake) {
        try {
            engine.sync()
        } catch (e: ApiException) {
            // The next change or reconnect syncs again.
        }
    }

    /** Call once per process. */
    fun start() {
        notifier.setUp()
        scope.launch {
            prefs.session.map { it?.user?.id }.distinctUntilChanged().collect { userId ->
                updateBackgroundWork()
                if (userId == null) {
                    engine.reset()
                    notifier.cancelAll()
                }
            }
        }
    }

    fun updateBackgroundWork() {
        val signedIn = prefs.session.value != null
        platform.updateBackgroundWork(signedIn, signedIn && prefs.settings.value.instantNotifications)
    }

    /** Everything that has to stop on sign-out follows from the session becoming null. */
    fun signOut() = prefs.setSession(null)

    /** One periodic check. Returns false if the server couldn't be read. */
    suspend fun backgroundSync(): Boolean {
        if (prefs.session.value == null) return true
        return try {
            engine.refreshTokenIfOld()
            engine.sync()
            true
        } catch (e: ApiException) {
            // The next period is soon enough; no extra load on a struggling server.
            false
        }
    }

    /** The Approve / Reject buttons on a redemption request notification. */
    suspend fun decide(id: String, action: String) {
        var decided = false
        try {
            withTimeout(9_000) {
                engine.act(own = { it.concerns(id) }) { api ->
                    api.action(
                        "redemptions/decide",
                        buildJsonObject {
                            put("id", id)
                            put("action", action)
                        },
                    )
                    decided = true
                }
            }
            notifier.cancelRequest(id)
        } catch (e: Exception) {
            if (decided) {
                // Only the reload ran out of time.
                notifier.cancelRequest(id)
                return
            }
            // Our own cancellation goes on; anything else must be reported, not crash the receiver.
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            val t = Strings(prefs.settings.value.lang, engine.data.value?.state?.pair)
            val api = e as? ApiException
            notifier.showError(t.serverError(api?.status ?: 0, api?.serverMessage.orEmpty()))
            // The server answered, so maybe it is already settled; drop the dead buttons then.
            if (api != null && api.status != 0) dropIfClosed(id)
        }
    }

    private suspend fun dropIfClosed(id: String) {
        val data = try {
            withTimeout(5_000) { engine.sync() }
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            return
        }
        if (Part.REQUESTS !in data.missing && data.requests.none { it.id == id }) notifier.cancelRequest(id)
    }
}
