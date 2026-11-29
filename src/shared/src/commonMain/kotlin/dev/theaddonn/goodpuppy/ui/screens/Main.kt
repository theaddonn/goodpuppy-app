package dev.theaddonn.goodpuppy.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.LedgerEntry
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.data.parseServerTime
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.ui.Banner
import dev.theaddonn.goodpuppy.ui.Btn
import dev.theaddonn.goodpuppy.ui.Collapse
import dev.theaddonn.goodpuppy.ui.Direction
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.HomeSkeleton
import dev.theaddonn.goodpuppy.ui.LocalMotion
import dev.theaddonn.goodpuppy.ui.P
import dev.theaddonn.goodpuppy.ui.PageEffect
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.Screen
import dev.theaddonn.goodpuppy.ui.Tab
import dev.theaddonn.goodpuppy.ui.TabBar
import dev.theaddonn.goodpuppy.ui.inert
import dev.theaddonn.goodpuppy.ui.latest
import dev.theaddonn.goodpuppy.ui.pageTransition
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** A day as [dayLabel] names it, and the time on the clock. */
fun timeLabel(
    at: Long,
    t: Strings,
    now: Instant = Clock.System.now(),
    zone: TimeZone = TimeZone.currentSystemDefault(),
): String {
    val then = Instant.fromEpochMilliseconds(at)
    val clock = then.toLocalDateTime(zone)
    val time = clock.hour.toString().padStart(2, '0') + ":" + clock.minute.toString().padStart(2, '0')
    return dayLabel(then.toString(), t, now, zone) + " " + time
}

/** "Today", "Yesterday" or the day and month, in the phone's time zone. */
fun dayLabel(
    created: String,
    t: Strings,
    now: Instant = Clock.System.now(),
    zone: TimeZone = TimeZone.currentSystemDefault(),
): String {
    val date = parseServerTime(created)?.toLocalDateTime(zone)?.date ?: return ""
    val today = now.toLocalDateTime(zone).date
    return when (date) {
        today -> t["today"]
        today.minus(1, DateTimeUnit.DAY) -> t["yesterday"]
        else -> t.language.shortDate(date.day, date.month.number)
    }
}

fun entryTitle(entry: LedgerEntry, t: Strings): String =
    if (entry.type == "manual") entry.reason else t["redeem"] + ": " + entry.reason.removePrefix("Canje: ")

/** The signed-in part of the app: one page per tab, and the tab bar. */
@Composable
fun MainScreen(env: Env, tab: String) {
    val t = env.t
    val vm = env.vm
    val data = env.data
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var checked by remember { mutableStateOf(false) }

    // Each tab asks for news, as the website's pages do.
    PageEffect(attempt, tab) {
        failed = false
        try {
            env.graph.engine.sync()
        } catch (e: ApiException) {
            failed = true
        }
        checked = true
    }
    // Redirects only once the server has answered, never on stale data.
    PageEffect(checked, data?.state, env.outdated == null) {
        val state = data?.state ?: return@PageEffect
        if (!checked || (failed && env.outdated != null)) return@PageEffect
        when {
            state.pair == null -> vm.reset(Route.PairUp)
            state.members.size < 2 -> vm.reset(Route.Invite())
        }
    }

    val pair = data?.state?.pair
    if (data == null || pair == null) {
        if (!failed) {
            HomeSkeleton(t["loading"])
            return
        }
        Screen(centered = true) {
            P(t["offline"], center = true)
            Btn(t["retry"], { attempt++ }, Modifier.fillMaxWidth())
        }
        return
    }

    val tabs = buildList {
        add(Tab("home", t["tab_home"]))
        add(Tab("ledger", t["tab_ledger"]))
        add(Tab("shop", t["tab_shop"]))
        if (data.state.members.size > 2) add(Tab("puppies", t["tab_puppies"]))
        add(Tab("settings", t["tab_settings"]))
    }
    val current = tab.takeIf { id -> tabs.any { it.id == id } } ?: "home"

    // Still shows what it said while it closes.
    val old = latest(env.outdated)
    val banner: @Composable () -> Unit = {
        Collapse(pair.status == "paused") { Box(Modifier.padding(bottom = 16.dp)) { Banner(t["paused_banner"]) } }
        Collapse(env.outdated != null) {
            Box(Modifier.padding(bottom = 16.dp)) {
                Banner(
                    t("stale", "when" to timeLabel(old?.at ?: 0, t)),
                    action = t["retry"],
                    onAction = { vm.once("refresh") { env.refresh() } },
                )
            }
        }
    }

    val moving = LocalMotion.current
    val shift = with(LocalDensity.current) { 20.dp.roundToPx() }
    val order = tabs.map { it.id }
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = current,
            modifier = Modifier.fillMaxSize(),
            // Towards the side the new tab is on, and quicker than a change of page.
            transitionSpec = {
                val right = order.indexOf(targetState) > order.indexOf(initialState)
                pageTransition(if (right) Direction.FORWARD else Direction.BACK, shift, moving, millis = 220)
            },
        ) { shown ->
            Box(Modifier.fillMaxSize().inert(shown != current)) {
                when (shown) {
                    "ledger" -> LedgerTab(env, data, banner)
                    "shop" -> ShopTab(env, data, banner)
                    "puppies" -> PuppiesTab(env, data, banner)
                    "settings" -> SettingsTab(env, data, banner)
                    else -> HomeTab(env, data, banner)
                }
            }
        }
        TabBar(tabs, current, vm::selectTab, Modifier.align(Alignment.BottomCenter))
    }
}

/** True when this user runs the group (as opposed to collecting points in it). */
val ServerData.isOwner get() = state.role == "owner"
val ServerData.isActive get() = state.pair?.status == "active"

/**
 * A points amount or cost as typed, or null if it isn't a whole number from 1 up. Stripping the
 * odd characters instead would turn "2.5" into 25.
 */
fun wholeAmount(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..9_999_999 }
