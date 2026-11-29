package dev.theaddonn.goodpuppy.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.data.Settings
import dev.theaddonn.goodpuppy.data.User
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.notify.Outdated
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

/** True on Linux, Windows and macOS, where there is a mouse pointer and nothing to pull a page with. */
val LocalDesktop = staticCompositionLocalOf { false }

/** What every screen needs. Recreated whenever one of the values changes. */
class Env(
    val vm: AppViewModel,
    val t: Strings,
    val settings: Settings,
    val data: ServerData?,
    /** The login record: the signed-in user's name and avatar. */
    val user: User?,
    /** Set while [data] is old because the server can't be read. */
    val outdated: Outdated? = null,
) {
    val myId: String get() = data?.state?.me?.id?.ifEmpty { null } ?: user?.id.orEmpty()

    val graph get() = vm.graph

    /** Asks the server for news now, for someone who pulled a page down. */
    suspend fun refresh() {
        try {
            graph.engine.sync()
        } catch (e: ApiException) {
            vm.showToast(vm.strings.serverError(e.status, e.serverMessage))
        }
    }
}

@Composable
fun Root(vm: AppViewModel, splash: SystemSplash = SystemSplash()) {
    val settings by vm.graph.prefs.settings.collectAsStateWithLifecycle()
    val session by vm.graph.prefs.session.collectAsStateWithLifecycle()
    val data by vm.graph.engine.data.collectAsStateWithLifecycle()
    val outdated by vm.graph.engine.outdated.collectAsStateWithLifecycle()
    val env = Env(vm, Strings(settings.lang, data?.state?.pair), settings, data, session?.user, outdated)
    val dark = when (settings.mode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val target = palette(settings.palette, dark)
    val sheet = remember { mutableStateOf<SheetSpec?>(null) }
    val route = vm.route

    // Signed out (or the server rejected the token): nothing behind a login stays on screen.
    LaunchedEffect(session == null, route) {
        val needsAccount = route is Route.Main || route is Route.Invite || route == Route.PairUp
        if (session == null && needsAccount) vm.reset(Route.Welcome)
    }

    // Live updates for as long as the app is on screen and signed in.
    val userId = session?.user?.id
    LifecycleStartEffect(userId) {
        if (userId != null) vm.graph.realtime.acquire()
        onStopOrDispose { if (userId != null) vm.graph.realtime.release() }
    }

    SayWhenItChanges(vm)

    val moving = rememberAnimationsEnabled()
    val launch = remember(vm) { LaunchState() }
    // Only from the splash screen: a window recreated half-way through goes straight to its page.
    val fromSplash = remember(vm) { vm.route == Route.Splash }
    // Not for someone who asked for less motion.
    val launching = vm.launching && fromSplash && moving
    LaunchedEffect(moving) { if (!moving) vm.launched() }
    val splashDark = splash.dark ?: isSystemInDarkTheme()
    AskForNotifications(env, active = !launching && session != null && (route is Route.Main || route is Route.Invite))

    CompositionLocalProvider(LocalMotion provides moving) {
        val palette = fading(target)
        // The icons change over when the page under them does, not before.
        val behind = if (launching && !launch.themed) splashDark else palette.bg.luminance() < 0.4f
        SystemBars(dark = behind, followsSystem = settings.mode == "system")
        // The badge is the user's own avatar colour where that is already known, so it arrives unchanged.
        val badge = session?.user?.takeIf { settings.langChosen }?.let { avatarDisc(it.avatarKey) } ?: target.pk
        val welcome = Welcome(launch, palette("rosa", splashDark), splash.paw, badge).takeIf { launching }
        Themed(env, palette, sheet, welcome)
    }
}

/** A launch animation that is still running. */
private class Welcome(val state: LaunchState, val splash: Palette, val systemPaw: Boolean, val badge: Color)

@Composable
private fun Themed(env: Env, palette: Palette, sheet: MutableState<SheetSpec?>, welcome: Welcome?) {
    val vm = env.vm
    CompositionLocalProvider(
        LocalPalette provides palette,
        LocalDesktop provides (vm.graph.platform.desktop != null),
        LocalSheetHost provides sheet,
        LocalLaunch provides welcome?.state,
        LocalTextSelectionColors provides TextSelectionColors(palette.ac, palette.ac.copy(alpha = 0.35f)),
    ) {
        // A phone's back leaves a tab for the first one. Escape must not throw a desktop's user there.
        val back = if (vm.graph.platform.desktop != null) vm.pageBehind else vm.canGoBack
        AppBackHandler(enabled = back, onBack = vm::back)
        Box(Modifier.fillMaxSize().background(palette.bg).imePadding()) {
            // Composed underneath, so that it is all there when the animation gets out of the way.
            Box(Modifier.inert(welcome != null && !welcome.state.open)) { Pages(env) }
            // Keeps what scrolls from showing under the status bar. Beside a column of tabs the pages keep
            // clear of it themselves, and the column reaches up under it in its own colour.
            if (!(vm.route is Route.Main && windowClass().wide)) {
                val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                Box(Modifier.fillMaxWidth().height(top).background(palette.bg))
            }
            if (sheet.value?.open == true) {
                DisposableEffect(vm) {
                    vm.modals++
                    onDispose { vm.modals-- }
                }
            }
            sheet.value?.let { spec ->
                key(spec) {
                    SheetLayer(spec, env.t["close"], onGone = { if (sheet.value === spec) sheet.value = null })
                }
            }
            if (welcome != null) {
                LaunchOverlay(
                    welcome.state,
                    splash = welcome.splash,
                    systemPaw = welcome.systemPaw,
                    disc = welcome.badge,
                    label = env.t["loading"],
                    ready = { vm.route != Route.Splash || welcome.state.stuck },
                    onDone = vm::launched,
                )
            }
            // Not over the welcome: it says its piece once the page is there.
            Toast(if (welcome == null) vm.toast else "")
        }
    }
}

/** All tabs are one page: the tab bar stays where it is while they change. */
private val Route.page: Any get() = if (this is Route.Main) "main" else this

/** A fresh composition per route, as the website gets a fresh page, and a way from one to the next. */
@Composable
private fun Pages(env: Env) {
    val vm = env.vm
    // Behind the launch animation a page is simply there, so that its paw is where it will stay.
    val moving = LocalMotion.current && LocalLaunch.current == null
    val shift = with(LocalDensity.current) { 36.dp.roundToPx() }
    val focus = LocalFocusManager.current
    // The keyboard doesn't come along to the next page.
    LaunchedEffect(vm.route.page) { focus.clearFocus() }

    AnimatedContent(
        targetState = vm.route,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = { pageTransition(vm.direction, shift, moving) },
        contentKey = { it.page },
    ) { route ->
        val current = route.page == vm.route.page
        // A page on its way out keeps showing what it last did: signing out must not empty it first.
        val held = remember { Held(env) }
        if (current) held.value = env
        val shown = held.value
        Box(Modifier.fillMaxSize().inert(!current)) {
            CompositionLocalProvider(LocalOnPage provides current) { Page(shown, route) }
        }
    }
}

@Composable
private fun Page(shown: Env, route: Route) {
    when (route) {
        Route.Splash -> SplashScreen(shown)
        is Route.Lang -> LangScreen(shown, route.next)
        Route.Welcome -> WelcomeScreen(shown)
        Route.Profile -> ProfileScreen(shown)
        Route.Account -> AccountScreen(shown)
        is Route.Join -> JoinScreen(shown, route.code)
        Route.PairUp -> PairScreen(shown)
        is Route.Invite -> InviteScreen(shown, route.add, route.fresh)
        Route.Login -> LoginScreen(shown)
        is Route.Main -> MainScreen(shown, route.tab)
    }
}

@Composable
private fun BoxScope.Toast(message: String) {
    val shown = latest(message.ifEmpty { null })
    val moving = LocalMotion.current
    // In a wide window there is no tab bar to stay above, and a corner is out of the way.
    val wide = windowClass().wide
    AnimatedVisibility(
        visible = message.isNotEmpty(),
        modifier = Modifier
            .align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter)
            .windowInsetsPadding(
                WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
            )
            .padding(start = 16.dp, end = 24.dp.takeIf { wide } ?: 16.dp)
            .padding(bottom = (if (wide) 24.dp else 96.dp) + navBottom()),
        enter = if (moving) {
            fadeIn(tween(180)) + slideInVertically(tween(320, easing = Arrive)) { it }
        } else {
            EnterTransition.None
        },
        exit = if (moving) {
            fadeOut(tween(200)) + slideOutVertically(tween(200, easing = Leave)) { it / 2 }
        } else {
            ExitTransition.None
        },
    ) {
        Txt(
            shown.orEmpty(),
            font(16, 700, colors.bg).copy(textAlign = if (wide) TextAlign.Start else TextAlign.Center),
            Modifier
                .widthIn(max = if (wide) 360.dp else 440.dp)
                .then(if (wide) Modifier else Modifier.fillMaxWidth())
                .background(colors.tx, RoundedCornerShape(16.dp))
                .padding(horizontal = 18.dp, vertical = 14.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** A word when the connection goes, and when what is on screen is current again. */
@Composable
private fun SayWhenItChanges(vm: AppViewModel) {
    LaunchedEffect(vm) {
        vm.graph.engine.outdated.collect { outdated ->
            val offline = vm.strings["offline"]
            if (outdated?.unreachable == true && !vm.saidOffline) {
                vm.saidOffline = true
                vm.showToast(offline)
            } else if (outdated == null && vm.saidOffline) {
                vm.saidOffline = false
                // Not over the word on something just done.
                val free = vm.toast.isEmpty() || vm.toast == offline
                if (free && vm.graph.engine.data.value != null) vm.showToast(vm.strings["fresh_again"])
            }
        }
    }
}

/** Asks once, when there is first something to be notified about. */
@Composable
private fun AskForNotifications(env: Env, active: Boolean) {
    val request = rememberNotificationPermissionRequest {}
    LaunchedEffect(active) {
        if (active && !env.graph.prefs.askedNotificationPermission) {
            env.graph.prefs.askedNotificationPermission = true
            if (!env.graph.notifier.allowed()) request()
        }
    }
}
