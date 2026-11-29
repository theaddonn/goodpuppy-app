package dev.theaddonn.goodpuppy.ui

import android.Manifest
import android.app.Activity
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.theaddonn.goodpuppy.shared.R

private fun nunito(weight: Int) = Font(
    R.font.nunito,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

actual val Nunito: FontFamily = FontFamily(nunito(400), nunito(500), nunito(600), nunito(700), nunito(800))

actual val platformTextStyle: PlatformTextStyle? = PlatformTextStyle(includeFontPadding = false)

@Composable
actual fun SystemBars(dark: Boolean, followsSystem: Boolean) {
    val view = LocalView.current
    // The system resets the icons when its own theme changes. Reading this runs us again then.
    val configuration = LocalConfiguration.current
    SideEffect {
        configuration.uiMode
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}

@Composable
actual fun rememberAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    fun read() = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    var enabled by remember { mutableStateOf(read()) }
    // The user may have just come back from the system settings.
    LifecycleResumeEffect(Unit) {
        enabled = read()
        onPauseOrDispose {}
    }
    return enabled
}

@Composable
actual fun rememberNotificationPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val result = rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { result.value(it) }
    // Before Android 13 there is no dialog to show.
    return {
        if (Build.VERSION.SDK_INT >=
            33
        ) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            result.value(false)
        }
    }
}

// A finger scrolls, and the page shows how far by itself.
@Composable
actual fun Scrollbar(state: ScrollState, modifier: Modifier) = Unit
