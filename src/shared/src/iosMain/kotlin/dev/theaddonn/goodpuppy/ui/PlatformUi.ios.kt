@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.theaddonn.goodpuppy.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.dataWithContentsOfFile
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.posix.memcpy

/** The font file is copied into the app bundle by the Xcode project. */
private val nunitoBytes: ByteArray by lazy {
    val path = NSBundle.mainBundle.pathForResource("nunito", ofType = "ttf") ?: return@lazy ByteArray(0)
    val data = NSData.dataWithContentsOfFile(path) ?: return@lazy ByteArray(0)
    ByteArray(data.length.toInt()).also { bytes ->
        if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
    }
}

private fun nunito(weight: Int) = Font(
    identity = "nunito-$weight",
    getData = { nunitoBytes },
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

actual val Nunito: FontFamily by lazy {
    // Without the file (unit tests, a misbuilt bundle) the system font beats a crash.
    if (nunitoBytes.isEmpty()) {
        FontFamily.Default
    } else {
        FontFamily(nunito(400), nunito(500), nunito(600), nunito(700), nunito(800))
    }
}

actual val platformTextStyle: PlatformTextStyle? = null

@Composable
actual fun SystemBars(dark: Boolean, followsSystem: Boolean) {
    SideEffect {
        // The status bar picks its icon color from the window's style. An override also hides the
        // system's own setting from the app, so there is none while following it.
        val style =
            when {
                followsSystem -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
                dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
                else -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            }
        UIApplication.sharedApplication.windows.forEach { (it as? UIWindow)?.overrideUserInterfaceStyle = style }
    }
}

@Composable
actual fun rememberAnimationsEnabled(): Boolean {
    var enabled by remember { mutableStateOf(!UIAccessibilityIsReduceMotionEnabled()) }
    // The user may have just come back from the system settings.
    LifecycleResumeEffect(Unit) {
        enabled = !UIAccessibilityIsReduceMotionEnabled()
        onPauseOrDispose {}
    }
    return enabled
}

@Composable
actual fun rememberNotificationPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val result = rememberUpdatedState(onResult)
    val scope = rememberCoroutineScope()
    return {
        UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(
            UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge,
        ) { granted, _ ->
            // The answer arrives on a background queue.
            scope.launch(Dispatchers.Main) { result.value(granted) }
        }
    }
}

// A finger scrolls, and the page shows how far by itself.
@Composable
actual fun Scrollbar(state: ScrollState, modifier: Modifier) = Unit
