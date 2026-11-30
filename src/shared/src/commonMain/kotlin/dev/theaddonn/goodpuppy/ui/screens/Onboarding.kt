package dev.theaddonn.goodpuppy.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.theaddonn.goodpuppy.data.GpState
import dev.theaddonn.goodpuppy.data.Invite
import dev.theaddonn.goodpuppy.data.Pair
import dev.theaddonn.goodpuppy.data.ROLE_OWNER
import dev.theaddonn.goodpuppy.data.ROLE_PUPPY
import dev.theaddonn.goodpuppy.i18n.Language
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.ui.AppBackHandler
import dev.theaddonn.goodpuppy.ui.Avatar
import dev.theaddonn.goodpuppy.ui.Btn
import dev.theaddonn.goodpuppy.ui.Check
import dev.theaddonn.goodpuppy.ui.CheckLabel
import dev.theaddonn.goodpuppy.ui.Chip
import dev.theaddonn.goodpuppy.ui.Choice
import dev.theaddonn.goodpuppy.ui.Direction
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.Err
import dev.theaddonn.goodpuppy.ui.Field
import dev.theaddonn.goodpuppy.ui.GpCard
import dev.theaddonn.goodpuppy.ui.H1
import dev.theaddonn.goodpuppy.ui.HomeSkeleton
import dev.theaddonn.goodpuppy.ui.Input
import dev.theaddonn.goodpuppy.ui.Li
import dev.theaddonn.goodpuppy.ui.Link
import dev.theaddonn.goodpuppy.ui.LocalLaunch
import dev.theaddonn.goodpuppy.ui.LocalMotion
import dev.theaddonn.goodpuppy.ui.LocalOnPage
import dev.theaddonn.goodpuppy.ui.LocalWideForm
import dev.theaddonn.goodpuppy.ui.Onboarding
import dev.theaddonn.goodpuppy.ui.P
import dev.theaddonn.goodpuppy.ui.PAW_INK
import dev.theaddonn.goodpuppy.ui.PageEffect
import dev.theaddonn.goodpuppy.ui.Paw
import dev.theaddonn.goodpuppy.ui.PressFeedback
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.Screen
import dev.theaddonn.goodpuppy.ui.StepBar
import dev.theaddonn.goodpuppy.ui.Txt
import dev.theaddonn.goodpuppy.ui.amount
import dev.theaddonn.goodpuppy.ui.colors
import dev.theaddonn.goodpuppy.ui.font
import dev.theaddonn.goodpuppy.ui.lowWindow
import dev.theaddonn.goodpuppy.ui.pageTransition
import dev.theaddonn.goodpuppy.ui.pawLanding
import dev.theaddonn.goodpuppy.ui.popIn
import dev.theaddonn.goodpuppy.ui.tap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Duration.Companion.seconds

private const val SITE = "https://goodpuppy.app"
private val AVATARS = listOf("p1", "p2", "p3", "p4")

/** Invitation codes are typed by hand; only letters and digits count. */
fun cleanCode(code: String) = code.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

