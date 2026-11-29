@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.theaddonn.goodpuppy.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSURL
import platform.UIKit.UIActivityItemSourceProtocol
import platform.UIKit.UIActivityType
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenNotificationSettingsURLString
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIPasteboard
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController
import platform.darwin.NSObject

internal class IosPlatform(
    override val notifications: NotificationPlatform,
    /** Asks for, or withdraws, the periodic background check. */
    private val backgroundRefresh: (signedIn: Boolean) -> Unit,
) : Platform {
    override val name = "iOS"
    override val store: KeyValueStore = UserDefaultsStore()
    override val secrets: KeyValueStore = KeychainStore()

    // iOS suspends apps on its own terms; nothing can hold the realtime stream open.
    override val supportsInstantNotifications = false

    override fun updateBackgroundWork(signedIn: Boolean, instant: Boolean) = backgroundRefresh(signedIn)

    // There is no permanent notification here.
    override fun openConnectionNotificationSettings() = Unit

    override fun keepAwake() = Unit

    override fun openUrl(url: String) {
        val target = NSURL.URLWithString(url) ?: return
        UIApplication.sharedApplication.openURL(target, options = emptyMap<Any?, Any>(), completionHandler = null)
    }

    override fun share(subject: String, text: String): Boolean {
        val presenter = topViewController() ?: return false
        val sheet =
            UIActivityViewController(activityItems = listOf(SharedText(subject, text)), applicationActivities = null)
        // On iPad the sheet is a popover and must be anchored somewhere: the middle, with no arrow.
        sheet.popoverPresentationController?.let { popover ->
            popover.sourceView = presenter.view
            popover.sourceRect = presenter.view.bounds.useContents {
                CGRectMake(size.width / 2, size.height / 2, 0.0, 0.0)
            }
            popover.permittedArrowDirections = 0uL
        }
        presenter.presentViewController(sheet, animated = true, completion = null)
        return true
    }

    override fun copy(text: String) {
        UIPasteboard.generalPasteboard.string = text
    }

    override fun openNotificationSettings() {
        // The notification page can be opened directly from iOS 16; before that, the app's page.
        val major = NSProcessInfo.processInfo.operatingSystemVersion.useContents { majorVersion }
        openUrl(if (major >= 16) UIApplicationOpenNotificationSettingsURLString else UIApplicationOpenSettingsURLString)
    }

    override fun linksNeedSetup(): Boolean = false

    override fun openLinkSettings() = Unit

    private fun topViewController(): UIViewController? {
        val windows = UIApplication.sharedApplication.connectedScenes
            .filterIsInstance<UIWindowScene>()
            .flatMap { it.windows }
            .filterIsInstance<UIWindow>()
        var top = (windows.firstOrNull { it.isKeyWindow() } ?: windows.firstOrNull())?.rootViewController ?: return null
        while (true) top = top.presentedViewController ?: return top
    }
}

/** The shared text, with a subject line for the targets that have one (Mail). */
private class SharedText(private val subject: String, private val text: String) :
    NSObject(),
    UIActivityItemSourceProtocol {
    override fun activityViewControllerPlaceholderItem(activityViewController: UIActivityViewController): Any = text

    @ObjCSignatureOverride
    override fun activityViewController(
        activityViewController: UIActivityViewController,
        itemForActivityType: UIActivityType,
    ): Any? = text

    @ObjCSignatureOverride
    override fun activityViewController(
        activityViewController: UIActivityViewController,
        subjectForActivityType: UIActivityType,
    ): String = subject
}
