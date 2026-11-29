package dev.theaddonn.goodpuppy.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.i18n.Language
import dev.theaddonn.goodpuppy.notify.Event
import dev.theaddonn.goodpuppy.ui.Btn
import dev.theaddonn.goodpuppy.ui.Check
import dev.theaddonn.goodpuppy.ui.CheckLabel
import dev.theaddonn.goodpuppy.ui.Choice
import dev.theaddonn.goodpuppy.ui.Confirm
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.Field
import dev.theaddonn.goodpuppy.ui.H1
import dev.theaddonn.goodpuppy.ui.Input
import dev.theaddonn.goodpuppy.ui.Link
import dev.theaddonn.goodpuppy.ui.P
import dev.theaddonn.goodpuppy.ui.PALETTES
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.Screen
import dev.theaddonn.goodpuppy.ui.Section
import dev.theaddonn.goodpuppy.ui.Select
import dev.theaddonn.goodpuppy.ui.Sheet
import dev.theaddonn.goodpuppy.ui.Txt
import dev.theaddonn.goodpuppy.ui.colors
import dev.theaddonn.goodpuppy.ui.font
import dev.theaddonn.goodpuppy.ui.paletteAccent
import dev.theaddonn.goodpuppy.ui.rememberNotificationPermissionRequest
import dev.theaddonn.goodpuppy.ui.tap
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
private fun Hint(text: String) = Txt(text, font(13, 600, colors.sub))

@Composable
private fun Swatches(env: Env) {
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PALETTES.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { name ->
                    val on = env.settings.palette == name
                    val shape = RoundedCornerShape(16.dp)
                    Column(
                        Modifier
                            .weight(1f)
                            .background(colors.card, shape)
                            .border(2.dp, if (on) colors.ac else colors.bd, shape)
                            .tap {
                                env.graph.prefs.updateSettings { it.copy(palette = name) }
                            }
                            .semantics { selected = on }
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier.size(
                                28.dp,
                            ).background(androidx.compose.ui.graphics.Color(paletteAccent(name)), CircleShape),
                        )
                        Txt(env.t["pal_$name"], font(13, 700, colors.tx))
                    }
                }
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
    Btn(env.t["links_open"], platform::openLinkSettings, Modifier.fillMaxWidth(), ghost = true)
    Hint(env.t["links_hint"])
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

    Section(t["notif_section"])
    if (!allowed) Btn(t["notif_allow"], ask, Modifier.fillMaxWidth())
    if (platform.supportsInstantNotifications) {
        Check(env.settings.instantNotifications, { on ->
            env.graph.prefs.updateSettings { it.copy(instantNotifications = on) }
            env.graph.updateBackgroundWork()
        }) {
            Column {
                Txt(t["notif_instant"], CheckLabel)
                Hint(t["notif_instant_hint"])
            }
        }
        if (env.settings.instantNotifications) {
            Btn(
                t["notif_hide_fixed"],
                platform::openConnectionNotificationSettings,
                Modifier.fillMaxWidth(),
                ghost = true,
            )
            Hint(t["notif_hide_fixed_hint"])
        }
    } else {
        Hint(t["notif_ios_hint"])
    }
    Btn(t["notif_choose"], platform::openNotificationSettings, Modifier.fillMaxWidth(), ghost = true)
}