@Composable
private fun Hero(size: Dp, top: Dp, paw: Dp? = null, content: @Composable () -> Unit) {
    // The paw from the splash screen lands here, if there is one on its way. Nothing else pops in then.
    val landing = if (paw != null) Modifier.pawLanding(colors.pk, paw / size) else Modifier
    val launch = LocalLaunch.current
    val greeted = remember { launch != null }
    val pop = if (greeted) Modifier else Modifier.popIn(0.6f, bounce = true)
    // A wide window's column already starts a way down from the top.
    val above = if (LocalWideForm.current) 0.dp else top
    Box(Modifier.fillMaxWidth().padding(top = above), contentAlignment = Alignment.Center) {
        Box(
            landing.then(pop).size(size).clip(CircleShape).background(colors.pk),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

@Composable
private fun RoleRow(t: Strings, role: String, onChange: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(ROLE_PUPPY, ROLE_OWNER).forEach {
            Choice(t.role(it), role == it, { onChange(it) }, Modifier.weight(1f))
        }
    }
}

/**
 * A wide window's form has as much room above its button as the pages whose buttons come after it, given
 * the [spacing] it already has there.
 */
@Composable
private fun actionGap(spacing: Dp) =
    Modifier.padding(top = if (LocalWideForm.current) (24.dp - spacing).coerceAtLeast(0.dp) else 0.dp)

/** How long a start waits for the server before showing the copy instead. */
private val PATIENCE = 4.seconds

@Composable
fun SplashScreen(env: Env) {
    var offline by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    val launch = LocalLaunch.current

    PageEffect(attempt) {
        offline = false
        val vm = env.vm

        // Behind the launch animation, the next page waits until the paw has come down.
        suspend fun go(next: () -> Route) {
            if (launch != null) snapshotFlow { launch.rested || !vm.launching }.first { it }
            vm.replace(next())
        }
        if (!env.graph.prefs.settings.value.langChosen) return@PageEffect go { Route.Lang(null) }
        if (env.graph.prefs.session.value == null) return@PageEffect go { Route.Welcome }
        try {
            val engine = env.graph.engine
            suspend fun read(): GpState {
                engine.refreshTokenIfOld()
                return engine.sync().state
            }
            val state = if (engine.hasCopy()) {
                withTimeoutOrNull(PATIENCE) { read() } ?: run {
                    // Too slow to wait for with a copy at hand. The tabs go on asking.
                    if (engine.restore(unreachable = false)) {
                        return@PageEffect go { Route.Main(vm.takeWantedTab()) }
                    }
                    read()
                }
            } else {
                read()
            }
            go {
                when {
                    state.pair == null -> Route.PairUp
                    state.pair.status == "pending" -> Route.Invite()
                    else -> Route.Main(vm.takeWantedTab())
                }
            }
        } catch (e: dev.theaddonn.goodpuppy.data.ApiException) {
            if (e.status in listOf(401, 403, 404)) {
                env.graph.signOut()
                go { Route.Welcome }
            } else if (env.graph.engine.restore(unreachable = e.status == 0)) {
                go { Route.Main(vm.takeWantedTab()) }
            } else {
                offline = true
            }
        }
    }

    // The launch animation waits for a page; this one is all there will be.
    SideEffect { launch?.stuck = offline }

    // Nothing to put together while the launch animation covers it all.
    if (launch != null && !offline && !launch.givenUp) return

    // Someone signed in is on the way to their home page: show its shape meanwhile.
    if (!offline && env.user != null && env.settings.langChosen) {
        HomeSkeleton(env.t["loading"])
        return
    }

    // The paw breathes while there is something to wait for.
    val breath = if (!offline && LocalMotion.current) {
        rememberInfiniteTransition().animateFloat(
            initialValue = 1f,
            targetValue = 1.12f,
            animationSpec = infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        )
    } else {
        null
    }

    val ink = if (colors.dark) colors.tx else PAW_INK
    Screen(centered = true) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            // With nothing to show but this page, the launch animation ends in its paw.
            val landing = if (offline) Modifier.pawLanding(Color.Transparent, 1f, ink) else Modifier
            Paw(
                64.dp,
                ink,
                landing.graphicsLayer {
                    scaleX = breath?.value ?: 1f
                    scaleY = scaleX
                },
            )
        }
        if (offline) {
            P(env.t["offline"], center = true)
            Btn(env.t["retry"], { attempt++ }, Modifier.fillMaxWidth())
        }
    }
}

/**
 * The first screen of a new install. It starts in the phone's language, with that one on top, and speaks
 * whichever language is picked straight away.
 */
