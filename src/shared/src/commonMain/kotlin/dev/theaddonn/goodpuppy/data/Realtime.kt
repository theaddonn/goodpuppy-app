package dev.theaddonn.goodpuppy.data

import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.readLine
import kotlinx.atomicfu.locks.reentrantLock
import kotlinx.atomicfu.locks.withLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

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
    private val lock = reentrantLock()
    private var holders = 0
    private var job: Job? = null
    private val retryNow = Channel<Unit>(Channel.CONFLATED)

    fun acquire() = lock.withLock {
        if (holders++ == 0) job = scope.launch(Dispatchers.Default) { run() }
    }

    fun release() = lock.withLock {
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
        // Starts as if it had been up: coming back to the app without a connection must be noticed too.
        var up = true
        while (isActive) {
            var connected = false
            if (prefs.session.value != null) {
                try {
                    listen(onConnected = {
                        connected = true
                        backoff = MIN_BACKOFF
                    }, changes = changes)
                } catch (e: Exception) {
                    ensureActive()
                }
            }
            // A working stream that ended: don't let the phone doze off before the next one is up.
            if (connected) keepAwake()
            // A stream that can't be got back may mean no connection at all. One read finds out, and lets
            // the screens say so.
            if (up && !connected) changes.trySend(Unit)
            up = connected
            // The server's proxy cuts idle streams after about two minutes, so reconnecting is routine.
            withTimeoutOrNull(backoff) { retryNow.receive() }
            backoff = (backoff * 2).coerceAtMost(MAX_BACKOFF)
        }
    }

    private suspend fun listen(onConnected: () -> Unit, changes: Channel<Unit>) {
        api.http.prepareGet(api.baseUrl + "/api/realtime") {
            header("Accept", "text/event-stream")
            timeout {
                requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                socketTimeoutMillis = IDLE_TIMEOUT
            }
        }.execute { response ->
            check(response.status.isSuccess()) { "realtime ${response.status}" }
            val channel = response.bodyAsChannel()
            var event = ""
            val data = StringBuilder()
            while (true) {
                val line = channel.readLine() ?: break
                when {
                    line.startsWith("event:") -> event = line.substring(6).trim()

                    line.startsWith("data:") -> data.append(line.substring(5).trim())

                    line.isEmpty() && event.isNotEmpty() -> {
                        if (event == "PB_CONNECT") {
                            subscribe(
                                GpJson.parseToJsonElement(
                                    data.toString(),
                                ).jsonObject["clientId"]!!.jsonPrimitive.content,
                            )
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
    }

    private suspend fun subscribe(clientId: String) {
        api.call(
            "POST",
            "/api/realtime",
            buildJsonObject {
                put("clientId", clientId)
                putJsonArray("subscriptions") {
                    COLLECTIONS.forEach { add(JsonPrimitive("$it/*")) }
                }
            },
        )
    }

    private companion object {
        val COLLECTIONS = listOf("ledger", "redemptions", "rewards", "pairs", "members")
        const val MIN_BACKOFF = 2_000L
        const val MAX_BACKOFF = 60_000L
        const val IDLE_TIMEOUT = 6 * 60_000L
    }
}
