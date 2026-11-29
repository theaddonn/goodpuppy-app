package dev.theaddonn.goodpuppy.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.theaddonn.goodpuppy.APP_VERSION
import dev.theaddonn.goodpuppy.data.ROLE_OWNER
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.i18n.Language
import dev.theaddonn.goodpuppy.notify.Event
import dev.theaddonn.goodpuppy.platform.DesktopOptions
import dev.theaddonn.goodpuppy.ui.Arrive
import dev.theaddonn.goodpuppy.ui.Btn
import dev.theaddonn.goodpuppy.ui.Check
import dev.theaddonn.goodpuppy.ui.Collapse
import dev.theaddonn.goodpuppy.ui.Confirm
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.Field
import dev.theaddonn.goodpuppy.ui.H1
import dev.theaddonn.goodpuppy.ui.Input
import dev.theaddonn.goodpuppy.ui.Link
import dev.theaddonn.goodpuppy.ui.P
import dev.theaddonn.goodpuppy.ui.PALETTES
import dev.theaddonn.goodpuppy.ui.Pane
import dev.theaddonn.goodpuppy.ui.PressFeedback
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.Screen
import dev.theaddonn.goodpuppy.ui.Section
import dev.theaddonn.goodpuppy.ui.Select
import dev.theaddonn.goodpuppy.ui.Sheet
import dev.theaddonn.goodpuppy.ui.Txt
import dev.theaddonn.goodpuppy.ui.amount
import dev.theaddonn.goodpuppy.ui.colors
import dev.theaddonn.goodpuppy.ui.font
import dev.theaddonn.goodpuppy.ui.motion
import dev.theaddonn.goodpuppy.ui.paletteAccent
import dev.theaddonn.goodpuppy.ui.rememberNotificationPermissionRequest
import dev.theaddonn.goodpuppy.ui.tap
import dev.theaddonn.goodpuppy.ui.windowClass
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
private fun Hint(text: String) = Txt(text, font(13, 600, colors.sub))

/** A card of settings that belong together, with a hairline between one and the next. */
@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.bd),
        verticalArrangement = Arrangement.spacedBy(1.dp),
        content = content,
    )
}

/** A heading that stays with what it heads, closer to it than to what comes before. */
@Composable
private fun Titled(title: String, content: @Composable ColumnScope.() -> Unit) {
    // As far under its heading as the cards of the other wide pages are.
    Column(verticalArrangement = Arrangement.spacedBy(if (windowClass().wide) 12.dp else 8.dp)) {
        Section(title)
        content()
    }
}

