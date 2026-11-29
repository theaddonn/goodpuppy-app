package dev.theaddonn.goodpuppy.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import dev.theaddonn.goodpuppy.MainActivity
import dev.theaddonn.goodpuppy.R
import dev.theaddonn.goodpuppy.data.GpState
import dev.theaddonn.goodpuppy.data.Prefs
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.i18n.amount
import dev.theaddonn.goodpuppy.ui.paletteAccent
import kotlin.math.abs

class Notifier(private val context: Context, private val prefs: Prefs) {
    private val manager = NotificationManagerCompat.from(context)

    private fun strings(state: GpState? = null) = Strings(prefs.settings.value.lang, state?.pair)

    /** Safe to call repeatedly; also renames the channels after a language change. */
    fun createChannels(state: GpState? = null) {
        val t = strings(state)
        manager.createNotificationChannelsCompat(
            listOf(
                channel(CH_REQUESTS, t["ch_requests"], NotificationManagerCompat.IMPORTANCE_HIGH),
                channel(CH_POINTS, t["ch_points"], NotificationManagerCompat.IMPORTANCE_DEFAULT),
                channel(CH_SHOP, t["ch_shop"], NotificationManagerCompat.IMPORTANCE_DEFAULT),
                channel(CH_GROUP, t["ch_group"], NotificationManagerCompat.IMPORTANCE_DEFAULT),
                channel(CH_CONNECTION, t["ch_connection"], NotificationManagerCompat.IMPORTANCE_MIN),
            ),
        )
    }

    private fun channel(id: String, name: String, importance: Int) =
        NotificationChannelCompat.Builder(id, importance).setName(name).build()

    fun allowed(): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED) && manager.areNotificationsEnabled()

    fun show(events: List<Event>, state: GpState) {
        if (events.isEmpty()) return
        val t = strings(state)
        if (events.any { it is Event.RemovedFromGroup }) manager.cancelAll()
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
                        if (event.entry.type == "manual") event.entry.reason
                        else t["redeem"] + ": " + event.entry.reason.removePrefix("Canje: ")
                    post("entry:${event.entry.id}", CH_POINTS, title, reason, OPEN_LEDGER, t)
                }

                is Event.Requested -> post(
                    requestTag(event.request.id), CH_REQUESTS,
                    t("n_request", "name" to event.byName),
                    "${event.request.rewardTitle} · ${t.amount(event.request.cost)}",
                    OPEN_HOME, t,
                ) {
                    addAction(decision(event.request.id, "approve", t["approve"]))
                    addAction(decision(event.request.id, "reject", t["reject"]))
                }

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
                            "done:${event.request.id}", CH_POINTS, title,
                            "${event.request.rewardTitle} · ${t.amount(event.request.cost)}",
                            OPEN_HOME, t,
                        )
                    }
                }

                is Event.NewReward -> post(
                    "reward:${event.reward.id}", CH_SHOP, t["n_new_reward"],
                    "${event.reward.title} · ${t.amount(event.reward.cost)}", OPEN_SHOP, t,
                )

                is Event.Joined -> post(
                    "member:${event.member.id}", CH_GROUP,
                    t("n_joined", "name" to event.member.name), t.role(event.member.role), OPEN_HOME, t,
                )

                is Event.Left -> post(
                    "member:${event.member.id}", CH_GROUP,
                    t("n_left", "name" to event.member.name), "", OPEN_HOME, t,
                )

                is Event.RoleChanged ->
                    post("role", CH_GROUP, t("n_role", "role" to t.role(event.role)), "", OPEN_HOME, t)

                is Event.PausedChanged ->
                    post("status", CH_GROUP, t[if (event.paused) "n_paused" else "n_resumed"], "", OPEN_HOME, t)

                Event.RemovedFromGroup -> post("removed", CH_GROUP, t["n_removed"], "", OPEN_HOME, t)

                is Event.RequestClosed -> Unit
            }
        }
    }

    fun showError(message: String) {
        post("error", CH_GROUP, message, "", OPEN_HOME, strings())
    }

    fun cancelRequest(id: String) = manager.cancel(requestTag(id), ID)

    fun cancelAll() = manager.cancelAll()

    /** The permanent notification behind the instant-notification service. */
    fun connectionNotification(): Notification = base(CH_CONNECTION, strings())
        .setContentTitle(strings()["n_listening"])
        .setContentIntent(open(OPEN_HOME))
        .setOngoing(true)
        .setShowWhen(false)
        .build()

    @SuppressLint("MissingPermission") // checked by allowed()
    private fun post(
        tag: String,
        channel: String,
        title: String,
        text: String,
        open: String,
        t: Strings,
        extra: NotificationCompat.Builder.() -> Unit = {},
    ) {
        if (!allowed()) return
        val publicVersion = base(channel, t).setContentTitle(t["n_private"]).build()
        val builder = base(channel, t)
            .setContentTitle(title)
            .setContentText(text.ifEmpty { null })
            .setStyle(if (text.length > 40) NotificationCompat.BigTextStyle().bigText(text) else null)
            .setContentIntent(open(open))
            .setAutoCancel(true)
            // Lock screens set to hide sensitive content show only "New activity".
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
        builder.extra()
        manager.notify(tag, ID, builder.build())
    }

    private fun base(channel: String, t: Strings) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_paw)
        .setColor(paletteAccent(prefs.settings.value.palette))

    private fun open(target: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setData("goodpuppy://open/$target".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun decision(id: String, action: String, label: String): NotificationCompat.Action {
        val intent = Intent(context, DecisionReceiver::class.java)
            // A distinct data URI keeps the PendingIntents of different buttons apart.
            .setData("goodpuppy://decide/$id/$action".toUri())
        val pending = PendingIntent.getBroadcast(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Action.Builder(R.drawable.ic_paw, label, pending)
            .setAuthenticationRequired(true)
            .build()
    }

    private fun requestTag(id: String) = "request:$id"

    companion object {
        const val CH_REQUESTS = "requests"
        const val CH_POINTS = "points"
        const val CH_SHOP = "shop"
        const val CH_GROUP = "group"
        const val CH_CONNECTION = "connection"
        const val OPEN_HOME = "home"
        const val OPEN_LEDGER = "ledger"
        const val OPEN_SHOP = "shop"
        private const val ID = 1
    }
}
