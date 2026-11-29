package dev.theaddonn.goodpuppy.notify

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.theaddonn.goodpuppy.Graph
import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.Part
import dev.theaddonn.goodpuppy.graph
import dev.theaddonn.goodpuppy.i18n.Strings
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.TimeUnit

/** The battery-friendly baseline: Android runs this roughly every 15 minutes. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = applicationContext.graph
        if (graph.prefs.session.value == null) return Result.success()
        return try {
            graph.engine.refreshTokenIfOld()
            graph.engine.sync()
            Result.success()
        } catch (e: ApiException) {
            // The next period is soon enough; no extra load on a struggling server.
            Result.success()
        }
    }

    companion object {
        private const val NAME = "sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }
    }
}

/** Opt-in "instant notifications": holds the realtime stream open while the app is closed. */
class RealtimeService : Service() {
    private var holding = false

    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = graph.realtime.reconnectSoon()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val graph = graph
        startPending = false
        try {
            ServiceCompat.startForeground(
                this,
                ID,
                graph.notifier.connectionNotification(),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        } catch (e: IllegalStateException) {
            // Android 12+ can refuse when it restarts us in the background.
            stopSelf()
            return START_NOT_STICKY
        }
        if (graph.prefs.session.value == null || !graph.prefs.settings.value.instantNotifications) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!holding) {
            holding = true
            graph.realtime.acquire()
            getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (holding) {
            holding = false
            graph.realtime.release()
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network)
        }
        super.onDestroy()
    }

    companion object {
        private const val ID = 100

        /** Stopping a service before it has called startForeground crashes the app. */
        @Volatile
        private var startPending = false

        /** Starts or stops the service to match the setting. Call while the app is allowed to. */
        fun apply(context: Context) {
            val graph = context.graph
            val intent = Intent(context, RealtimeService::class.java)
            if (graph.prefs.session.value != null && graph.prefs.settings.value.instantNotifications) {
                // Android may refuse a start from the background; the periodic check still runs.
                startPending = true
                runCatching { ContextCompat.startForegroundService(context, intent) }
                    .onFailure { startPending = false }
            } else if (!startPending) {
                // A pending start sees the setting in onStartCommand and stops itself.
                context.stopService(intent)
            }
        }
    }
}

/** Restores the instant-notification service after a reboot or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            RealtimeService.apply(context)
        }
    }
}

/** The Approve / Reject buttons on a redemption request notification. */
class DecisionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val segments = intent.data?.pathSegments ?: return
        if (segments.size != 2) return
        val (id, action) = segments
        val graph = context.graph
        val pending = goAsync()
        graph.scope.launch {
            var decided = false
            try {
                withTimeout(9_000) {
                    graph.engine.act(own = { it.concerns(id) }) { api ->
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
                graph.notifier.cancelRequest(id)
            } catch (e: Exception) {
                if (decided) {
                    // Only the reload ran out of time.
                    graph.notifier.cancelRequest(id)
                } else {
                    val t = Strings(graph.prefs.settings.value.lang, graph.engine.data.value?.state?.pair)
                    val api = e as? ApiException
                    graph.notifier.showError(t.serverError(api?.status ?: 0, api?.serverMessage.orEmpty()))
                    // The server answered, so maybe it is already settled; drop the dead buttons then.
                    if (api != null && api.status != 0) dropIfClosed(graph, id)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun dropIfClosed(graph: Graph, id: String) {
        val data = runCatching { withTimeout(5_000) { graph.engine.sync() } }.getOrNull() ?: return
        if (Part.REQUESTS !in data.missing && data.requests.none { it.id == id }) graph.notifier.cancelRequest(id)
    }
}

/** Events caused by deciding on redemption [id]: its closing and the ledger entry it creates. */
fun Event.concerns(id: String): Boolean = when (this) {
    is Event.Resolved -> request.id == id
    is Event.RequestClosed -> request.id == id
    else -> false
}