/** One part of a [Group]. */
@Composable
private fun Part(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(colors.card).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** A [Group] row that does something when tapped. [opens] adds the arrow of one that leads elsewhere. */
@Composable
private fun Action(
    title: String,
    onClick: () -> Unit,
    small: String = "",
    color: Color = colors.tx,
    opens: Boolean = false,
) {
    val arrow = colors.sub
    val wash = PressFeedback(wash = colors.tx.copy(alpha = 0.07f), corner = 0.dp, inside = true)
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.card)
            .tap(feedback = wash, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Txt(title, font(16, 700, color))
            if (small.isNotEmpty()) Hint(small)
        }
        if (opens) {
            Canvas(Modifier.size(6.dp, 10.dp)) {
                val path = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, size.height / 2)
                    lineTo(0f, size.height)
                }
                drawPath(path, arrow, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

/** The colour themes as one row of dots, with the chosen one's name beside the title. */
@Composable
private fun Swatches(env: Env, spread: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Txt(env.t["theme_title"], font(14, 700, colors.tx))
        Txt(env.t["pal_${env.settings.palette}"], font(14, 600, colors.sub))
    }
    // Spread over a phone's width; in a wide window that would leave them strangers.
    val dots = if (spread) Arrangement.SpaceBetween else Arrangement.spacedBy(16.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = dots) {
        PALETTES.forEach { name ->
            val on = env.settings.palette == name
            val color = Color(paletteAccent(name))
            val label = env.t["pal_$name"]
            val chosen = amount(on, 240)
            Box(
                Modifier
                    .size(40.dp)
                    .tap(role = Role.RadioButton, feedback = PressFeedback.Icon) {
                        env.graph.prefs.updateSettings { it.copy(palette = name) }
                    }
                    .semantics {
                        selected = on
                        contentDescription = label
                    },
                contentAlignment = Alignment.Center,
            ) {
                // The ring closes in around the chosen dot.
                Box(
                    Modifier
                        .size(40.dp)
                        .graphicsLayer {
                            scaleX = 1.25f - 0.25f * chosen
                            scaleY = scaleX
                            alpha = chosen
                        }
                        .border(2.5.dp, color, CircleShape),
                )
                Box(Modifier.size(28.dp).background(color, CircleShape))
            }
        }
    }
}

/** System, light or dark, as one control: the highlight slides to the chosen one. */
@Composable
private fun Modes(env: Env, titled: Boolean) {
    val c = colors
    val modes = listOf("system", "light", "dark")
    val at by animateFloatAsState(modes.indexOf(env.settings.mode).coerceAtLeast(0).toFloat(), motion(260, Arrive))
    // A wide window has said it twice already, in the list and over the card.
    if (titled) Txt(env.t["mode_title"], font(14, 700, c.tx))
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.bg, RoundedCornerShape(16.dp))
            .padding(4.dp)
            .drawBehind {
                val gap = 4.dp.toPx()
                val line = 2.dp.toPx()
                val width = (size.width - gap * (modes.size - 1)) / modes.size
                val left = at * (width + gap)
                val round = CornerRadius(12.dp.toPx())
                drawRoundRect(c.chip, Offset(left, 0f), Size(width, size.height), round)
                drawRoundRect(
                    c.ac,
                    Offset(left + line / 2, line / 2),
                    Size(width - line, size.height - line),
                    CornerRadius(round.x - line / 2),
                    style = Stroke(line),
                )
            },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        modes.forEach { mode ->
            val on = env.settings.mode == mode
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .tap(role = Role.RadioButton) { env.graph.prefs.updateSettings { it.copy(mode = mode) } }
                    .semantics { selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Txt(env.t["mode_$mode"], font(14, if (on) 800 else 600, c.tx), maxLines = 1)
            }
        }
    }
}

/** Not on the website: shown only until the site's links open here. */
@Composable
private fun LinkSettings(env: Env) {
    val platform = env.graph.platform
    var needed by remember { mutableStateOf(platform.linksNeedSetup()) }
    // The user may have just come back from the system settings.
    LifecycleResumeEffect(Unit) {
        needed = platform.linksNeedSetup()
        onPauseOrDispose {}
    }
    if (!needed) return
    Group {
        Action(env.t["links_open"], platform::openLinkSettings, small = env.t["links_hint"], opens = true)
    }
}

/** Not on the website: how and when this phone hears about changes. */
@Composable
private fun NotificationSettings(env: Env) {
    val t = env.t
    val platform = env.graph.platform
    var allowed by remember { mutableStateOf(true) }
    var checks by remember { mutableIntStateOf(0) }
    // The user may have just come back from the system settings.
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose {}
    }
    LaunchedEffect(checks) { allowed = env.graph.notifier.allowed() }
    val ask = rememberNotificationPermissionRequest { granted ->
        checks++
        // Denied for good: only the system settings can change it now.
        if (!granted) platform.openNotificationSettings()
    }

    Titled(t["notif_section"]) {
        if (!allowed) Btn(t["notif_allow"], ask, Modifier.fillMaxWidth())
        Group {
            Part {
                if (platform.supportsInstantNotifications) {
                    Check(env.settings.instantNotifications, { on ->
                        env.graph.prefs.updateSettings { it.copy(instantNotifications = on) }
                        env.graph.updateBackgroundWork()
                    }) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Txt(t["notif_instant"], font(16, 700, colors.tx))
                            Hint(t["notif_instant_hint"])
                        }
                    }
                } else {
                    Hint(t["notif_ios_hint"])
                }
            }
            val connection = platform.supportsInstantNotifications && env.settings.instantNotifications
            // Only uncovered: faded, the hairline colour behind the rows would show through.
            Collapse(connection, fade = false) {
                Action(
                    t["notif_hide_fixed"],
                    platform::openConnectionNotificationSettings,
                    small = t["notif_hide_fixed_hint"],
                    opens = true,
                )
            }
            Action(t["notif_choose"], platform::openNotificationSettings, opens = true)
        }
    }
}

