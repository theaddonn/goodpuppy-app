@file:OptIn(ExperimentalForeignApi::class)

package dev.theaddonn.goodpuppy.notify

import dev.theaddonn.goodpuppy.Graph
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskInvalid
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationDefaultActionIdentifier
import platform.UserNotifications.UNNotificationInterruptionLevel
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

/** Taps on notifications and their buttons, and how they show while the app is open. */
internal class NotificationResponses(
    private val graph: Graph,
    private val notifications: IosNotifications,
    private val openLink: (String) -> Unit,
) : NSObject(),
    UNUserNotificationCenterDelegateProtocol {

    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        willPresentNotification: UNNotification,
        withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
    ) {
        val level = willPresentNotification.request.content.interruptionLevel
        withCompletionHandler(
            // A restored notification only goes back into the list.
            if (level == UNNotificationInterruptionLevel.UNNotificationInterruptionLevelPassive) {
                UNNotificationPresentationOptionList
            } else {
                UNNotificationPresentationOptionBanner or
                    UNNotificationPresentationOptionList or
                    UNNotificationPresentationOptionSound
            },
        )
    }

    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        didReceiveNotificationResponse: UNNotificationResponse,
        withCompletionHandler: () -> Unit,
    ) {
        val request = didReceiveNotificationResponse.notification.request
        val info = request.content.userInfo
        val action = didReceiveNotificationResponse.actionIdentifier
        val requestId = info[INFO_REQUEST] as? String
        when {
            action == UNNotificationDefaultActionIdentifier -> graph.scope.launch(Dispatchers.Main) {
                (info[INFO_OPEN] as? String)?.let { openLink("goodpuppy://open/$it") }
                withCompletionHandler()
            }

            (action == ACTION_APPROVE || action == ACTION_REJECT) && requestId != null -> {
                // The app was probably launched just for this; ask for time until it is through.
                val application = UIApplication.sharedApplication
                var task = UIBackgroundTaskInvalid
                fun endTask() {
                    if (task != UIBackgroundTaskInvalid) {
                        application.endBackgroundTask(task)
                        task = UIBackgroundTaskInvalid
                    }
                }
                task = application.beginBackgroundTaskWithName("decide") { endTask() }

                graph.scope.launch {
                    try {
                        notifications.track(request.identifier)
                        graph.decide(requestId, action)
                        // decide() takes the notification back unless the request is still open.
                        if (!notifications.wasCancelled(request.identifier) && graph.prefs.session.value != null) {
                            notifications.restore(request)
                        }
                        notifications.flush()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Escaping the scope would end the process.
                        println("Decision failed: $e")
                        notifications.restore(request)
                    } finally {
                        withContext(NonCancellable + Dispatchers.Main) {
                            withCompletionHandler()
                            endTask()
                        }
                    }
                }
            }

            else -> withCompletionHandler()
        }
    }
}
