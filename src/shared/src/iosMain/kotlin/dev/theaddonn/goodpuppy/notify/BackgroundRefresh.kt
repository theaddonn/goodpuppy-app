@file:OptIn(ExperimentalForeignApi::class)

package dev.theaddonn.goodpuppy.notify

import dev.theaddonn.goodpuppy.Graph
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTask
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow

/** Also listed under BGTaskSchedulerPermittedIdentifiers in Info.plist. */
private const val REFRESH_TASK = "dev.theaddonn.goodpuppy.refresh"

/** The earliest the next check may run; iOS decides when, often much later. */
private const val INTERVAL_SECONDS = 15.0 * 60

/** The periodic check while the app is closed. */
internal object BackgroundRefresh {
    /** Must run once, before the app has finished launching. */
    fun register(graph: Graph, notifications: IosNotifications) {
        BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(REFRESH_TASK, usingQueue = null) { task ->
            if (task != null) run(task, graph, notifications)
        }
    }

    /** Replaces a request that is already waiting. */
    fun schedule() {
        val request = BGAppRefreshTaskRequest(identifier = REFRESH_TASK)
        request.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(INTERVAL_SECONDS)
        // Fails in the simulator and with Background App Refresh turned off; nothing to do then.
        BGTaskScheduler.sharedScheduler.submitTaskRequest(request, error = null)
    }

    fun cancel() = BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(REFRESH_TASK)

    private fun run(task: BGTask, graph: Graph, notifications: IosNotifications) {
        // First, so that the chain survives whatever happens to this run.
        if (graph.prefs.session.value != null) schedule()

        var success = false
        val job = graph.scope.launch(start = CoroutineStart.LAZY) {
            try {
                success = graph.backgroundSync()
                notifications.flush()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                println("Background check failed: $e")
            }
        }
        // Runs however the job ends, so the task is always reported back exactly once.
        job.invokeOnCompletion { task.setTaskCompletedWithSuccess(success) }
        task.expirationHandler = { job.cancel() }
        job.start()
    }
}
