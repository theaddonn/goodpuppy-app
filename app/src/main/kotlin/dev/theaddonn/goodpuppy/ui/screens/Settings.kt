package dev.theaddonn.goodpuppy.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.notify.Event
import dev.theaddonn.goodpuppy.notify.RealtimeService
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
import dev.theaddonn.goodpuppy.ui.Sheet
import dev.theaddonn.goodpuppy.ui.Txt
import dev.theaddonn.goodpuppy.ui.colors
import dev.theaddonn.goodpuppy.ui.font
import dev.theaddonn.goodpuppy.ui.openWeb
import dev.theaddonn.goodpuppy.ui.paletteAccent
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
                        Box(Modifier.size(28.dp).background(androidx.compose.ui.graphics.Color(paletteAccent(name)), CircleShape))
                        Txt(env.t["pal_$name"], font(13, 700, colors.tx))
                    }
                }
            }
        }
    }
}

private fun Context.openNotificationSettings() {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    runCatching { startActivity(intent) }
}

/** False while Android would still send the site's links to the browser. Always true before 12. */
private fun Context.opensSiteLinks(): Boolean {
    if (Build.VERSION.SDK_INT < 31) return true
    val state = getSystemService(DomainVerificationManager::class.java)
        .getDomainVerificationUserState(packageName) ?: return true
    val host = state.hostToStateMap["goodpuppy.app"] ?: return true
    return state.isLinkHandlingAllowed && host != DomainVerificationUserState.DOMAIN_STATE_NONE
}

/** Not on the website: shown only until links open here. */
@Composable
private fun LinkSettings(env: Env) {
    if (Build.VERSION.SDK_INT < 31) return
    val context = LocalContext.current
    var opens by remember { mutableStateOf(context.opensSiteLinks()) }
    LifecycleResumeEffect(Unit) {
        opens = context.opensSiteLinks()
        onPauseOrDispose {}
    }
    if (opens) return
    Btn(env.t["links_open"], {
        val intent = Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, "package:${context.packageName}".toUri())
        runCatching { context.startActivity(intent) }
    }, Modifier.fillMaxWidth(), ghost = true)
    Hint(env.t["links_hint"])
}

/** Not on the website: how and when this phone hears about changes. */
@Composable
private fun NotificationSettings(env: Env) {
    val t = env.t
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(env.graph.notifier.allowed()) }
    // The user may have just come back from the system settings.
    LifecycleResumeEffect(Unit) {
        allowed = env.graph.notifier.allowed()
        onPauseOrDispose {}
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = env.graph.notifier.allowed()
        // Denied for good: only the system settings can change it now.
        if (!granted) context.openNotificationSettings()
    }

    Section(t["notif_section"])
    if (!allowed) {
        Btn(t["notif_allow"], {
            if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            else context.openNotificationSettings()
        }, Modifier.fillMaxWidth())
    }
    Check(env.settings.instantNotifications, { on ->
        env.graph.prefs.updateSettings { it.copy(instantNotifications = on) }
        RealtimeService.apply(context)
    }) {
        Column {
            Txt(t["notif_instant"], CheckLabel)
            Hint(t["notif_instant_hint"])
        }
    }
    Btn(t["notif_choose"], { context.openNotificationSettings() }, Modifier.fillMaxWidth(), ghost = true)
}

@Composable
fun SettingsTab(env: Env, data: ServerData, banner: @Composable () -> Unit) {
    val t = env.t
    val vm = env.vm
    val context = LocalContext.current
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
            env.graph.notifier.createChannels(env.graph.engine.data.value?.state)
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                Link(t["terms_title"], { context.openWeb("https://goodpuppy.app/terms") })
                Link(t["privacy_title"], { context.openWeb("https://goodpuppy.app/privacy") })
            }
        },
    ) {
        banner()
        H1(t["settings_title"])
        Field(t["language"]) {
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Choice("Español", env.settings.lang == "es", { vm.chooseLanguage("es") }, Modifier.weight(1f))
                Choice("English", env.settings.lang == "en", { vm.chooseLanguage("en") }, Modifier.weight(1f))
            }
        }
        Field(t["theme_title"]) { Swatches(env) }

        if (owner) {
            Field(t["currency_label"]) {
                Row(
                    Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Input(currency, { currency = it }, Modifier.weight(1f), maxLength = 20, imeAction = ImeAction.Done, onImeAction = ::saveCurrency, label = t["currency_label"])
                    Btn(t["save"], ::saveCurrency, sm = true)
                }
                Hint(t["currency_hint"])
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Section(t["labels_title"])
                Hint(t["labels_hint"])
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Field(t["label_one"], Modifier.weight(1f)) { Input(ownerOne, { ownerOne = it }, maxLength = 20, placeholder = "Owner") }
                    Field(t["label_many"], Modifier.weight(1f)) { Input(ownerMany, { ownerMany = it }, maxLength = 20, placeholder = "Owners") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Field(t["label_one"], Modifier.weight(1f)) { Input(puppyOne, { puppyOne = it }, maxLength = 20, placeholder = "Puppy") }
                    Field(t["label_many"], Modifier.weight(1f)) { Input(puppyMany, { puppyMany = it }, maxLength = 20, placeholder = "Puppies") }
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
                Input(password, { password = it }, password = true, imeAction = ImeAction.Done, onImeAction = ::deleteAccount, label = t["password"])
            }
            Btn(t["delete_confirm"], ::deleteAccount, Modifier.fillMaxWidth(), enabled = !busy)
        }
    }

    if (leaving) {
        Confirm(env, t["leave_confirm"], onDismiss = { leaving = false }, onConfirm = ::leaveGroup)
    }
}
