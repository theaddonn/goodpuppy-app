package dev.theaddonn.goodpuppy.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.theaddonn.goodpuppy.data.LedgerEntry
import dev.theaddonn.goodpuppy.data.Member
import dev.theaddonn.goodpuppy.data.ROLE_PUPPY
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.data.parseServerTime
import dev.theaddonn.goodpuppy.ui.AnimatedItems
import dev.theaddonn.goodpuppy.ui.Avatar
import dev.theaddonn.goodpuppy.ui.Btn
import dev.theaddonn.goodpuppy.ui.Command
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.FilterChip
import dev.theaddonn.goodpuppy.ui.H1
import dev.theaddonn.goodpuppy.ui.Icon
import dev.theaddonn.goodpuppy.ui.IconButton
import dev.theaddonn.goodpuppy.ui.Li
import dev.theaddonn.goodpuppy.ui.P
import dev.theaddonn.goodpuppy.ui.PageEffect
import dev.theaddonn.goodpuppy.ui.Pane
import dev.theaddonn.goodpuppy.ui.Panel
import dev.theaddonn.goodpuppy.ui.RefreshButton
import dev.theaddonn.goodpuppy.ui.Screen
import dev.theaddonn.goodpuppy.ui.SearchField
import dev.theaddonn.goodpuppy.ui.TitleSmall
import dev.theaddonn.goodpuppy.ui.Txt
import dev.theaddonn.goodpuppy.ui.colors
import dev.theaddonn.goodpuppy.ui.font
import dev.theaddonn.goodpuppy.ui.pageRoom
import dev.theaddonn.goodpuppy.ui.windowClass
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs

/** What an entry is: points given or taken by hand, or a reward paid for. */
enum class LedgerKind { ALL, ADDED, REMOVED, REDEEMED }

val LedgerEntry.kind: LedgerKind
    get() = when {
        type != "manual" -> LedgerKind.REDEEMED
        amount < 0 -> LedgerKind.REMOVED
        else -> LedgerKind.ADDED
    }

/** Which part of the ledger is wanted. [puppy] is empty for everyone. */
data class LedgerFilter(val kind: LedgerKind = LedgerKind.ALL, val puppy: String = "", val query: String = "") {
    val narrows: Boolean get() = this != LedgerFilter()
}

/** The entries that pass; every word of the query has to be in what an entry says, or in whose it is. */
fun filterLedger(
    entries: List<LedgerEntry>,
    filter: LedgerFilter,
    title: (LedgerEntry) -> String,
    name: (String) -> String,
): List<LedgerEntry> {
    val words = filter.query.lowercase().split(' ').filter { it.isNotEmpty() }
    return entries.filter { entry ->
        val said = (title(entry) + "\n" + name(entry.puppy)).lowercase()
        (filter.kind == LedgerKind.ALL || entry.kind == filter.kind) &&
            (filter.puppy.isEmpty() || entry.puppy == filter.puppy) &&
            words.all { it in said }
    }
}

/** Neighbours with the same [key], in order: a ledger is sorted, so these are its days. */
fun <T, K> runs(items: List<T>, key: (T) -> K): List<kotlin.Pair<K, List<T>>> {
    val result = mutableListOf<kotlin.Pair<K, MutableList<T>>>()
    items.forEach { item ->
        val of = key(item)
        if (result.lastOrNull()?.first == of) result.last().second.add(item) else result.add(of to mutableListOf(item))
    }
    return result
}

/** The time on the clock, in this device's time zone. */
fun clockTime(created: String, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val at = parseServerTime(created)?.toLocalDateTime(zone) ?: return ""
    return at.hour.toString().padStart(2, '0') + ":" + at.minute.toString().padStart(2, '0')
}

@Composable
fun rememberLedgerFilter(): MutableState<LedgerFilter> = rememberSaveable(
    stateSaver = listSaver(
        save = { listOf(it.kind.name, it.puppy, it.query) },
        restore = { LedgerFilter(LedgerKind.valueOf(it[0]), it[1], it[2]) },
    ),
) { mutableStateOf(LedgerFilter()) }

@Composable
fun LedgerTab(
    env: Env,
    data: ServerData,
    banner: @Composable () -> Unit,
    filter: MutableState<LedgerFilter>,
    points: PointsForm,
) {
    val t = env.t
    val vm = env.vm
    val wide = windowClass().wide
    val scroll = rememberScrollState()
    val puppies = data.state.members.filter { it.role == ROLE_PUPPY }
    // Someone filtered for may have left since.
    val chosen = filter.value.let { f -> if (puppies.any { it.id == f.puppy }) f else f.copy(puppy = "") }
    val names = data.state.members.associate { it.id to it.name }
    val shown = filterLedger(data.ledger, chosen, { entryTitle(it, t) }) { names[it].orEmpty() }

    // What the header has to give decides what fits in it, whatever the window's class.
    val room = pageRoom(880.dp)
    val search = remember { FocusRequester() }
    PageEffect(vm.command) {
        if (vm.command == Command.SEARCH) {
            if (data.ledger.isNotEmpty()) {
                // A narrow window's box is composed as the page is laid out, after this starts.
                repeat(2) { withFrameNanos {} }
                search.requestFocus()
            }
            vm.command = null
        }
    }

    @Composable
    fun Search(modifier: Modifier) = SearchField(
        filter.value.query,
        { filter.value = filter.value.copy(query = it) },
        t["search_ph"],
        t["clear"],
        modifier,
        search,
    )

    @Composable
    fun Body() {
        if (data.ledger.isEmpty()) {
            P(t["no_moves"])
            return
        }
        Filters(env, chosen, puppies) { filter.value = it }
        if (shown.isEmpty()) P(t["no_matches"]) else Days(env, data, shown, wide)
    }

    if (wide) {
        Pane(
            t["ledger_title"],
            subtitle = t["ledger_sub"],
            width = 880.dp,
            onRefresh = env::refresh,
            banner = banner,
            actions = {
                RefreshButton(env)
                if (data.ledger.isNotEmpty()) Search(Modifier.width(if (room >= 560.dp) 240.dp else 180.dp))
                // The button's words would leave the page's own name no room.
                AddPoints(env, data, points, named = room >= 760.dp)
            },
            scroll = scroll,
        ) { Body() }
    } else {
        Screen(tabs = true, onRefresh = env::refresh, banner = banner, scroll = scroll) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                H1(t["ledger_title"])
                P(t["ledger_sub"])
            }
            if (data.ledger.isNotEmpty()) Search(Modifier.fillMaxWidth())
            Body()
        }
    }
}

