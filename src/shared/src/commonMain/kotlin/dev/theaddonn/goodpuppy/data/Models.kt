package dev.theaddonn.goodpuppy.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.time.Instant

/** Lenient on purpose: PocketBase records carry many fields we don't need. */
val GpJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    isLenient = true
    explicitNulls = false
}

const val ROLE_OWNER = "owner"
const val ROLE_PUPPY = "puppy"

/** PocketBase writes "2026-11-29 09:21:40.984Z"; null for anything else. */
fun parseServerTime(text: String): Instant? = runCatching { Instant.parse(text.replace(' ', 'T')) }.getOrNull()

@Serializable
data class User(
    val id: String,
    val name: String = "",
    @SerialName("avatar_key") val avatarKey: String = "p1",
    val lang: String = "",
)

/** Only the id of `state.me` is relied on; name and avatar come from the login record, as on the web. */
@Serializable
data class Me(val id: String = "")

@Serializable
data class Pair(
    val id: String,
    val status: String = "",
    val currency: String = "",
    @SerialName("owner_label") val ownerLabel: String = "",
    @SerialName("owner_plural") val ownerPlural: String = "",
    @SerialName("puppy_label") val puppyLabel: String = "",
    @SerialName("puppy_plural") val puppyPlural: String = "",
    @SerialName("invite_code") val inviteCode: String = "",
    @SerialName("invite_expires") val inviteExpires: String = "",
)

@Serializable
data class Member(
    val id: String,
    val name: String = "",
    @SerialName("avatar_key") val avatarKey: String = "p1",
    val role: String = ROLE_PUPPY,
    val balance: Int = 0,
)

@Serializable
data class GpState(
    val pair: Pair? = null,
    val role: String? = null,
    val me: Me? = null,
    val members: List<Member> = emptyList(),
    val balance: Int = 0,
    val pending: Int = 0,
)

@Serializable
data class LedgerEntry(
    val id: String,
    val type: String = "",
    val reason: String = "",
    val amount: Int = 0,
    val created: String = "",
    val puppy: String = "",
    /** Id of the redemption this entry pays for; empty for points given by hand. */
    val redemption: String = "",
)

@Serializable
data class Reward(
    val id: String,
    val title: String = "",
    val description: String = "",
    val cost: Int = 0,
    val active: Boolean = true,
)

@Serializable
data class Redemption(
    val id: String,
    val status: String = "requested",
    @SerialName("requested_by") val requestedBy: String = "",
    val puppy: String = "",
    @SerialName("reward_title") val rewardTitle: String = "",
    val cost: Int = 0,
    val created: String = "",
    /** Id of the reward asked for. Only the mock is known to send it. */
    val reward: String = "",
) {
    /** Whether this asks for [wanted]: by id, or by title and price where the server sends no id. */
    fun isFor(wanted: Reward): Boolean =
        if (reward.isNotEmpty()) reward == wanted.id else rewardTitle == wanted.title && abs(cost) == wanted.cost
}

@Serializable
data class Page<T>(val items: List<T> = emptyList())

@Serializable
data class Inviter(
    val name: String = "",
    @SerialName("avatar_key") val avatarKey: String = "p1",
    val role: String = ROLE_OWNER,
)

@Serializable
data class InviteLabels(val owner: String? = null, val puppy: String? = null)

@Serializable
data class Invite(
    val inviter: Inviter,
    @SerialName("free_role") val freeRole: String = ROLE_PUPPY,
    val labels: InviteLabels? = null,
)

@Serializable
data class AuthResponse(val token: String, val record: User)

/** Everything one sync pulls from the server. The UI and the notifier both read this. */
@Serializable
data class ServerData(
    val state: GpState,
    /** Newest first, at most 100 (what the website shows). */
    val ledger: List<LedgerEntry> = emptyList(),
    /** All rewards visible to this user, cheapest first. */
    val rewards: List<Reward> = emptyList(),
    /** Redemptions still waiting for a decision, newest first. */
    val requests: List<Redemption> = emptyList(),
    /** Lists the server refused this time; their content above is old or empty. */
    val missing: Set<Part> = emptySet(),
)

enum class Part { LEDGER, REWARDS, REQUESTS }
