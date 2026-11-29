package dev.theaddonn.goodpuppy.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.snapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.theaddonn.goodpuppy.data.Part
import dev.theaddonn.goodpuppy.data.ROLE_PUPPY
import dev.theaddonn.goodpuppy.data.Redemption
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.notify.Event
import dev.theaddonn.goodpuppy.notify.concerns
import dev.theaddonn.goodpuppy.ui.AVATAR_PAW
import dev.theaddonn.goodpuppy.ui.AnimatedItems
import dev.theaddonn.goodpuppy.ui.Avatar
import dev.theaddonn.goodpuppy.ui.Banner
import dev.theaddonn.goodpuppy.ui.Btn
import dev.theaddonn.goodpuppy.ui.Cd
import dev.theaddonn.goodpuppy.ui.Chip
import dev.theaddonn.goodpuppy.ui.Choice
import dev.theaddonn.goodpuppy.ui.CollapseValue
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.Field
import dev.theaddonn.goodpuppy.ui.GpCard
import dev.theaddonn.goodpuppy.ui.H1
import dev.theaddonn.goodpuppy.ui.Input
import dev.theaddonn.goodpuppy.ui.Li
import dev.theaddonn.goodpuppy.ui.Link
import dev.theaddonn.goodpuppy.ui.P
import dev.theaddonn.goodpuppy.ui.Pp
import dev.theaddonn.goodpuppy.ui.PressFeedback
import dev.theaddonn.goodpuppy.ui.Screen
import dev.theaddonn.goodpuppy.ui.Section
import dev.theaddonn.goodpuppy.ui.Select
import dev.theaddonn.goodpuppy.ui.Sheet
import dev.theaddonn.goodpuppy.ui.TitleSmall
import dev.theaddonn.goodpuppy.ui.Txt
import dev.theaddonn.goodpuppy.ui.avatarDisc
import dev.theaddonn.goodpuppy.ui.colors
import dev.theaddonn.goodpuppy.ui.counted
import dev.theaddonn.goodpuppy.ui.font
import dev.theaddonn.goodpuppy.ui.pawLanding
import dev.theaddonn.goodpuppy.ui.tap
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** `margin: 0 -24px`: lets a horizontal scroller run to the screen edges. */
private fun Modifier.bleed(by: Dp) = layout { measurable, constraints ->
    val extra = by.roundToPx() * 2
    val placeable = measurable.measure(
        constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra),
    )
    layout(constraints.maxWidth, placeable.height) { placeable.place(-by.roundToPx(), 0) }
}

/** Snaps so that a card's left edge meets the screen's. */
private fun cardSnap(state: ScrollState, inset: Int, step: Float) = snapFlingBehavior(
    snapLayoutInfoProvider = object : SnapLayoutInfoProvider {
        override fun calculateSnapOffset(velocity: Float): Float {
            // A flick moves at least to the next card in its direction.
            val raw = (state.value - inset) / step
            val index = when {
                velocity > 400f -> ceil(raw)
                velocity < -400f -> floor(raw)
                else -> round(raw)
            }
            val target = (inset + index.coerceAtLeast(0f) * step).coerceAtMost(state.maxValue.toFloat())
            return target - state.value
        }
    },
    decayAnimationSpec = exponentialDecay(),
    snapAnimationSpec = spring(stiffness = Spring.StiffnessMediumLow),
)

