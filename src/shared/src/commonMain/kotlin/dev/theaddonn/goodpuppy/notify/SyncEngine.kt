package dev.theaddonn.goodpuppy.notify

import dev.theaddonn.goodpuppy.data.Api
import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.GpJson
import dev.theaddonn.goodpuppy.data.Part
import dev.theaddonn.goodpuppy.data.Prefs
import dev.theaddonn.goodpuppy.data.Redemption
import dev.theaddonn.goodpuppy.data.ServerData
import kotlinx.atomicfu.locks.reentrantLock
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlinx.atomicfu.locks.withLock as locked

/**
 * The single path to server data. The screens, the background worker and the live connection all
 * sync through here, so each change is noticed, and notified, exactly once.
 */
class SyncEngine(
    private val api: Api,
    private val prefs: Prefs,
    private val notifier: Notifier,
    private val onSessionRejected: () -> Unit,
) {
    private val mutex = Mutex()
    private val _data = MutableStateFlow<ServerData?>(null)
    val data: StateFlow<ServerData?> = _data.asStateFlow()

    /** Own-change filters not yet applied, because the reload after the change failed. */
    private val ownChanges = mutableListOf<(Event) -> Boolean>()

    /** Makes "still signed in?" and the writes that depend on it one step, against [reset]. */
    private val writes = reentrantLock()

    suspend fun sync(): ServerData = guarded { mutex.withLock { syncLocked() } }

    /**
     * Runs a change made on this device. [own] matches the events that change causes, so the user
     * is not notified about what they just did themselves.
     */
    suspend fun act(own: (Event) -> Boolean = { false }, change: suspend (Api) -> Unit) = guarded {
        mutex.withLock {
            change(api)
            writes.locked { ownChanges += own }
            // The change went through; a failing reload must not be reported as a failed change.
            try {
                syncLocked()
            } catch (e: ApiException) {
                if (e.isAuthFailure) throw e
            }
        }
    }

    suspend fun refreshTokenIfOld() {
        val session = prefs.session.value ?: return
        if (Clock.System.now().toEpochMilliseconds() - session.refreshedAt < DAY) return
        try {
            guarded { api.refreshAuth() }
        } catch (e: ApiException) {
            // Try again next time.
        }
    }

    fun reset() = writes.locked {
        _data.value = null
        prefs.snapshot = null
        ownChanges.clear()
    }

    private suspend fun <T> guarded(block: suspend () -> T): T = try {
        block()
    } catch (e: ApiException) {
        // A late 401 for an earlier token says nothing about the current one.
        if (e.isAuthFailure && e.token != null && e.token == prefs.session.value?.token) onSessionRejected()
        throw e
    }

    private suspend fun syncLocked(): ServerData {
        val session = prefs.session.value ?: throw ApiException(401, "")
        val fresh = fetch(_data.value)
        val userId = fresh.state.me?.id?.ifEmpty { null } ?: session.user.id
        val previous = prefs.snapshot?.let { runCatching { GpJson.decodeFromString<Snapshot>(it) }.getOrNull() }
        val (events, unresolved) = resolve(diff(previous, userId, fresh), userId, fresh)

        writes.locked {
            // Signed out or switched accounts while the requests were in flight.
            if (prefs.session.value?.user?.id != session.user.id) throw ApiException(0, "")
            _data.value = fresh
            val next = snapshotOf(previous, userId, fresh, unresolved)
            prefs.snapshot = GpJson.encodeToString(Snapshot.serializer(), next)

            events.filterIsInstance<Event.Resolved>().forEach { notifier.cancelRequest(it.request.id) }
            events.filterIsInstance<Event.RequestClosed>().forEach { notifier.cancelRequest(it.request.id) }
            notifier.show(withoutEchoes(events).filterNot { event -> ownChanges.any { it(event) } }, fresh.state)
            ownChanges.clear()
        }
        return fresh
    }

    /**
     * Turns "this request is no longer open" into how it ended, where that is news to this user.
     * Also returns the requests that couldn't be looked up.
     */
    private suspend fun resolve(
        events: List<Event>,
        userId: String,
        data: ServerData,
    ): kotlin.Pair<List<Event>, List<Redemption>> {
        val closed = events.filterIsInstance<Event.RequestClosed>()
        if (closed.isEmpty()) return events to emptyList()
        val statuses = try {
            api.recentRequests().associate { it.id to it.status }
        } catch (e: ApiException) {
            return events.filterNot { it is Event.RequestClosed } to closed.map { it.request }
        }
        return events.map { event ->
            if (event !is Event.RequestClosed) return@map event
            val request = event.request
            val status = statuses[request.id]
            val mine = request.requestedBy == userId
            // A puppy only cares about their own requests; a cancellation is news to the owners.
            if (status == null || status == "requested" || (!mine && data.state.role != "owner")) {
                event
            } else {
                val name = data.state.members.firstOrNull { it.id == request.requestedBy }?.name.orEmpty()
                Event.Resolved(request, outcome(status), name, mine)
            }
        } to emptyList()
    }

    /**
     * `state` must succeed. A list the server refuses keeps its old content, so one broken
     * endpoint doesn't take the rest of the app down with it.
     */
    private suspend fun fetch(previous: ServerData?): ServerData = coroutineScope {
        val state = api.state()
        val pair = state.pair ?: return@coroutineScope ServerData(state)
        val old = previous?.takeIf { it.state.pair?.id == pair.id && it.state.me == state.me }
        val missing = mutableSetOf<Part>()
        val missingLock = reentrantLock()

        suspend fun <T> part(part: Part, fallback: List<T>?, load: suspend () -> List<T>): List<T> = try {
            load()
        } catch (e: ApiException) {
            // Offline or signed out concerns the whole sync, not this one list.
            if (e.status == 0 || e.isAuthFailure) throw e
            missingLock.locked { missing += part }
            fallback.orEmpty()
        }

        val ledger = async { part(Part.LEDGER, old?.ledger) { api.ledger(100) } }
        val rewards = async { part(Part.REWARDS, old?.rewards) { api.rewards() } }
        val requests = async { part(Part.REQUESTS, old?.requests) { api.openRequests() } }
        ServerData(state, ledger.await(), rewards.await(), requests.await(), missing.toSet())
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
    }
}
