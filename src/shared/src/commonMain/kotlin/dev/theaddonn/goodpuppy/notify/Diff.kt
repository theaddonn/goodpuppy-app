package dev.theaddonn.goodpuppy.notify

import dev.theaddonn.goodpuppy.data.LedgerEntry
import dev.theaddonn.goodpuppy.data.Member
import dev.theaddonn.goodpuppy.data.Part
import dev.theaddonn.goodpuppy.data.ROLE_OWNER
import dev.theaddonn.goodpuppy.data.ROLE_PUPPY
import dev.theaddonn.goodpuppy.data.Redemption
import dev.theaddonn.goodpuppy.data.Reward
import dev.theaddonn.goodpuppy.data.ServerData
import kotlinx.serialization.Serializable

/** What this device has already seen. News is whatever differs from it. */
@Serializable
data class Snapshot(
    val userId: String,
    val pairId: String? = null,
    val status: String = "",
    val role: String = "",
    val members: List<Member> = emptyList(),
    /** Null until the list has loaded once; until then nothing in it counts as new. */
    val ledgerIds: Set<String>? = null,
    /** `created` of the newest entry seen; PocketBase timestamps sort as strings. */
    val newestEntry: String = "",
    /** Every reward ever seen visible, so hiding and showing one is not news twice. */
    val rewardIds: Set<String>? = null,
    val requests: List<Redemption>? = null,
)

sealed interface Event {
    data class Points(val entry: LedgerEntry, val puppyName: String, val forMe: Boolean) : Event
    data class Requested(val request: Redemption, val byName: String) : Event

    /** A request is no longer open. The engine looks up how it ended. */
    data class RequestClosed(val request: Redemption) : Event
    data class Resolved(val request: Redemption, val status: String, val requesterName: String, val mine: Boolean) :
        Event
    data class NewReward(val reward: Reward) : Event
    data class Joined(val member: Member) : Event
    data class Left(val member: Member) : Event
    data class RoleChanged(val role: String) : Event
    data class PausedChanged(val paused: Boolean) : Event
    data object RemovedFromGroup : Event
}

/**
 * [stillOpen] keeps closed requests in the baseline when how they ended couldn't be looked up, so
 * the next sync tries again.
 */
fun snapshotOf(
    previous: Snapshot?,
    userId: String,
    data: ServerData,
    stillOpen: List<Redemption> = emptyList(),
): Snapshot {
    val pair = data.state.pair ?: return Snapshot(userId)
    val same = previous?.takeIf { it.userId == userId && it.pairId == pair.id }
    val ledger = data.ledger.takeUnless { Part.LEDGER in data.missing }
    val rewards = data.rewards.takeUnless { Part.REWARDS in data.missing }
    val requests = data.requests.takeUnless { Part.REQUESTS in data.missing }
    return Snapshot(
        userId = userId,
        pairId = pair.id,
        status = pair.status,
        role = data.state.role.orEmpty(),
        members = data.state.members,
        ledgerIds = ledger?.mapTo(mutableSetOf()) { it.id } ?: same?.ledgerIds,
        newestEntry = maxOf(ledger?.maxOfOrNull { it.created }.orEmpty(), same?.newestEntry.orEmpty()),
        rewardIds = rewards?.let { list -> same?.rewardIds.orEmpty() + list.filter { it.active }.map { it.id } }
            ?: same?.rewardIds,
        requests = requests?.let { it + stillOpen } ?: same?.requests,
    )
}

/** Pure comparison of the last seen state with a fresh sync. A first sync is never news. */
fun diff(previous: Snapshot?, userId: String, data: ServerData): List<Event> {
    if (previous == null || previous.userId != userId) return emptyList()
    val pair = data.state.pair
        ?: return if (previous.pairId != null) listOf(Event.RemovedFromGroup) else emptyList()
    if (previous.pairId != pair.id) return emptyList()

    val role = data.state.role.orEmpty()
    val names = (previous.members + data.state.members).associate { it.id to it.name }
    val events = mutableListOf<Event>()

    if (previous.role.isNotEmpty() && role != previous.role) events += Event.RoleChanged(role)

    val before = previous.members.mapTo(mutableSetOf()) { it.id }
    val now = data.state.members.mapTo(mutableSetOf()) { it.id }
    data.state.members.filter { it.id !in before && it.id != userId }.forEach { events += Event.Joined(it) }
    previous.members.filter { it.id !in now && it.id != userId }.forEach { events += Event.Left(it) }

    if (previous.status == "active" && pair.status == "paused") events += Event.PausedChanged(true)
    if (previous.status == "paused" && pair.status == "active") events += Event.PausedChanged(false)

    val seen = previous.ledgerIds
    if (seen != null && Part.LEDGER !in data.missing) {
        // Oldest first, so the newest notification ends up on top.
        data.ledger
            .filter { it.id !in seen && it.created >= previous.newestEntry }
            .filter { role != ROLE_PUPPY || it.puppy == userId }
            .sortedBy { it.created }
            .forEach { events += Event.Points(it, names[it.puppy].orEmpty(), it.puppy == userId) }
    }

    val openBefore = previous.requests
    if (openBefore != null && Part.REQUESTS !in data.missing) {
        val before = openBefore.mapTo(mutableSetOf()) { it.id }
        val now = data.requests.mapTo(mutableSetOf()) { it.id }
        if (role == ROLE_OWNER) {
            data.requests
                .filter { it.id !in before && it.requestedBy != userId }
                .forEach { events += Event.Requested(it, names[it.requestedBy].orEmpty()) }
        }
        openBefore.filter { it.id !in now }.forEach { events += Event.RequestClosed(it) }
    }

    val announced = previous.rewardIds
    if (role == ROLE_PUPPY && announced != null && Part.REWARDS !in data.missing) {
        data.rewards
            .filter { it.active && it.id !in announced }
            .forEach { events += Event.NewReward(it) }
    }
    return events
}

/** The server's closing status as one of "approved", "rejected", "cancelled" or "redeem" (unknown). */
fun outcome(status: String): String = when (status.lowercase()) {
    "approved", "accepted" -> "approved"
    "rejected", "denied" -> "rejected"
    "cancelled", "canceled" -> "cancelled"
    else -> "redeem"
}

/**
 * A redemption also shows up as a ledger entry (type other than "manual"). When the same sync
 * already reports the request or its approval, report it once, as that.
 */
fun withoutEchoes(events: List<Event>): List<Event> {
    val told = events.mapNotNull { event ->
        when {
            event is Event.Requested -> event.request
            event is Event.Resolved && event.status == "approved" -> event.request
            else -> null
        }
    }.toMutableList()
    return events.filterNot { event ->
        if (event !is Event.Points || event.entry.type == "manual") return@filterNot false
        val match = told.indexOfFirst {
            if (event.entry.redemption.isNotEmpty()) {
                it.id == event.entry.redemption
            } else {
                it.cost == -event.entry.amount && it.puppy.ifEmpty { it.requestedBy } == event.entry.puppy
            }
        }
        if (match >= 0) told.removeAt(match)
        match >= 0
    }
}

/** Events caused by deciding on redemption [id] here. */
fun Event.concerns(id: String): Boolean = when (this) {
    is Event.Resolved -> request.id == id
    is Event.RequestClosed -> request.id == id
    else -> false
}
