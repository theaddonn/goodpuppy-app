package dev.theaddonn.goodpuppy.notify

import dev.theaddonn.goodpuppy.platform.Note
import dev.theaddonn.goodpuppy.platform.NoteCategory
import dev.theaddonn.goodpuppy.platform.NotificationPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationAction
import platform.UserNotifications.UNNotificationActionOptionAuthenticationRequired
import platform.UserNotifications.UNNotificationActionOptionDestructive
import platform.UserNotifications.UNNotificationCategory
import platform.UserNotifications.UNNotificationInterruptionLevel
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import kotlin.coroutines.resume

/** The action ids are the ones the server's `redemptions/decide` takes. */
internal const val ACTION_APPROVE = "approve"
internal const val ACTION_REJECT = "reject"

internal const val INFO_OPEN = "open"
internal const val INFO_REQUEST = "request"

/** The iOS category of notifications with Approve and Reject buttons. */
private const val CATEGORY_DECISION = "decision"

internal class IosNotifications(
    /** What a lock screen with previews turned off shows, in the app's language. */
    private val hiddenTitle: () -> String,
) : NotificationPlatform {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    /** Tags taken back since they were last posted. */
    private val cancelled = MutableStateFlow(emptySet<String>())

    override suspend fun allowed(): Boolean = suspendCancellableCoroutine { continuation ->
        center.getNotificationSettingsWithCompletionHandler { settings ->
            val status = settings?.authorizationStatus
            continuation.resume(
                status == UNAuthorizationStatusAuthorized ||
                    status == UNAuthorizationStatusProvisional ||
                    status == UNAuthorizationStatusEphemeral,
            )
        }
    }

    /**
     * Returns once the system has taken in what was posted before, as the center answers in order.
     * For callers about to let the app be suspended.
     */
    suspend fun flush() {
        allowed()
    }

    // iOS has no channels; the categories only carry the buttons and the hidden-preview text.
    override fun setUp(
        names: Map<NoteCategory, String>,
        connectionName: String,
        approveLabel: String,
        rejectLabel: String,
    ) {
        val decisions = listOf(
            UNNotificationAction.actionWithIdentifier(
                ACTION_APPROVE,
                title = approveLabel,
                options = UNNotificationActionOptionAuthenticationRequired,
            ),
            UNNotificationAction.actionWithIdentifier(
                ACTION_REJECT,
                title = rejectLabel,
                options = UNNotificationActionOptionAuthenticationRequired or UNNotificationActionOptionDestructive,
            ),
        )
        val placeholder = hiddenTitle()
        fun category(id: String, actions: List<UNNotificationAction>) = UNNotificationCategory.categoryWithIdentifier(
            identifier = id,
            actions = actions,
            intentIdentifiers = emptyList<String>(),
            hiddenPreviewsBodyPlaceholder = placeholder,
            options = 0uL,
        )
        center.setNotificationCategories(
            names.keys.map { category(it.id, emptyList()) }.toSet() + category(CATEGORY_DECISION, decisions),
        )
    }

    // The system drops the request if notifications aren't allowed.
    override fun post(note: Note) {
        cancelled.update { it - note.tag }
        val content = UNMutableNotificationContent()
        // A title is cut off after a line or two; a lone sentence (an error, say) goes in the body.
        if (note.text.isEmpty()) {
            content.setBody(note.title)
        } else {
            content.setTitle(note.title)
            content.setBody(note.text)
        }
        content.setSound(UNNotificationSound.defaultSound)
        content.setThreadIdentifier(note.category.id)
        content.setCategoryIdentifier(if (note.decision != null) CATEGORY_DECISION else note.category.id)
        content.setUserInfo(
            buildMap<Any?, Any> {
                put(INFO_OPEN, note.open)
                note.decision?.let { put(INFO_REQUEST, it.requestId) }
            },
        )
        add(note.tag, content)
    }

    /** Whether [cancel] was called for [tag] since [track]. */
    fun wasCancelled(tag: String): Boolean = tag in cancelled.value

    fun track(tag: String) = cancelled.update { it - tag }

    /**
     * Puts a notification back without a sound or a banner. iOS removes a notification as soon as
     * one of its buttons is tapped, even if the decision then fails.
     */
    fun restore(request: UNNotificationRequest) {
        val content = request.content.mutableCopy() as UNMutableNotificationContent
        content.setSound(null)
        content.setInterruptionLevel(UNNotificationInterruptionLevel.UNNotificationInterruptionLevelPassive)
        add(request.identifier, content)
    }

    private fun add(tag: String, content: UNMutableNotificationContent) {
        center.addNotificationRequest(
            UNNotificationRequest.requestWithIdentifier(tag, content = content, trigger = null),
            withCompletionHandler = null,
        )
    }

    override fun cancel(tag: String) {
        cancelled.update { it + tag }
        center.removePendingNotificationRequestsWithIdentifiers(listOf(tag))
        center.removeDeliveredNotificationsWithIdentifiers(listOf(tag))
    }

    override fun cancelAll() {
        center.removeAllPendingNotificationRequests()
        center.removeAllDeliveredNotifications()
    }
}
