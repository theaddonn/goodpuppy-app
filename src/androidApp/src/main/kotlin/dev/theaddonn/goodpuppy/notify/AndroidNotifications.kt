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
import dev.theaddonn.goodpuppy.platform.Note
import dev.theaddonn.goodpuppy.platform.NoteCategory
import dev.theaddonn.goodpuppy.platform.NotificationPlatform

internal const val CHANNEL_CONNECTION = "connection"
private const val ID = 1

class AndroidNotifications(private val context: Context) : NotificationPlatform {
    private val manager = NotificationManagerCompat.from(context)

    override suspend fun allowed(): Boolean = allowedNow()

    private fun allowedNow(): Boolean = (
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) && manager.areNotificationsEnabled()

    // The Approve and Reject labels travel with each notification here.
    override fun setUp(
        names: Map<NoteCategory, String>,
        connectionName: String,
        approveLabel: String,
        rejectLabel: String,
    ) {
        val channels = names.map { (category, name) ->
            val importance =
                if (category == NoteCategory.REQUESTS) {
                    NotificationManagerCompat.IMPORTANCE_HIGH
                } else {
                    NotificationManagerCompat.IMPORTANCE_DEFAULT
                }
            channel(category.id, name, importance)
        }
        manager.createNotificationChannelsCompat(
            channels + channel(CHANNEL_CONNECTION, connectionName, NotificationManagerCompat.IMPORTANCE_MIN),
        )
    }

    private fun channel(id: String, name: String, importance: Int) =
        NotificationChannelCompat.Builder(id, importance).setName(name).build()

    @SuppressLint("MissingPermission") // checked by allowedNow()
    override fun post(note: Note) {
        if (!allowedNow()) return
        val publicVersion = base(note.category.id, note.accent).setContentTitle(note.hiddenTitle).build()
        val builder = base(note.category.id, note.accent)
            .setContentTitle(note.title)
            .setContentText(note.text.ifEmpty { null })
            .setStyle(if (note.text.length > 40) NotificationCompat.BigTextStyle().bigText(note.text) else null)
            .setContentIntent(open(note.open))
            .setAutoCancel(true)
            // Lock screens set to hide sensitive content show only "New activity".
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
        note.decision?.let {
            builder.addAction(decision(it.requestId, "approve", it.approveLabel))
            builder.addAction(decision(it.requestId, "reject", it.rejectLabel))
        }
        manager.notify(note.tag, ID, builder.build())
    }

    override fun cancel(tag: String) = manager.cancel(tag, ID)

    override fun cancelAll() = manager.cancelAll()

    /** The permanent notification behind the instant-notification service. */
    fun connectionNotification(title: String, accent: Int): Notification = base(CHANNEL_CONNECTION, accent)
        .setContentTitle(title)
        .setContentIntent(open(OPEN_HOME))
        .setOngoing(true)
        .setShowWhen(false)
        .build()

    private fun base(channel: String, accent: Int) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_paw)
        .setColor(accent)

    private fun open(target: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setData("goodpuppy://open/$target".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun decision(id: String, action: String, label: String): NotificationCompat.Action {
        val intent = Intent(context, DecisionReceiver::class.java)
            // A distinct data URI keeps the PendingIntents of different buttons apart.
            .setData("goodpuppy://decide/$id/$action".toUri())
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Action.Builder(R.drawable.ic_paw, label, pending)
            .setAuthenticationRequired(true)
            .build()
    }
}
