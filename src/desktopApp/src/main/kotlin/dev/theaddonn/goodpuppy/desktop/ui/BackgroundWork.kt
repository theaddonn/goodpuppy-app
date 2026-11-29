package dev.theaddonn.goodpuppy.desktop.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Keeps the news coming for as long as someone is signed in, window or no window: holds the live
 * connection, and checks every quarter hour in case it missed something.
 */
class BackgroundWork(
    private val scope: CoroutineScope,
    private val acquire: () -> Unit,
    private val release: () -> Unit,
    private val sync: suspend () -> Unit,
    private val every: Duration = 15.minutes,
) {
    private var job: Job? = null

    /** May be called again with the same answer, from any thread. */
    @Synchronized
    fun update(signedIn: Boolean) {
        if (signedIn == (job != null)) return
        if (signedIn) {
            acquire()
            job = scope.launch {
                while (true) {
                    delay(every)
                    try {
                        sync()
                    } catch (e: Exception) {
                        // One bad check mustn't end all the later ones.
                        currentCoroutineContext().ensureActive()
                        System.err.println("Background check failed: $e")
                    }
                }
            }
        } else {
            job?.cancel()
            job = null
            release()
        }
    }
}
