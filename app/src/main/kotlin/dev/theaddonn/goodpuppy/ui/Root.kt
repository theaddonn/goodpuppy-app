package dev.theaddonn.goodpuppy.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.data.Settings
import dev.theaddonn.goodpuppy.data.User
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.ui.screens.AccountScreen
import dev.theaddonn.goodpuppy.ui.screens.InviteScreen
import dev.theaddonn.goodpuppy.ui.screens.JoinScreen
import dev.theaddonn.goodpuppy.ui.screens.LangScreen
import dev.theaddonn.goodpuppy.ui.screens.LoginScreen
import dev.theaddonn.goodpuppy.ui.screens.MainScreen
import dev.theaddonn.goodpuppy.ui.screens.PairScreen
import dev.theaddonn.goodpuppy.ui.screens.ProfileScreen
import dev.theaddonn.goodpuppy.ui.screens.SplashScreen
import dev.theaddonn.goodpuppy.ui.screens.WelcomeScreen

/** What every screen needs. Recreated whenever one of the values changes. */
class Env(
    val vm: AppViewModel,
    val t: Strings,
    val settings: Settings,
    val data: ServerData?,
    /** The login record: the signed-in user's name and avatar. */
    val user: User?,
) {
    val myId: String get() = data?.state?.me?.id?.ifEmpty { null } ?: user?.id.orEmpty()

    val graph get() = vm.graph
}

@Composable
fun Root(vm: AppViewModel) {
    val settings by vm.graph.prefs.settings.collectAsStateWithLifecycle()
    val session by vm.graph.prefs.session.collectAsStateWithLifecycle()
    val data by vm.graph.engine.data.collectAsStateWithLifecycle()
    val env = Env(vm, Strings(settings.lang, data?.state?.pair), settings, data, session?.user)
    val palette = palette(settings.palette, settings.dark)
    val sheet = remember { mutableStateOf<SheetSpec?>(null) }
    val route = vm.route

    // Signed out (or the server rejected the token): nothing behind a login stays on screen.
    LaunchedEffect(session == null, route) {
        val needsAccount = route is Route.Main || route is Route.Invite || route == Route.PairUp
        if (session == null && needsAccount) vm.reset(Route.Welcome)
    }

    SystemBars(dark = palette.dark)
    AskForNotifications(env, active = session != null && (route is Route.Main || route is Route.Invite))

    CompositionLocalProvider(
        LocalPalette provides palette,
        LocalSheetHost provides sheet,
        LocalTextSelectionColors provides TextSelectionColors(palette.ac, palette.ac.copy(alpha = 0.35f)),
    ) {
        BackHandler(enabled = vm.canGoBack, onBack = vm::back)
        Box(Modifier.fillMaxSize().background(palette.bg).imePadding()) {
            // A fresh composition per route, as the website gets a fresh page.
            key(route) {
                when (route) {
                    Route.Splash -> SplashScreen(env)
                    is Route.Lang -> LangScreen(env, route.next)
                    Route.Welcome -> WelcomeScreen(env)
                    Route.Profile -> ProfileScreen(env)
                    Route.Account -> AccountScreen(env)
                    is Route.Join -> JoinScreen(env, route.code)
                    Route.PairUp -> PairScreen(env)
                    is Route.Invite -> InviteScreen(env, route.add, route.fresh)
                    Route.Login -> LoginScreen(env)
                    is Route.Main -> MainScreen(env, route.tab)
                }
            }
            val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            Box(Modifier.fillMaxWidth().height(top).background(palette.bg))
            ModeButton(env, Modifier.padding(start = 16.dp, top = 10.dp + top))
            sheet.value?.let { SheetLayer(it) }
            if (vm.toast.isNotEmpty()) {
                Txt(
                    vm.toast,
                    font(16, 700, palette.bg).copy(textAlign = TextAlign.Center),
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 16.dp, end = 16.dp, bottom = 96.dp + navBottom())
                        .widthIn(max = 440.dp)
                        .fillMaxWidth()
                        .background(palette.tx, RoundedCornerShape(16.dp))
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun ModeButton(env: Env, modifier: Modifier) {
    val c = colors
    val moon = remember { PathParser().parsePathString("M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z").toPath() }
    val label = env.t["dark_mode"]
    Box(
        modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(c.chip)
            .tap { env.graph.prefs.updateSettings { it.copy(dark = !it.dark) } }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            scale(size.width / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                drawPath(moon, c.tx, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@Composable
private fun SystemBars(dark: Boolean) {
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}

/** Asks once, when there is first something to be notified about. */
@Composable
private fun AskForNotifications(env: Env, active: Boolean) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(active) {
        if (active && Build.VERSION.SDK_INT >= 33 && !env.graph.prefs.askedNotificationPermission) {
            env.graph.prefs.askedNotificationPermission = true
            if (!env.graph.notifier.allowed()) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

fun Context.openWeb(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
}
