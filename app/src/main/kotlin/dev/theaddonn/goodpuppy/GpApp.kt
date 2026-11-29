package dev.theaddonn.goodpuppy

import android.app.Application
import android.content.Context
import android.os.PowerManager
import dev.theaddonn.goodpuppy.data.Api
import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.Prefs
import dev.theaddonn.goodpuppy.data.Realtime
import dev.theaddonn.goodpuppy.notify.Notifier
import dev.theaddonn.goodpuppy.notify.RealtimeService
import dev.theaddonn.goodpuppy.notify.SyncEngine
import dev.theaddonn.goodpuppy.notify.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The handful of process-wide objects the activity, worker, service and receivers share. */
class Graph(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val prefs = Prefs(context)
    val api = Api(BuildConfig.BASE_URL, prefs)
    val notifier = Notifier(context, prefs)
    val engine = SyncEngine(api, prefs, notifier, onSessionRejected = ::signOut)
    private val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "goodpuppy:sync")
        .apply { setReferenceCounted(false) }
    val realtime = Realtime(api, prefs, scope, keepAwake = { wakeLock.acquire(10_000) }) {
        try {
            engine.sync()
        } catch (e: ApiException) {
            // The next change or reconnect syncs again.
        }
    }

    /** Everything that has to stop on sign-out follows from the session becoming null. */
    fun signOut() = prefs.setSession(null)
}

class GpApp : Application() {
    lateinit var graph: Graph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = Graph(this)
        graph.notifier.createChannels()
        graph.scope.launch {
            graph.prefs.session.map { it?.user?.id }.distinctUntilChanged().collect { userId ->
                if (userId == null) {
                    SyncWorker.cancel(this@GpApp)
                    RealtimeService.apply(this@GpApp)
                    graph.engine.reset()
                    graph.notifier.cancelAll()
                } else {
                    SyncWorker.schedule(this@GpApp)
                    // Signing in doesn't restart the activity, so the service is started here too.
                    RealtimeService.apply(this@GpApp)
                }
            }
        }
    }
}

val Context.graph: Graph get() = (applicationContext as GpApp).graph
