package dev.theaddonn.goodpuppy.notify

import dev.theaddonn.goodpuppy.data.GpState
import dev.theaddonn.goodpuppy.data.Prefs
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.i18n.amount
import dev.theaddonn.goodpuppy.platform.Decision
import dev.theaddonn.goodpuppy.platform.Note
import dev.theaddonn.goodpuppy.platform.NoteCategory
import dev.theaddonn.goodpuppy.platform.NotificationPlatform
import dev.theaddonn.goodpuppy.ui.paletteAccent
import kotlin.math.abs

const val OPEN_HOME = "home"
const val OPEN_LEDGER = "ledger"
const val OPEN_SHOP = "shop"

/** Words events as notifications and hands them to the system. */
class Notifier(private val platform: NotificationPlatform, private val prefs: Prefs) {
    private fun strings(state: GpState? = null) = Strings(prefs.settings.value.lang, state?.pair)

    /** Safe to call repeatedly; also renames the categories after a language change. */
    fun setUp(state: GpState? = null) {
        val t = strings(state)
        platform.setUp(
            mapOf(
                NoteCategory.REQUESTS to t["ch_requests"],
                NoteCategory.POINTS to t["ch_points"],
                NoteCategory.SHOP to t["ch_shop"],
                NoteCategory.GROUP to t["ch_group"],
            ),
            connectionName = t["ch_connection"],
            approveLabel = t["approve"],
            rejectLabel = t["reject"],
        )
    }

    suspend fun allowed(): Boolean = platform.allowed()

    fun show(events: List<Event>, state: GpState) {
        if (events.isEmpty()) return
        val t = strings(state)
        if (events.any { it is Event.RemovedFromGroup }) platform.cancelAll()
        for (event in events) {
            when (event) {
                is Event.Points -> {
                    val n = abs(event.entry.amount)
                    val gain = event.entry.amount > 0
                    val title = when {
                        event.forMe -> t(if (gain) "n_got" else "n_lost", "n" to n)
                        else -> t(if (gain) "n_other_got" else "n_other_lost", "n" to n, "name" to event.puppyName)
                    }
                    val reason =
                        if (event.entry.type == "manual") {
                            event.entry.reason
                        } else {
                            t["redeem"] + ": " + event.entry.reason.removePrefix("Canje: ")
                        }
                    post("entry:${event.entry.id}", NoteCategory.POINTS, title, reason, OPEN_LEDGER, t)
                }

                is Event.Requested -> post(
                    requestTag(event.request.id),
                    NoteCategory.REQUESTS,
                    t("n_request", "name" to event.byName),
                    "${event.request.rewardTitle} · ${t.amount(event.request.cost)}",
                    OPEN_HOME,
                    t,
                    decision = Decision(event.request.id, t["approve"], t["reject"]),
                )

                is Event.Resolved -> {
                    val title =
                        if (event.status == "cancelled" && !event.mine) {
                            t("n_cancelled_by", "name" to event.requesterName)
                        } else {
                            t[event.status]
                        }
                    // Another owner's decision only needs to clear the request notification.
                    if (event.mine || event.status == "cancelled") {
                        post(
                            "done:${event.request.id}",
                            NoteCategory.POINTS,
                            title,
                            "${event.request.rewardTitle} · ${t.amount(event.request.cost)}",
                            OPEN_HOME,
                            t,
                        )
                    }
                }

                is Event.NewReward -> post(
                    "reward:${event.reward.id}",
                    NoteCategory.SHOP,
                    t["n_new_reward"],
                    "${event.reward.title} · ${t.amount(event.reward.cost)}",
                    OPEN_SHOP,
                    t,
                )

                is Event.Joined -> post(
                    "member:${event.member.id}",
                    NoteCategory.GROUP,
                    t("n_joined", "name" to event.member.name),
                    t.role(event.member.role),
                    OPEN_HOME,
                    t,
                )

                is Event.Left -> post(
                    "member:${event.member.id}",
                    NoteCategory.GROUP,
                    t("n_left", "name" to event.member.name),
                    "",
                    OPEN_HOME,
                    t,
                )

                is Event.RoleChanged ->
                    post("role", NoteCategory.GROUP, t("n_role", "role" to t.role(event.role)), "", OPEN_HOME, t)

                is Event.PausedChanged ->
                    post(
                        "status",
                        NoteCategory.GROUP,
                        t[if (event.paused) "n_paused" else "n_resumed"],
                        "",
                        OPEN_HOME,
                        t,
                    )

                Event.RemovedFromGroup -> post("removed", NoteCategory.GROUP, t["n_removed"], "", OPEN_HOME, t)

                is Event.RequestClosed -> Unit
            }
        }
    }

    fun showError(message: String) {
        post("error", NoteCategory.GROUP, message, "", OPEN_HOME, strings())
    }

    fun cancelRequest(id: String) = platform.cancel(requestTag(id))

    fun cancelAll() = platform.cancelAll()

    private fun post(
        tag: String,
        category: NoteCategory,
        title: String,
        text: String,
        open: String,
        t: Strings,
        decision: Decision? = null,
    ) = platform.post(
        Note(
            tag,
            category,
            title,
            text,
            open,
            hiddenTitle = t["n_private"],
            accent = paletteAccent(prefs.settings.value.palette),
            decision = decision,
        ),
    )

    private fun requestTag(id: String) = "request:$id"
}