@Composable
fun LangScreen(env: Env, next: Route?) {
    val phone = Language.best(LocaleList.current.localeList.map { it.toLanguageTag() })
    var choice by rememberSaveable {
        mutableStateOf(if (env.settings.langChosen) env.settings.lang else (phone ?: Language.ENGLISH).code)
    }
    val t = Strings(choice)
    // In a low window the list would push Continue out of sight.
    val low = lowWindow()
    Screen(
        bottom = {
            Btn(t["continue"], {
                env.vm.chooseLanguage(choice)
                env.vm.replace(next ?: Route.Splash)
            }, Modifier.fillMaxWidth())
            P(t["lang_later"], center = true, small = true)
        },
    ) {
        val hero = if (low) 62.dp else 96.dp
        val paw = hero * 7 / 12
        Hero(hero, 28.dp, paw = paw) { Paw(paw) }
        H1(t["lang_title"], center = true)
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (phone != null) {
                Choice(
                    phone.label,
                    choice == phone.code,
                    { choice = phone.code },
                    Modifier.fillMaxWidth(),
                    size = 20,
                    padding = if (low) 11.dp else 14.dp,
                    small = t[if (env.graph.platform.desktop != null) "lang_system" else "lang_phone"],
                )
            }
            Language.entries.filter { it != phone }.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { language ->
                        Choice(
                            language.label,
                            choice == language.code,
                            { choice = language.code },
                            Modifier.weight(1f),
                            // Still 48 high, big enough for a finger.
                            padding = if (low) 11.dp else 12.dp,
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun WelcomeScreen(env: Env) {
    val t = env.t
    Screen(
        bottom = {
            Btn(t["start"], {
                env.vm.draft = Onboarding()
                env.vm.push(Route.Profile)
            }, Modifier.fillMaxWidth())
            Btn(t["have_invite"], { env.vm.push(Route.Join("")) }, Modifier.fillMaxWidth(), ghost = true)
            Link(t["have_account"], { env.vm.push(Route.Login) }, Modifier.fillMaxWidth())
            P(t["adults_only"], center = true, small = true)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                val link = font(13, 800, colors.ghost, 1.45f)
                Txt(t["terms_title"], link, Modifier.tap { env.graph.platform.openUrl("$SITE/terms") })
                Txt(" · ", font(13, 400, colors.sub, 1.45f))
                Txt(t["privacy_title"], link, Modifier.tap { env.graph.platform.openUrl("$SITE/privacy") })
            }
        },
    ) {
        // In a low window the big paw would push the buttons out of sight.
        val hero = if (lowWindow()) 110.dp else 176.dp
        val paw = hero * 6 / 11
        Hero(hero, 40.dp, paw = paw) { Paw(paw) }
        H1(t["welcome_title"], Modifier.padding(top = 16.dp), center = true)
        P(t["welcome_sub"], center = true)
    }
}

@Composable
fun ProfileScreen(env: Env) {
    val t = env.t
    val draft = env.vm.draft
    Screen(
        bottom = {
            Btn(t["continue"], {
                env.vm.push(Route.Account)
            }, Modifier.fillMaxWidth(), enabled = draft.name.isNotBlank())
        },
    ) {
        StepBar(t["back"], env.vm::back, if (draft.joining) 2 else 3, 1)
        H1(t["profile_title"])
        Field(t["your_name"]) {
            Input(
                draft.name,
                { env.vm.draft = env.vm.draft.copy(name = it) },
                placeholder = t["name_ph"],
                maxLength = 40,
                capitalization = KeyboardCapitalization.Words,
                label = t["your_name"],
                autoFocus = true,
            )
        }
        Field(t["pick_avatar"]) {
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AVATARS.forEach { key ->
                    val chosen = draft.avatar == key
                    val ring = amount(chosen)
                    Box(
                        Modifier
                            .tap(feedback = PressFeedback.Icon) { env.vm.draft = env.vm.draft.copy(avatar = key) }
                            .border(4.dp, colors.ac.copy(alpha = ring), CircleShape)
                            .padding(4.dp)
                            .semantics {
                                contentDescription = key
                                selected = chosen
                            },
                    ) { Avatar(key, 64.dp) }
                }
            }
        }
        if (draft.joining) {
            val labels =
                Strings(
                    env.settings.lang,
                    Pair("", ownerLabel = draft.labels?.owner.orEmpty(), puppyLabel = draft.labels?.puppy.orEmpty()),
                )
            P(t("your_role_is", "role" to labels.role(draft.role)))
        } else {
            Field(t["your_role"]) {
                Column(Modifier.padding(top = 4.dp)) {
                    RoleRow(t, draft.role) { env.vm.draft = env.vm.draft.copy(role = it) }
                }
            }
            P(t["roles_note"], small = true)
        }
    }
}

@Composable
fun AccountScreen(env: Env) {
    val t = env.t
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var adult by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    PageEffect(Unit) { if (env.vm.draft.name.isBlank()) env.vm.replace(Route.Profile) }

    fun submit() {
        if (busy) return
        error = ""
        if (!adult) {
            error = t["adult_required"]
            return
        }
        // The same checks the browser form applies.
        if (!email.contains('@') || password.length < 8) {
            error = if (password.length < 8) t["password_ph"] else t["email"] + "?"
            return
        }
        busy = true
        val draft = env.vm.draft
        val vm = env.vm
        vm.request(onError = {
            error = vm.strings.serverError(it.status, it.serverMessage)
            busy = false
        }) {
            env.graph.api.register(email.trim(), password, draft.name.trim(), draft.avatar, env.settings.lang)
            // The account exists now; a failure from here on continues on the pairing screen.
            try {
                if (draft.joining) {
                    env.graph.engine.act { it.action("pairs/join", buildJsonObject { put("code", draft.code) }) }
                    vm.reset(Route.Main())
                } else {
                    env.graph.engine.act { it.action("pairs/create", buildJsonObject { put("role", draft.role) }) }
                    vm.reset(Route.Invite(fresh = true))
                }
                vm.draft = Onboarding()
            } catch (e: dev.theaddonn.goodpuppy.data.ApiException) {
                vm.showToast(vm.strings.serverError(e.status, e.serverMessage))
                vm.reset(Route.PairUp)
            }
        }
    }

    Screen {
        StepBar(t["back"], env.vm::back, if (env.vm.draft.joining) 2 else 3, 2)
        H1(t["account_title"])
        P(t["account_sub"])
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(t["email"]) {
                Input(
                    email,
                    {
                        email = it
                    },
                    placeholder = t["email_ph"],
                    keyboard = KeyboardType.Email,
                    autoFocus = true,
                    imeAction = ImeAction.Next,
                    label = t["email"],
                )
            }
            Field(t["password"]) {
                Input(
                    password,
                    {
                        password = it
                    },
                    placeholder = t["password_ph"],
                    password = true,
                    imeAction = ImeAction.Done,
                    onImeAction = ::submit,
                    label = t["password"],
                )
            }
            Check(adult, { adult = it }) {
                val links = TextLinkStyles(SpanStyle(color = colors.ghost, fontWeight = FontWeight(800)))
                Txt(
                    buildAnnotatedString {
                        append(t["adult_a"] + " ")
                        withLink(
                            LinkAnnotation.Clickable("terms", links) {
                                env.graph.platform.openUrl("$SITE/terms")
                            },
                        ) { append(t["terms_word"]) }
                        append(" " + t["adult_b"] + " ")
                        withLink(
                            LinkAnnotation.Clickable("privacy", links) {
                                env.graph.platform.openUrl("$SITE/privacy")
                            },
                        ) { append(t["privacy_word"]) }
                        append(".")
                    },
                    CheckLabel,
                )
            }
            if (error.isNotEmpty()) Err(error)
            Btn(t["create_continue"], ::submit, Modifier.fillMaxWidth().then(actionGap(12.dp)), enabled = !busy)
        }
    }
}

@Composable
fun LoginScreen(env: Env) {
    val t = env.t
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    fun submit() {
        if (busy || email.isBlank() || password.isEmpty()) return
        busy = true
        error = ""
        env.vm.request(onError = {
            error = t[if (it.status == 0) "offline" else "login_error"]
            busy = false
        }) {
            env.graph.api.login(email.trim(), password)
            env.vm.reset(Route.Splash)
        }
    }

    Screen {
        StepBar(t["back"], env.vm::back)
        H1(t["login_title"])
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(t["email"]) {
                Input(email, {
                    email = it
                }, keyboard = KeyboardType.Email, imeAction = ImeAction.Next, label = t["email"], autoFocus = true)
            }
            Field(t["password"]) {
                Input(password, {
                    password = it
                }, password = true, imeAction = ImeAction.Done, onImeAction = ::submit, label = t["password"])
            }
            if (error.isNotEmpty()) Err(error)
            Btn(t["login_btn"], ::submit, Modifier.fillMaxWidth().then(actionGap(12.dp)), enabled = !busy)
        }
    }
}

