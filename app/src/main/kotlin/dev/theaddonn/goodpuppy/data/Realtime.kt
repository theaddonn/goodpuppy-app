package dev.theaddonn.goodpuppy.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * PocketBase's server-sent-events channel. One connection is shared by everyone who needs live
 * updates (the visible app and the instant-notification service); it closes when the last one lets go.
 */
class Realtime(
    private val api: Api,
    private val prefs: Prefs,
    private val scope: CoroutineScope,
    /** Holds the CPU briefly, so a change arriving while the phone sleeps gets processed. */
    private val keepAwake: () -> Unit,
    /** Called after (re)connecting and after each burst of changes. */
    private val onChange: suspend () -> Unit,
) {
    private var holders = 0
    private var job: Job? = null
    private val retryNow = Channel<Unit>(Channel.CONFLATED)

    @Synchronized
    fun acquire() {
        if (holders++ == 0) job = scope.launch(Dispatchers.IO) { run() }
    }

    @Synchronized
    fun release() {
        if (holders > 0 && --holders == 0) {
            job?.cancel()
            job = null
        }
    }

    /** Skips the backoff, e.g. when the network comes back. */
    fun reconnectSoon() {
        retryNow.trySend(Unit)
    }

    private suspend fun run() = coroutineScope {
        val changes = Channel<Unit>(Channel.CONFLATED)
        launch {
            for (unused in changes) {
                // A single action touches several collections; wait for the burst to finish.
                delay(500)
                changes.tryReceive()
                onChange()
            }
        }
        var backoff = MIN_BACKOFF
        while (isActive) {
            var connected = false
            if (prefs.session.value != null) {
                try {
                    listen(onConnected = { connected = true; backoff = MIN_BACKOFF }, changes = changes)
                } catch (e: Exception) {
                    ensureActive()
                }
            }
            // A working stream that ended: don't let the phone doze off before the next one is up.
            if (connected) keepAwake()
            // The server's proxy cuts idle streams after about two minutes, so reconnecting is routine.
            kotlinx.coroutines.withTimeoutOrNull(backoff) { retryNow.receive() }
            backoff = (backoff * 2).coerceAtMost(MAX_BACKOFF)
        }
    }

    private suspend fun listen(onConnected: () -> Unit, changes: Channel<Unit>) = coroutineScope {
        val client = api.http.newBuilder().readTimeout(6, TimeUnit.MINUTES).build()
        val request = Request.Builder()
            .url(api.baseUrl + "/api/realtime")
            .header("Accept", "text/event-stream")
            .build()
        val call = client.newCall(request)
        // Blocking socket reads ignore coroutine cancellation unless the call itself is cancelled.
        val canceller = coroutineContext[Job]!!.invokeOnCompletionImmediately { call.cancel() }
        try {
            runInterruptible { call.execute() }.use { response ->
                check(response.isSuccessful) { "realtime ${response.code}" }
                val source = response.body.source()
                var event = ""
                val data = StringBuilder()
                while (isActive) {
                    val line = source.readUtf8Line() ?: break
                    when {
                        line.startsWith("event:") -> event = line.substring(6).trim()
                        line.startsWith("data:") -> data.append(line.substring(5).trim())
                        line.isEmpty() && event.isNotEmpty() -> {
                            if (event == "PB_CONNECT") {
                                subscribe(GpJson.parseToJsonElement(data.toString()).jsonObject["clientId"]!!.jsonPrimitive.content)
                                onConnected()
                            }
                            // Connecting counts as a change: something may have happened while away.
                            keepAwake()
                            changes.trySend(Unit)
                            event = ""
                            data.clear()
                        }
                    }
                }
            }
        } finally {
            canceller.dispose()
            call.cancel()
        }
    }

    private suspend fun subscribe(clientId: String) {
        api.call(
            "POST",
            "/api/realtime",
            buildJsonObject {
                put("clientId", clientId)
                putJsonArray("subscriptions") {
                    COLLECTIONS.forEach { add(kotlinx.serialization.json.JsonPrimitive("$it/*")) }
                }
            },
        )
    }

    private companion object {
        val COLLECTIONS = listOf("ledger", "redemptions", "rewards", "pairs", "members")
        const val MIN_BACKOFF = 2_000L
        const val MAX_BACKOFF = 60_000L
    }
}

@OptIn(kotlinx.coroutines.InternalCoroutinesApi::class)
private fun Job.invokeOnCompletionImmediately(block: () -> Unit) =
    invokeOnCompletion(onCancelling = true, invokeImmediately = true) { if (it != null) block() }