@Composable
fun HomeTab(env: Env, data: ServerData, banner: @Composable () -> Unit) {
    val t = env.t
    val vm = env.vm
    val state = data.state
    val owner = data.isOwner
    val puppies = state.members.filter { it.role == ROLE_PUPPY }
    val others = state.members.filter { it.id != env.myId }

    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var target by rememberSaveable { mutableStateOf("") }
    var sign by rememberSaveable { mutableStateOf(1) }
    var amount by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    // Emptied when next opened, not when saved: the sheet is still showing them as it slides away.
    var saved by rememberSaveable { mutableStateOf(false) }

    fun save() {
        val n = wholeAmount(amount)
        if (busy || amount.isBlank() || reason.isBlank()) return
        if (n == null) return vm.showToast(vm.strings["err_number"])
        busy = true
        val delta = sign * n
        val puppy = target
        val why = reason
        vm.request(onError = {
            vm.showToast(vm.strings.serverError(it.status, it.serverMessage))
            busy = false
        }) {
            env.graph.engine.act(
                own = {
                    it is Event.Points && it.entry.puppy == puppy && it.entry.amount == delta &&
                        it.entry.reason == why.trim()
                },
            ) { api ->
                api.action(
                    "ledger/add",
                    buildJsonObject {
                        put("puppy_id", puppy)
                        put("amount", delta)
                        put("reason", why.trim())
                    },
                )
            }
            vm.showToast(vm.strings["saved"])
            sheetOpen = false
            saved = true
        }
    }

    Screen(tabs = true, onRefresh = env::refresh, banner = banner) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            H1(t("hello", "name" to env.user?.name.orEmpty()), Modifier.weight(1f), size = 24)
            // Where the launch animation's paw comes to rest.
            Avatar(env.user?.avatarKey, 48.dp, Modifier.pawLanding(avatarDisc(env.user?.avatarKey), AVATAR_PAW))
        }

        // What comes and goes around the balances brings its own space with it.
        Column {
            if (owner) {
                // What waits for an Owner's answer comes before what they may want to do.
                CollapseValue(data.requests.ifEmpty { null }) {
                    PendingRequests(env, data, it, Modifier.padding(bottom = 16.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Section(t["puppies_balances"])
                    AnimatedItems(puppies, { it.id }, gap = 12.dp) { puppy ->
                        Cd {
                            Row(
                                Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Avatar(puppy.avatarKey, 48.dp)
                                Column {
                                    Txt(puppy.name, font(16, 700, colors.tx))
                                    Pp(counted(puppy.balance), font(13, 600, colors.sub), t.currency)
                                }
                            }
                            Btn("±", {
                                target = puppy.id
                                if (saved) {
                                    amount = ""
                                    reason = ""
                                    sign = 1
                                    saved = false
                                    busy = false
                                }
                                sheetOpen = true
                            }, sm = true, enabled = data.isActive, description = t["add_points"])
                        }
                    }
                }
                // The list above says this by itself, unless the server wouldn't hand it over.
                val unlisted = data.requests.isEmpty() || Part.REQUESTS in data.missing
                CollapseValue(state.pending.takeIf { it > 0 && unlisted }) {
                    Box(Modifier.padding(top = 16.dp)) { Banner(pendingText(env, it)) }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().background(colors.balbg, RoundedCornerShape(28.dp)).padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    P(t["your_points"], color = colors.baltx)
                    Txt(counted(state.balance).toString(), font(48, 800, colors.baltx, 1f))
                    CollapseValue(state.pending.takeIf { it > 0 }) { P(pendingText(env, it), color = colors.baltx) }
                }
            }

            if (!owner) {
                CollapseValue(data.requests.ifEmpty { null }) {
                    PendingRequests(env, data, it, Modifier.padding(top = 16.dp))
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Section(t["tab_shop"])
            Link(t["see_all"], { vm.selectTab("shop") }, padding = 0.dp)
        }
        val rewards = data.rewards.filter { it.active }.take(6)
        if (rewards.isEmpty()) {
            P(t["no_rewards"])
        } else {
            val density = LocalDensity.current
            val inset = with(density) { 24.dp.roundToPx() }
            val step = with(density) { 160.dp.toPx() } // card plus gap
            val strip = rememberScrollState(inset)
            val snap = remember(strip, inset, step) { cardSnap(strip, inset, step) }
            Row(
                Modifier
                    .bleed(24.dp)
                    .horizontalScroll(strip, flingBehavior = snap)
                    .padding(start = 24.dp, end = 24.dp, bottom = 6.dp)
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rewards.forEach { reward ->
                    Column(
                        Modifier
                            .width(148.dp)
                            .fillMaxHeight()
                            .heightIn(min = 104.dp)
                            .tap(feedback = PressFeedback.Card) { vm.selectTab("shop") }
                            .background(colors.card, RoundedCornerShape(20.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Txt(reward.title, font(16, 700, colors.tx), Modifier.padding(bottom = 10.dp))
                        Chip { Pp(reward.cost, it, t.currency) }
                    }
                }
            }
        }

        Section(t["last_moves"])
        val recent = data.ledger.take(3)
        if (recent.isEmpty()) {
            P(t["no_moves"])
        } else {
            LedgerLines(env, data, recent)
        }

        Section(t[if (state.members.size > 2) "group_section" else "partner_section"])
        Cd {
            if (state.members.size > 2) {
                Row {
                    others.take(5).forEachIndexed { index, member ->
                        Box(
                            Modifier
                                .offset(x = (-10 * index).dp)
                                .border(3.dp, colors.card, CircleShape)
                                .padding(3.dp),
                        ) { Avatar(member.avatarKey, 38.dp) }
                    }
                }
                Btn(t["tab_puppies"], { vm.selectTab("puppies") }, ghost = true, sm = true)
            } else {
                val partner = others.firstOrNull()
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(partner?.avatarKey, 48.dp)
                    TitleSmall(partner?.name.orEmpty(), partner?.let { t.role(it.role) }.orEmpty())
                }
                Btn(t["tab_settings"], { vm.selectTab("settings") }, ghost = true, sm = true)
            }
        }
    }

    Sheet(sheetOpen, t["points_title"], { sheetOpen = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (puppies.size > 1) {
                Field(t["for_puppy"]) {
                    Select(puppies.map { it.id to it.name }, target) { target = it }
                }
            } else {
                P(puppies.firstOrNull { it.id == target }?.name ?: "—")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Choice("+ " + t["add"], sign == 1, { sign = 1 }, Modifier.weight(1f))
                Choice("− " + t["subtract"], sign == -1, { sign = -1 }, Modifier.weight(1f))
            }
            Field(t["amount"]) {
                Input(
                    amount,
                    { amount = it },
                    maxLength = 16,
                    keyboard = KeyboardType.Number,
                    imeAction = ImeAction.Next,
                    label = t["amount"],
                )
            }
            Field(t["reason"]) {
                Input(
                    reason,
                    { reason = it },
                    placeholder = t["reason_ph"],
                    maxLength = 200,
                    imeAction = ImeAction.Done,
                    onImeAction = ::save,
                    label = t["reason"],
                )
            }
            val filled = amount.isNotBlank() && reason.isNotBlank()
            Btn(t["save"], ::save, Modifier.fillMaxWidth(), enabled = !busy && filled)
        }
    }
}

internal fun pendingText(env: Env, n: Int) = if (n == 1) env.t["pending_one"] else env.t("pending_many", "n" to n)

private const val DECIDING = "decide"
private val SETTLE = 600.milliseconds

/** Redemptions waiting for an owner; the requester may withdraw theirs. */
@Composable
private fun PendingRequests(env: Env, data: ServerData, requests: List<Redemption>, modifier: Modifier) {
    val t = env.t
    val vm = env.vm

    // A list that has just appeared or moved may have put a button under a finger meant for another.
    // The banners above the list move it too.
    val shownAt = remember(requests.map { it.id }, env.outdated != null, data.state.pair?.status) {
        TimeSource.Monotonic.markNow()
    }

    // One decision at a time: the list closes up after each, putting the next buttons under the finger.
    val deciding = vm.isSending(DECIDING)

    fun send(id: String, action: String) = vm.once(DECIDING) {
        env.graph.engine.act(own = { it.concerns(id) }) { api ->
            api.action(
                "redemptions/decide",
                buildJsonObject {
                    put("id", id)
                    put("action", action)
                },
            )
        }
        env.graph.notifier.cancelRequest(id)
        val done = mapOf("approve" to "approved", "reject" to "rejected", "cancel" to "cancelled")
        vm.showToast(vm.strings[done.getValue(action)])
    }

    fun decide(id: String, action: String) {
        if (shownAt.elapsedNow() < SETTLE) return
        send(id, action)
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Section(t["pending_title"])
        AnimatedItems(requests, { it.id }, gap = 12.dp) { request ->
            val requester = data.state.members.firstOrNull { it.id == request.requestedBy }?.name ?: "—"

            @Composable
            fun What(modifier: Modifier) = Column(modifier) {
                Txt(request.rewardTitle, font(16, 700, colors.tx))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (data.isOwner) Txt("$requester · ", font(13, 600, colors.sub))
                    Pp(abs(request.cost), font(13, 600, colors.sub), t.currency)
                }
            }

            if (data.isOwner) {
                // Two buttons beside the title would leave it a few letters' width in most languages.
                GpCard(stretch = true, gap = 12.dp) {
                    What(Modifier.fillMaxWidth())
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    ) {
                        Btn(t["reject"], { decide(request.id, "reject") }, ghost = true, sm = true, enabled = !deciding)
                        Btn(t["approve"], { decide(request.id, "approve") }, sm = true, enabled = !deciding)
                    }
                }
            } else {
                Cd {
                    What(Modifier.weight(1f).padding(end = 12.dp))
                    if (request.requestedBy == env.myId) {
                        Btn(t["cancel"], { decide(request.id, "cancel") }, ghost = true, sm = true, enabled = !deciding)
                    }
                }
            }
        }
    }
}

/** A block of `.li` rows; shared by the home and ledger tabs. */
@Composable
fun LedgerLines(env: Env, data: ServerData, entries: List<dev.theaddonn.goodpuppy.data.LedgerEntry>) {
    val t = env.t
    val several = data.state.members.count { it.role == ROLE_PUPPY } > 1
    AnimatedItems(entries, { it.id }) { entry ->
        Li {
            val who = if (several) {
                " · " + (
                    data.state.members.firstOrNull {
                        it.id == entry.puppy
                    }?.name ?: "—"
                    )
            } else {
                ""
            }
            TitleSmall(entryTitle(entry, t), dayLabel(entry.created, t) + who, Modifier.weight(1f), size = 15)
            Txt(
                (if (entry.amount > 0) "+" else "−") + abs(entry.amount),
                font(15, 700, if (entry.amount > 0) colors.up else colors.dn),
            )
        }
    }
}
