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
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.theaddonn.goodpuppy.AndroidPlatform
import dev.theaddonn.goodpuppy.graph
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.ui.paletteAccent
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * The background check, about every five minutes. Android repeats work at most every fifteen, so each check
 * books the next one itself; the fifteen-minute periodic work restarts that chain if it is ever broken.
 * While the phone sleeps or saves battery, Android stretches both.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = applicationContext.graph
        graph.backgroundSync()
        if (graph.prefs.session.value != null) {
            // A link of the chain appends its successor behind itself. The periodic check only fills a gap.
            val policy = if (CHAIN in tags) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP
            bookNext(applicationContext, policy)
        }
        return Result.success()
    }

    companion object {
        private const val PERIODIC = "sync"
        private const val CHAIN = "sync-chain"
        private const val INTERVAL_MINUTES = 5L

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            val periodic = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(online).build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, periodic)
            bookNext(context, ExistingWorkPolicy.KEEP)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
            WorkManager.getInstance(context).cancelUniqueWork(CHAIN)
        }

        private fun bookNext(context: Context, policy: ExistingWorkPolicy) {
            val next = OneTimeWorkRequestBuilder<SyncWorker>()
                .setInitialDelay(INTERVAL_MINUTES, TimeUnit.MINUTES)
                .setConstraints(online)
                .addTag(CHAIN)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(CHAIN, policy, next)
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
                (graph.platform as AndroidPlatform).notifications.connectionNotification(
                    Strings(graph.prefs.settings.value.lang)["n_listening"],
                    paletteAccent(graph.prefs.settings.value.palette),
                ),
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
            try {
                graph.decide(id, action)
            } finally {
                pending.finish()
            }
        }
    }
}