/** The two names of one role, under what that role does. Empty boxes keep the default names. */
@Composable
private fun RoleNames(
    env: Env,
    defaultOne: String,
    defaultMany: String,
    does: String,
    one: String,
    many: String,
    onOne: (String) -> Unit,
    onMany: (String) -> Unit,
    onEnter: () -> Unit,
) {
    val t = env.t
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Txt(defaultOne, font(16, 800, colors.tx))
            Hint(does)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(t["label_one"], Modifier.weight(1f)) {
                Input(
                    one,
                    onOne,
                    maxLength = 20,
                    placeholder = defaultOne,
                    label = "$defaultOne: ${t["label_one"]}",
                    onImeAction = onEnter,
                )
            }
            Field(t["label_many"], Modifier.weight(1f)) {
                Input(
                    many,
                    onMany,
                    maxLength = 20,
                    placeholder = defaultMany,
                    label = "$defaultOne: ${t["label_many"]}",
                    onImeAction = onEnter,
                )
            }
        }
    }
}

/** Not on the website: a desktop hears about changes while the app runs, so this is about keeping it running. */
@Composable
private fun DesktopSettings(env: Env, options: DesktopOptions) {
    val t = env.t
    // The options aren't observable; read back what each change left behind.
    var closeToTray by remember { mutableStateOf(options.closeToTray) }
    var startAtLogin by remember { mutableStateOf(options.startAtLogin) }

    Titled(t["notif_section"]) {
        Group {
            Part {
                if (options.canCloseToTray) {
                    Check(closeToTray, {
                        options.closeToTray = it
                        closeToTray = options.closeToTray
                    }) { Txt(t["desktop_tray"], font(16, 700, colors.tx)) }
                }
                if (options.canStartAtLogin) {
                    Check(startAtLogin, {
                        options.startAtLogin = it
                        startAtLogin = options.startAtLogin
                    }) { Txt(t["desktop_login"], font(16, 700, colors.tx)) }
                }
                Hint(t["desktop_hint"])
            }
            if (options.hasNotificationSettings) {
                Action(t["notif_choose"], env.graph.platform::openNotificationSettings, opens = true)
            }
        }
    }
}

/** One of the parts of the settings, in the list down the side of a wide window. */
@Composable
private fun Category(title: String, on: Boolean, onClick: () -> Unit) {
    val c = colors
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .tap(role = Role.Tab, feedback = PressFeedback.Row, onClick = onClick)
            .background(if (on) c.chip else Color.Transparent, RoundedCornerShape(12.dp))
            .semantics { selected = on }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Txt(title, font(15, if (on) 800 else 700, if (on) c.ghost else c.tx))
    }
}

