package dev.theaddonn.goodpuppy.ui.screens

import dev.theaddonn.goodpuppy.data.parseServerTime
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.LedgerEntry
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.ui.Banner
import dev.theaddonn.goodpuppy.ui.Btn
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.P
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.Screen
import dev.theaddonn.goodpuppy.ui.Tab
import dev.theaddonn.goodpuppy.ui.TabBar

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
        else -> shortDate(date, t.lang)
    }
}

private val MONTHS_EN = "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split(' ')
private val MONTHS_ES = "ene feb mar abr may jun jul ago sept oct nov dic".split(' ')

/** What the browser writes for {day: "numeric", month: "short"} in the two languages. */
private fun shortDate(date: LocalDate, lang: String): String {
    val month = date.month.number - 1
    return if (lang == "en") "${MONTHS_EN[month]} ${date.day}" else "${date.day} ${MONTHS_ES[month]}"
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

    LaunchedEffect(attempt) {
        failed = false
        try {
            env.graph.engine.sync()
        } catch (e: ApiException) {
            failed = true
        }
        checked = true
    }
    // Redirects only once the server has answered, never on stale data.
    LaunchedEffect(checked, data?.state) {
        val state = data?.state ?: return@LaunchedEffect
        if (!checked || failed) return@LaunchedEffect
        when {
            state.pair == null -> vm.reset(Route.PairUp)
            state.members.size < 2 -> vm.reset(Route.Invite())
        }
    }

    val pair = data?.state?.pair
    if (data == null || pair == null) {
        Screen(centered = true) {
            if (failed) {
                P(t["offline"], center = true)
                Btn(t["retry"], { attempt++ }, Modifier.fillMaxWidth())
            }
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

    val banner: @Composable () -> Unit = {
        if (pair.status == "paused") Banner(t["paused_banner"])
    }

    Box(Modifier.fillMaxSize()) {
        when (current) {
            "ledger" -> LedgerTab(env, data, banner)
            "shop" -> ShopTab(env, data, banner)
            "puppies" -> PuppiesTab(env, data, banner)
            "settings" -> SettingsTab(env, data, banner)
            else -> HomeTab(env, data, banner)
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