/** An Owner's way to a new entry from where the entries are; [named] where there is room for its words. */
@Composable
private fun AddPoints(env: Env, data: ServerData, points: PointsForm, named: Boolean) {
    val puppy = points.likely(data)
    if (!data.isOwner || puppy == null) return
    val text = env.t["add_points"]
    if (named) {
        Btn(text, { points.open(puppy) }, sm = true, enabled = data.isActive)
    } else {
        IconButton(Icon.PLUS_MINUS, text, { points.open(puppy) }, tint = colors.ghost, enabled = data.isActive)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Filters(env: Env, filter: LedgerFilter, puppies: List<Member>, onChange: (LedgerFilter) -> Unit) {
    val t = env.t
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                LedgerKind.ALL to t["filter_all"],
                LedgerKind.ADDED to t["filter_added"],
                LedgerKind.REMOVED to t["filter_removed"],
                LedgerKind.REDEEMED to t["filter_redeemed"],
            ).forEach { (kind, label) ->
                FilterChip(label, filter.kind == kind, { onChange(filter.copy(kind = kind)) })
            }
        }
        // Also for one who is filtered for and has become the only one: there has to be a way back.
        if (puppies.size > 1 || filter.puppy.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(t["everyone"], filter.puppy.isEmpty(), { onChange(filter.copy(puppy = "")) })
                puppies.forEach { puppy ->
                    FilterChip(puppy.name, filter.puppy == puppy.id, { onChange(filter.copy(puppy = puppy.id)) })
                }
            }
        }
    }
}

/** The entries under the day they are from. In a wide window each day is a card of rows. */
@Composable
private fun Days(env: Env, data: ServerData, entries: List<LedgerEntry>, wide: Boolean) {
    val t = env.t
    val several = data.state.members.count { it.role == ROLE_PUPPY } > 1
    val days = runs(entries) { dayLabel(it.created, t) }
    Column(verticalArrangement = Arrangement.spacedBy(if (wide) 20.dp else 12.dp)) {
        days.forEach { (day, ofDay) ->
            // By its name: filtering takes days away, and the next must not inherit what one remembered.
            key(day) {
                Column(verticalArrangement = Arrangement.spacedBy(if (wide) 8.dp else 0.dp)) {
                    Txt(day, font(13, 800, colors.sub), Modifier.semantics { heading() })
                    if (wide) {
                        Panel(gap = 0.dp, padding = 0.dp) {
                            AnimatedItems(ofDay, { it.id }) { entry ->
                                WideEntry(env, data, entry, several, divider = entry.id != ofDay.lastOrNull()?.id)
                            }
                        }
                    } else {
                        AnimatedItems(ofDay, { it.id }) { entry ->
                            Li {
                                val who = data.state.members.firstOrNull { it.id == entry.puppy }?.name ?: "—"
                                val small = listOf(who.takeIf { several }, clockTime(entry.created))
                                    .filterNot { it.isNullOrEmpty() }
                                    .joinToString(" · ")
                                TitleSmall(entryTitle(entry, t), small, Modifier.weight(1f), size = 15)
                                Amount(entry)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** [several] puppies are to be told apart; with one, its face on every row would say nothing. */
@Composable
private fun WideEntry(env: Env, data: ServerData, entry: LedgerEntry, several: Boolean, divider: Boolean) {
    val who = data.state.members.firstOrNull { it.id == entry.puppy }
    val small = listOfNotNull((who?.name ?: "—").takeIf { several }, clockTime(entry.created))
        .filterNot { it.isEmpty() }
        .joinToString(" · ")
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Li(divider = divider) {
            if (several) Avatar(who?.avatarKey, 34.dp)
            TitleSmall(entryTitle(entry, env.t), small, Modifier.weight(1f), size = 15)
            Amount(entry)
        }
    }
}

@Composable
internal fun Amount(entry: LedgerEntry) {
    val up = entry.amount > 0
    Row(
        Modifier.background((if (up) colors.up else colors.dn).copy(alpha = 0.12f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt((if (up) "+" else "−") + abs(entry.amount), font(15, 800, if (up) colors.up else colors.dn))
    }
}