@Composable
fun JoinScreen(env: Env, initialCode: String) {
    val t = env.t
    val vm = env.vm
    val signedIn = env.graph.prefs.session.value != null
    var code by rememberSaveable { mutableStateOf(cleanCode(initialCode)) }
    var invite by remember { mutableStateOf<Invite?>(null) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    // A signed-in user alone in a group can still swap it for someone else's.
    var replacesPending by remember { mutableStateOf(false) }

    fun lookUp() {
        if (busy) return
        error = ""
        busy = true
        val wanted = cleanCode(code)
        vm.request(onError = {
            invite = null
            error = t[if (it.status == 0) "offline" else "invalid_code"]
            busy = false
        }) {
            invite = env.graph.api.invite(wanted)
            code = wanted
            busy = false
        }
    }

    PageEffect(Unit) {
        if (signedIn) {
            val state = try {
                env.graph.engine.sync().state
            } catch (e: dev.theaddonn.goodpuppy.data.ApiException) {
                return@PageEffect vm.reset(Route.Splash)
            }
            if (code.isEmpty() || state.members.size > 1) return@PageEffect vm.reset(Route.Splash)
            if (state.pair?.inviteCode == code) return@PageEffect vm.reset(Route.Invite())
            replacesPending = state.members.size == 1
        } else if (!env.graph.prefs.settings.value.langChosen) {
            return@PageEffect vm.replace(Route.Lang(Route.Join(code)))
        }
        if (code.isNotEmpty()) lookUp()
    }

    fun leave() = vm.reset(if (signedIn) Route.Splash else Route.Welcome)

    fun backToCode() {
        invite = null
        error = ""
    }

    // Back from an invitation is back to its code, by key or gesture too.
    AppBackHandler(enabled = invite != null && LocalOnPage.current, onBack = ::backToCode)

    fun accept() {
        val found = invite ?: return
        if (!signedIn) {
            vm.draft = Onboarding(
                joining = true,
                code = code,
                role = found.freeRole,
                inviter = found.inviter,
                labels = found.labels,
            )
            vm.push(Route.Profile)
            return
        }
        busy = true
        vm.request(onError = {
            vm.showToast(vm.strings.serverError(it.status, it.serverMessage))
            busy = false
        }) {
            env.graph.engine.act { it.action("pairs/join", buildJsonObject { put("code", code) }) }
            vm.reset(Route.Main())
        }
    }

    // Finding the invitation leads on to it, like a change of page.
    val moving = LocalMotion.current
    val shift = with(LocalDensity.current) { 36.dp.roundToPx() }
    AnimatedContent(
        targetState = invite,
        transitionSpec = {
            val way = if (targetState != null) Direction.FORWARD else Direction.BACK
            pageTransition(way, shift, moving)
        },
        contentKey = { it != null },
    ) { found ->
        if (found == null) {
            Screen(
                bottom = {
                    Btn(t["look_up"], ::lookUp, Modifier.fillMaxWidth(), enabled = !busy && code.trim().length >= 6)
                },
            ) {
                StepBar(t["back"], { if (vm.pageBehind) vm.back() else leave() })
                H1(t["code_title"])
                Field(t["code_ph"]) {
                    Input(
                        code,
                        { code = it.uppercase() },
                        maxLength = 12,
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done,
                        onImeAction = { if (code.trim().length >= 6) lookUp() },
                        label = t["code_ph"],
                        autoFocus = true,
                    )
                }
                if (error.isNotEmpty()) Err(error)
            }
        } else {
            val labels =
                Strings(
                    env.settings.lang,
                    Pair("", ownerLabel = found.labels?.owner.orEmpty(), puppyLabel = found.labels?.puppy.orEmpty()),
                )
            Screen(
                bottom = {
                    Btn(
                        t[if (signedIn) "accept_short" else "accept"],
                        ::accept,
                        Modifier.fillMaxWidth(),
                        enabled = !busy,
                    )
                    Btn(t["dont_know"], ::leave, Modifier.fillMaxWidth(), ghost = true)
                },
            ) {
                StepBar(t["back"], ::backToCode)
                // The way back already keeps it off the top.
                Hero(96.dp, 0.dp) { Avatar(found.inviter.avatarKey, 96.dp) }
                H1(t("join_title", "name" to found.inviter.name), center = true)
                GpCard(stretch = true, gap = 0.dp) {
                    listOf(
                        found.inviter.name to labels.role(found.inviter.role),
                        t["join_you"] to labels.role(found.freeRole),
                    ).forEachIndexed { index, (name, role) ->
                        Li(divider = index == 0) {
                            Txt(name, font(15, 700, colors.tx).copy(textAlign = TextAlign.Start), Modifier.weight(1f))
                            Chip { Txt(role, it) }
                        }
                    }
                }
                if (replacesPending) P(t["join_replaces"], center = true, small = true)
            }
        }
    }
}

@Composable
fun PairScreen(env: Env) {
    val t = env.t
    val vm = env.vm
    var role by rememberSaveable { mutableStateOf(ROLE_PUPPY) }
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun run(next: Route, action: String, body: kotlinx.serialization.json.JsonObject) {
        busy = true
        vm.request(onError = {
            vm.showToast(vm.strings.serverError(it.status, it.serverMessage))
            busy = false
        }) {
            env.graph.engine.act { it.action(action, body) }
            vm.reset(next)
        }
    }

    Screen {
        H1(t["pair_title"])
        Field(t["your_role"]) {
            Column(Modifier.padding(top = 4.dp)) { RoleRow(t, role) { role = it } }
        }
        Btn(t["create_invite"], {
            run(Route.Invite(fresh = true), "pairs/create", buildJsonObject { put("role", role) })
        }, Modifier.fillMaxWidth().then(actionGap(16.dp)), enabled = !busy)
        // Two ways in, kept apart.
        Field(t["code_ph"], Modifier.padding(top = if (LocalWideForm.current) 24.dp else 16.dp)) {
            Input(code, {
                code = it.uppercase()
            }, maxLength = 12, capitalization = KeyboardCapitalization.Characters, label = t["code_ph"])
        }
        Btn(t["join_code"], {
            run(Route.Main(), "pairs/join", buildJsonObject { put("code", cleanCode(code)) })
        }, Modifier.fillMaxWidth().then(actionGap(16.dp)), ghost = true, enabled = !busy && code.trim().length >= 6)
    }
}
