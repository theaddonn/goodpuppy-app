package dev.theaddonn.goodpuppy

import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.SavedStateHandle
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.notify.BackgroundRefresh
import dev.theaddonn.goodpuppy.notify.IosNotifications
import dev.theaddonn.goodpuppy.notify.NotificationResponses
import dev.theaddonn.goodpuppy.platform.IosPlatform
import dev.theaddonn.goodpuppy.ui.AppViewModel
import dev.theaddonn.goodpuppy.ui.Root
import kotlin.experimental.ExperimentalNativeApi
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIViewController
import platform.UserNotifications.UNUserNotificationCenter

private const val SITE = "https://goodpuppy.app"
private const val KEY_PROGRESS = "progress"

/** The whole app, as the Swift shell sees it. Everything here is called on the main thread. */
object IosApp {
    private val notifications: IosNotifications =
        IosNotifications(hiddenTitle = { Strings(graph.prefs.settings.value.lang)["n_private"] })

    private val graph: Graph by lazy {
        Graph(
            IosPlatform(notifications) { signedIn ->
                if (signedIn) BackgroundRefresh.schedule() else BackgroundRefresh.cancel()
            },
            baseUrl(),
        )
    }

    // There is one window, and it lives as long as the process does.
    private val viewModel: AppViewModel by lazy {
        AppViewModel(graph, SavedStateHandle(), graph.platform.store.get(KEY_PROGRESS))
    }

    /** The notification center only holds its delegate weakly. */
    private var responses: NotificationResponses? = null

    /** Call from `application(_:didFinishLaunchingWithOptions:)`, before it returns. */
    fun start() {
        if (responses != null) return
        val delegate = NotificationResponses(graph, notifications, ::openLink)
        responses = delegate
        UNUserNotificationCenter.currentNotificationCenter().delegate = delegate
        BackgroundRefresh.register(graph, notifications)
        graph.start()
        NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIApplicationDidEnterBackgroundNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { _ ->
            graph.updateBackgroundWork()
            // iOS has no saved instance state, and may end the app while someone is in the browser.
            graph.platform.store.set(KEY_PROGRESS, viewModel.progress())
        }
    }

    /** A `goodpuppy://` link or a link to the website. */
    fun openLink(link: String) = viewModel.openLink(link)

    fun viewController(): UIViewController = ComposeUIViewController(
        configure = {
            // The screens apply imePadding themselves; moving the view as well would count twice.
            onFocusBehavior = OnFocusBehavior.DoNothing
        },
    ) { Root(viewModel) }

    /** Debug builds can be pointed at a mock server; release builds only ever talk to the site. */
    @OptIn(ExperimentalNativeApi::class)
    private fun baseUrl(): String {
        if (!kotlin.native.Platform.isDebugBinary) return SITE
        val override = NSProcessInfo.processInfo.environment["GP_BASE_URL"] as? String
        return override?.trimEnd('/')?.ifEmpty { null } ?: SITE
    }
}