@Composable
fun SettingsTab(env: Env, data: ServerData, banner: @Composable () -> Unit) {
    val t = env.t
    val vm = env.vm
    val pair = data.state.pair ?: return
    val owner = data.isOwner

    var currency by rememberSaveable { mutableStateOf(pair.currency.ifEmpty { "PuppyPoints" }) }
    var ownerOne by rememberSaveable { mutableStateOf(pair.ownerLabel) }
    var ownerMany by rememberSaveable { mutableStateOf(pair.ownerPlural) }
    var puppyOne by rememberSaveable { mutableStateOf(pair.puppyLabel) }
    var puppyMany by rememberSaveable { mutableStateOf(pair.puppyPlural) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }

    fun saveCurrency() {
        if (currency.isBlank()) return
        vm.request {
            env.graph.engine.act { it.action("pairs/settings", buildJsonObject { put("currency", currency.trim()) }) }
            env.graph.notifier.setUp(env.graph.engine.data.value?.state)
            vm.showToast(vm.strings["saved"])
        }
    }

    fun saveLabels() = vm.request {
        env.graph.engine.act { api ->
            api.action(
                "pairs/settings",
                buildJsonObject {
                    put("owner_label", ownerOne.trim())
                    put("owner_plural", ownerMany.trim())
                    put("puppy_label", puppyOne.trim())
                    put("puppy_plural", puppyMany.trim())
                },
            )
        }
        vm.showToast(vm.strings["saved"])
    }

    fun setStatus(status: String) = vm.request {
        env.graph.engine.act(own = { it is Event.PausedChanged }) {
            it.action("pairs/status", buildJsonObject { put("status", status) })
        }
    }

    fun leaveGroup() = vm.request {
        env.graph.engine.act(own = { it == Event.RemovedFromGroup }) { it.action("members/leave") }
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

    Screen(
        tabs = true,
        bottom = {
            Btn(t["logout"], {
                env.graph.signOut()
                vm.reset(Route.Welcome)
            }, Modifier.fillMaxWidth(), ghost = true)
            Link(t["delete_account"], {
                password = ""
                busy = false
                deleting = true
            }, Modifier.fillMaxWidth())
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                Link(t["terms_title"], { env.graph.platform.openUrl("https://goodpuppy.app/terms") })
                Link(t["privacy_title"], { env.graph.platform.openUrl("https://goodpuppy.app/privacy") })
            }
        },
    ) {
        banner()
        H1(t["settings_title"])
        Field(t["language"]) {
            Box(Modifier.padding(top = 4.dp)) {
                Select(Language.entries.map { it.code to it.label }, env.settings.lang, vm::chooseLanguage)
            }
        }
        Field(t["theme_title"]) { Swatches(env) }
        Field(t["mode_title"]) {
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf("system", "light", "dark").forEach { mode ->
                    Choice(t["mode_$mode"], env.settings.mode == mode, {
                        env.graph.prefs.updateSettings { it.copy(mode = mode) }
                    }, Modifier.weight(1f))
                }
            }
        }

        if (owner) {
            Field(t["currency_label"]) {
                Row(
                    Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Input(
                        currency,
                        {
                            currency = it
                        },
                        Modifier.weight(
                            1f,
                        ),
                        maxLength = 20,
                        imeAction = ImeAction.Done,
                        onImeAction = ::saveCurrency,
                        label = t["currency_label"],
                    )
                    Btn(t["save"], ::saveCurrency, sm = true)
                }
                Hint(t["currency_hint"])
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Section(t["labels_title"])
                Hint(t["labels_hint"])
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Field(t["label_one"], Modifier.weight(1f)) {
                        Input(ownerOne, { ownerOne = it }, maxLength = 20, placeholder = "Owner")
                    }
                    Field(t["label_many"], Modifier.weight(1f)) {
                        Input(ownerMany, { ownerMany = it }, maxLength = 20, placeholder = "Owners")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Field(t["label_one"], Modifier.weight(1f)) {
                        Input(puppyOne, { puppyOne = it }, maxLength = 20, placeholder = "Puppy")
                    }
                    Field(t["label_many"], Modifier.weight(1f)) {
                        Input(puppyMany, { puppyMany = it }, maxLength = 20, placeholder = "Puppies")
                    }
                }
                Btn(t["save"], ::saveLabels, sm = true)
            }
        }

        Section(t["pair_section"])
        if (owner) {
            Btn(t["invite_someone"], { vm.push(Route.Invite(add = true)) }, Modifier.fillMaxWidth())
            if (pair.status == "active") {
                Btn(t["pause"], { setStatus("paused") }, Modifier.fillMaxWidth(), ghost = true)
            }
            if (pair.status == "paused") {
                Btn(t["resume"], { setStatus("active") }, Modifier.fillMaxWidth())
            }
        }
        Btn(t["leave_group"], { leaving = true }, Modifier.fillMaxWidth(), ghost = true)

        NotificationSettings(env)
        LinkSettings(env)
    }

    Sheet(deleting, t["delete_account"], { deleting = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            P(t["delete_hint"])
            Field(t["password"]) {
                Input(password, {
                    password = it
                }, password = true, imeAction = ImeAction.Done, onImeAction = ::deleteAccount, label = t["password"])
            }
            Btn(t["delete_confirm"], ::deleteAccount, Modifier.fillMaxWidth(), enabled = !busy)
        }
    }

    if (leaving) {
        Confirm(env, t["leave_confirm"], onDismiss = { leaving = false }, onConfirm = ::leaveGroup)
    }
}