/** The desktop app's keys, which nothing else would tell of. */
@Composable
private fun Shortcuts(env: Env, pages: Int) {
    val t = env.t
    val key = env.keys("")
    Titled(t["keys_title"]) {
        Group {
            listOf(
                t["key_pages"] to "${key}1 – $key$pages",
                t["key_new"] to "${key}N",
                t["search_ph"] to "${key}F",
                t["tab_settings"] to "$key,",
                t["refresh"] to if (env.graph.platform.name == "macOS") "⌘R" else "F5",
                t["key_back"] to "Esc",
                t["key_window"] to "${key}W",
                t["tray_quit"] to "${key}Q",
            ).forEach { (what, keys) ->
                Row(
                    Modifier.fillMaxWidth().background(colors.card).padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(what, font(14, 700, colors.tx), Modifier.weight(1f))
                    Txt(
                        keys,
                        font(13, 800, colors.sub),
                        Modifier.border(1.dp, colors.bd, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsTab(env: Env, data: ServerData, banner: @Composable () -> Unit) {
    val t = env.t
    val vm = env.vm
    val pair = data.state.pair ?: return
    val owner = data.isOwner
    val desktop = env.graph.platform.desktop
    val savedCurrency = pair.currency.ifEmpty { "PuppyPoints" }

    var naming by rememberSaveable { mutableStateOf(false) }
    var currency by rememberSaveable { mutableStateOf("") }
    var ownerOne by rememberSaveable { mutableStateOf("") }
    var ownerMany by rememberSaveable { mutableStateOf("") }
    var puppyOne by rememberSaveable { mutableStateOf("") }
    var puppyMany by rememberSaveable { mutableStateOf("") }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }

    // Starts from what the group has now: another Owner may have renamed something meanwhile.
    fun openNames() {
        currency = savedCurrency
        ownerOne = pair.ownerLabel
        ownerMany = pair.ownerPlural
        puppyOne = pair.puppyLabel
        puppyMany = pair.puppyPlural
        naming = true
    }

    // Two requests, as on the website, and only for what changed.
    fun saveNames() {
        if (currency.isBlank()) return
        val newCurrency = currency.trim().takeIf { it != savedCurrency }
        val labels = listOf(ownerOne, ownerMany, puppyOne, puppyMany).map { it.trim() }
        val labelsChanged = labels != listOf(pair.ownerLabel, pair.ownerPlural, pair.puppyLabel, pair.puppyPlural)
        vm.request {
            if (newCurrency != null) {
                env.graph.engine.act { it.action("pairs/settings", buildJsonObject { put("currency", newCurrency) }) }
                env.graph.notifier.setUp(env.graph.engine.data.value?.state)
            }
            if (labelsChanged) {
                env.graph.engine.act { api ->
                    api.action(
                        "pairs/settings",
                        buildJsonObject {
                            put("owner_label", labels[0])
                            put("owner_plural", labels[1])
                            put("puppy_label", labels[2])
                            put("puppy_plural", labels[3])
                        },
                    )
                }
            }
            naming = false
            vm.showToast(vm.strings["saved"])
        }
    }

    // Enter saves the names on a desktop; a phone's keyboard only puts itself away there.
    val enterNames: () -> Unit = { if (desktop != null) saveNames() }

    fun setStatus(status: String) = vm.request {
        env.graph.engine.act(own = { it is Event.PausedChanged }) {
            it.action("pairs/status", buildJsonObject { put("status", status) })
        }
    }

    fun leaveGroup() = vm.request {
        env.graph.engine.act(own = { it == Event.RemovedFromGroup }) { it.action("members/leave") }
        // Left, but not read again: what is held still shows the group.
        if (env.graph.engine.outdated.value != null) env.graph.engine.forget()
        vm.reset(if (env.graph.engine.data.value?.state?.pair == null) Route.PairUp else Route.Splash)
    }

    fun deleteAccount() {
        if (busy || password.isEmpty()) return
        busy = true
        vm.request(onError = {
            vm.showToast(vm.strings.serverError(it.status, it.serverMessage))
            busy = false
        }) {
            // Not through the engine: there is no account left to sync afterwards.
            env.graph.api.action("account/delete", buildJsonObject { put("password", password) })
            deleting = false
            env.graph.signOut()
            vm.reset(Route.Welcome)
        }
    }

    @Composable
    fun Appearance() {
        Group {
            Part {
                Txt(t["language"], font(14, 700, colors.tx))
                Select(Language.entries.map { it.code to it.label }, env.settings.lang, vm::chooseLanguage)
            }
            val narrow = !windowClass().wide
            Part { Modes(env, titled = narrow) }
            Part { Swatches(env, spread = narrow) }
        }
    }

    @Composable
    fun GroupSettings() {
        Titled(t["pair_section"]) {
            Group {
                if (owner) {
                    Action(t["invite_someone"], { vm.push(Route.Invite(add = true)) }, opens = true)
                    Action(
                        t["names_title"],
                        ::openNames,
                        small = listOf(t.currency, t.role(ROLE_OWNER), t.role("puppy")).joinToString(" · "),
                        opens = true,
                    )
                    if (pair.status == "active") Action(t["pause"], { setStatus("paused") })
                    if (pair.status == "paused") Action(t["resume"], { setStatus("active") })
                }
                Action(t["leave_group"], { leaving = true }, color = colors.dn)
            }
        }
    }

    @Composable
    fun Hearing() {
        if (desktop == null) NotificationSettings(env) else DesktopSettings(env, desktop)
    }

    @Composable
    fun Account() {
        Titled(t["account_section"]) {
            Group {
                Action(t["logout"], {
                    env.graph.signOut()
                    vm.reset(Route.Welcome)
                })
                Action(t["delete_account"], {
                    password = ""
                    busy = false
                    deleting = true
                }, color = colors.dn)
            }
        }

        // Side by side where they fit; long names go on a line each.
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        ) {
            Link(t["terms_title"], { env.graph.platform.openUrl("https://goodpuppy.app/terms") })
            Link(t["privacy_title"], { env.graph.platform.openUrl("https://goodpuppy.app/privacy") })
        }
        Txt(
            "GoodPuppy $APP_VERSION",
            font(13, 600, colors.sub).copy(textAlign = TextAlign.Center),
            Modifier.fillMaxWidth(),
        )
    }

    val scroll = rememberScrollState()
    if (windowClass().wide) {
        val parts = buildList<kotlin.Pair<String, @Composable () -> Unit>> {
            add(t["mode_title"] to { Titled(t["mode_title"]) { Appearance() } })
            add(t["pair_section"] to { GroupSettings() })
            add(t["notif_section"] to { Hearing() })
            if (desktop != null) add(t["keys_title"] to { Shortcuts(env, mainTabs(data.state.members.size).size) })
            // Last: it ends with the version, which closes the page where the parts are all in one column.
            add(
                t["account_section"] to {
                    // Not under the notifications, where nobody would look for it.
                    LinkSettings(env)
                    Account()
                },
            )
        }
        var chosen by rememberSaveable { mutableIntStateOf(0) }
        Pane(t["settings_title"], width = 880.dp, banner = banner, scroll = scroll) {
            BoxWithConstraints {
                if (maxWidth >= 600.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        Column(Modifier.width(200.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            parts.forEachIndexed { index, (title, _) ->
                                Category(title, index == chosen) { chosen = index }
                            }
                        }
                        // Down by as much as puts the part's heading level with the first category.
                        Column(
                            Modifier.weight(1f).padding(top = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            parts.getOrNull(chosen)?.second?.invoke()
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) { parts.forEach { it.second() } }
                }
            }
        }
    } else {
        Screen(tabs = true, banner = banner, scroll = scroll) {
            H1(t["settings_title"])
            Appearance()
            GroupSettings()
            Hearing()
            LinkSettings(env)
            if (desktop != null) Shortcuts(env, mainTabs(data.state.members.size).size)
            Account()
        }
    }

    Sheet(naming && owner, t["names_title"], { naming = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Field(t["currency_label"]) {
                Input(
                    currency,
                    { currency = it },
                    maxLength = 20,
                    label = t["currency_label"],
                    onImeAction = enterNames,
                    autoFocus = true,
                )
                Hint(t["currency_hint"])
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Section(t["labels_title"])
                Hint(t["labels_hint"])
            }
            RoleNames(
                env,
                "Owner",
                "Owners",
                t["role_owner_hint"],
                ownerOne,
                ownerMany,
                { ownerOne = it },
                { ownerMany = it },
                enterNames,
            )
            RoleNames(
                env,
                "Puppy",
                "Puppies",
                t["role_puppy_hint"],
                puppyOne,
                puppyMany,
                { puppyOne = it },
                { puppyMany = it },
                enterNames,
            )
            Btn(t["save"], ::saveNames, Modifier.fillMaxWidth(), enabled = currency.isNotBlank())
        }
    }

    Sheet(deleting, t["delete_account"], { deleting = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            P(t["delete_hint"])
            Field(t["password"]) {
                Input(
                    password,
                    { password = it },
                    password = true,
                    imeAction = ImeAction.Done,
                    onImeAction = ::deleteAccount,
                    label = t["password"],
                    autoFocus = true,
                )
            }
            Btn(t["delete_confirm"], ::deleteAccount, Modifier.fillMaxWidth(), enabled = !busy)
        }
    }

    if (leaving) {
        Confirm(env, t["leave_confirm"], onDismiss = { leaving = false }, onConfirm = ::leaveGroup)
    }
}
