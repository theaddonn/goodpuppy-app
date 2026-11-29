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
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlinx.atomicfu.locks.withLock as locked

/**
 * What is on screen is old: [at] is when it was read, in epoch milliseconds. [unreachable] says that
 * the server couldn't be reached since, rather than that it answered with an error.
 */
data class Outdated(val at: Long, val unreachable: Boolean)

@Serializable
private data class Saved(val user: String, val server: String, val at: Long, val data: ServerData)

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

    private val _outdated = MutableStateFlow<Outdated?>(null)

    /** Null while [data] is as the server last had it. */
    val outdated: StateFlow<Outdated?> = _outdated.asStateFlow()

    /** When all of [data] was last read; 0 if nothing has been. */
    private var readAt = 0L

    /** The copy last written, to spare the disk a write when nothing has changed. */
    private var kept: Saved? = null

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

    /**
     * For a start without a server: puts the copy kept on this device on screen, marked as old.
     * False if there is none for this account, or none of a group to show.
     */
    fun restore(unreachable: Boolean): Boolean = writes.locked {
        if (_data.value == null) {
            val saved = copy() ?: return@locked false
            _data.value = saved.data
            readAt = saved.at
        }
        if (!isWorthShowing(_data.value)) return@locked false
        _outdated.value = Outdated(readAt, unreachable)
        true
    }

    /** Whether [restore] has something to show. */
    fun hasCopy(): Boolean = writes.locked { isWorthShowing(_data.value ?: copy()?.data) }

    /** Drops what was read, for when it is known to be wrong, as after leaving the group. */
    fun forget() = writes.locked {
        _data.value = null
        _outdated.value = null
        readAt = 0
        kept = null
        prefs.cache = null
    }

    fun reset() = writes.locked {
        forget()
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
        val fresh = try {
            fetch(_data.value)
        } catch (e: ApiException) {
            if (!e.isAuthFailure) failed(session.user.id, unreachable = e.status == 0)
            throw e
        }
        val userId = fresh.state.me?.id?.ifEmpty { null } ?: session.user.id
        val previous = prefs.snapshot?.let { runCatching { GpJson.decodeFromString<Snapshot>(it) }.getOrNull() }
        val (events, unresolved) = resolve(diff(previous, userId, fresh), userId, fresh)

        writes.locked {
            // Signed out or switched accounts while the requests were in flight.
            if (prefs.session.value?.user?.id != session.user.id) throw ApiException(0, "")
            _data.value = fresh
            keep(session.user.id, fresh)
            val next = snapshotOf(previous, userId, fresh, unresolved)
            prefs.snapshot = GpJson.encodeToString(Snapshot.serializer(), next)

            events.filterIsInstance<Event.Resolved>().forEach { notifier.cancelRequest(it.request.id) }
            events.filterIsInstance<Event.RequestClosed>().forEach { notifier.cancelRequest(it.request.id) }
            notifier.show(withoutEchoes(events).filterNot { event -> ownChanges.any { it(event) } }, fresh.state)
            ownChanges.clear()
        }
        return fresh
    }

    private fun failed(user: String, unreachable: Boolean) = writes.locked {
        if (_data.value != null && prefs.session.value?.user?.id == user) {
            _outdated.value = Outdated(readAt, unreachable)
        }
    }

    /** The copy on this device, if it is this account's and this server's. */
    private fun copy(): Saved? {
        val saved = prefs.cache?.let { runCatching { GpJson.decodeFromString<Saved>(it) }.getOrNull() } ?: return null
        return saved.takeIf { it.user == prefs.session.value?.user?.id && it.server == api.baseUrl }
    }

    private fun isWorthShowing(data: ServerData?): Boolean {
        val pair = data?.state?.pair ?: return false
        return pair.status != "pending"
    }

    /** [fresh] has just been read: nothing on screen is old, and it may be worth a copy. */
    private fun keep(user: String, fresh: ServerData) {
        val now = Clock.System.now().toEpochMilliseconds()
        _outdated.value = null
        // A refused list is old or empty: no reason to call the rest old, nor to replace a whole copy.
        if (fresh.missing.isNotEmpty()) {
            if (readAt == 0L) readAt = now
            if (copy()?.data?.state?.pair?.id != fresh.state.pair?.id) prefs.cache = null
            return
        }
        readAt = now
        if (!isWorthShowing(fresh)) {
            prefs.cache = null
            return
        }
        val last = kept
        val unchanged = last != null && last.user == user && last.data == fresh && now - last.at < REWRITE_AFTER
        if (unchanged && prefs.cache != null) return
        val saved = Saved(user, api.baseUrl, now, fresh)
        prefs.cache = GpJson.encodeToString(Saved.serializer(), saved)
        kept = saved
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

        // How far behind the time on an unchanged copy may fall.
        const val REWRITE_AFTER = 15 * 60 * 1000L
    }
}
