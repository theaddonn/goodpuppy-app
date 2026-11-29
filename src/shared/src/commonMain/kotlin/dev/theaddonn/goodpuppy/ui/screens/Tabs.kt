package dev.theaddonn.goodpuppy.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.theaddonn.goodpuppy.data.Member
import dev.theaddonn.goodpuppy.data.ROLE_PUPPY
import dev.theaddonn.goodpuppy.data.Reward
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.notify.Event
import dev.theaddonn.goodpuppy.ui.AnimatedItems
import dev.theaddonn.goodpuppy.ui.Avatar
import dev.theaddonn.goodpuppy.ui.Btn
import dev.theaddonn.goodpuppy.ui.Cd
import dev.theaddonn.goodpuppy.ui.Check
import dev.theaddonn.goodpuppy.ui.CheckLabel
import dev.theaddonn.goodpuppy.ui.Chip
import dev.theaddonn.goodpuppy.ui.Command
import dev.theaddonn.goodpuppy.ui.Confirm
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.Field
import dev.theaddonn.goodpuppy.ui.Grid
import dev.theaddonn.goodpuppy.ui.H1
import dev.theaddonn.goodpuppy.ui.Input
import dev.theaddonn.goodpuppy.ui.Link
import dev.theaddonn.goodpuppy.ui.P
import dev.theaddonn.goodpuppy.ui.PageEffect
import dev.theaddonn.goodpuppy.ui.Pane
import dev.theaddonn.goodpuppy.ui.Panel
import dev.theaddonn.goodpuppy.ui.Pp
import dev.theaddonn.goodpuppy.ui.RefreshButton
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.Screen
import dev.theaddonn.goodpuppy.ui.Sheet
import dev.theaddonn.goodpuppy.ui.TitleSmall
import dev.theaddonn.goodpuppy.ui.Txt
import dev.theaddonn.goodpuppy.ui.colors
import dev.theaddonn.goodpuppy.ui.counted
import dev.theaddonn.goodpuppy.ui.font
import dev.theaddonn.goodpuppy.ui.latest
import dev.theaddonn.goodpuppy.ui.windowClass
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
private fun PageHeading(title: String, sub: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        H1(title)
        P(sub)
    }
}

/** The reward being created (no id) or edited in the sheet. */
private data class Draft(
    val id: String? = null,
    val title: String = "",
    val description: String = "",
    val cost: String = "",
    val active: Boolean = true,
)

@Composable
fun ShopTab(env: Env, data: ServerData, banner: @Composable () -> Unit) {
    val t = env.t
    val vm = env.vm
    val owner = data.isOwner
    val balance = data.state.balance
    var draft by remember { mutableStateOf<Draft?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // The reward someone is being asked whether to redeem.
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    val rewards = if (owner) data.rewards else data.rewards.filter { it.active }

    fun save() {
        val reward = draft ?: return
        val cost = wholeAmount(reward.cost)
        if (busy || reward.title.isBlank() || reward.cost.isBlank()) return
        if (cost == null) return vm.showToast(vm.strings["err_number"])
        busy = true
        vm.request(onError = {
            vm.showToast(vm.strings.serverError(it.status, it.serverMessage))
            busy = false
        }) {
            env.graph.engine.act { api ->
                api.action(
                    "rewards/save",
                    buildJsonObject {
                        reward.id?.let { put("id", it) }
                        put("title", reward.title.trim())
                        put("description", reward.description.trim())
                        put("cost", cost)
                        put("active", reward.active)
                    },
                )
            }
            vm.showToast(vm.strings["saved"])
            draft = null
            busy = false
        }
    }

    fun delete(id: String) = vm.request {
        env.graph.engine.act { it.action("rewards/delete", buildJsonObject { put("id", id) }) }
        draft = null
    }

    fun redeemKey(reward: Reward) = "redeem:" + reward.id

    fun waiting(reward: Reward) = data.requests.count { it.requestedBy == env.myId && it.isFor(reward) }

    fun redeem(reward: Reward) = vm.once(redeemKey(reward)) {
        env.graph.engine.act(own = { it is Event.Points && it.entry.type != "manual" && it.forMe }) {
            it.action("redemptions/request", buildJsonObject { put("reward_id", reward.id) })
        }
        vm.showToast(vm.strings["requested"])
    }

    fun edit(reward: Reward?) {
        busy = false
        draft = if (reward == null) {
            Draft()
        } else {
            Draft(reward.id, reward.title, reward.description, reward.cost.toString(), reward.active)
        }
    }

    val wide = windowClass().wide
    val scroll = rememberScrollState()
    PageEffect(vm.command) {
        if (vm.command == Command.NEW && owner) {
            vm.command = null
            // A form being filled in is not to be emptied by asking again.
            if (draft == null) edit(null)
        }
    }

    @Composable
    fun Card(reward: Reward, modifier: Modifier, fill: Boolean) = RewardCard(env, data, reward, modifier, fill) {
        if (owner) {
            Btn(t["edit_reward"], { edit(reward) }, ghost = true, sm = true)
        } else {
            val short = reward.cost - balance
            Btn(
                t["canjear"],
                { asking = reward.id },
                sm = true,
                enabled = data.isActive && short <= 0 && !vm.isSending(redeemKey(reward)),
                content = if (short <= 0) {
                    null
                } else {
                    { style ->
                        Txt(t["missing"] + " ", style)
                        Pp(short, style, t.currency)
                    }
                },
            )
        }
    }

    if (wide) {
        Pane(
            t["shop_title"],
            onRefresh = env::refresh,
            banner = banner,
            actions = {
                RefreshButton(env)
                if (owner) {
                    Btn(t["new_reward"], { edit(null) }, sm = true)
                } else {
                    Chip { Pp(counted(balance), it, t.currency) }
                }
            },
            scroll = scroll,
        ) {
            if (rewards.isEmpty()) {
                P(t["no_rewards"])
            } else {
                Grid(rewards, min = 260.dp, key = { it.id }) { reward, modifier -> Card(reward, modifier, true) }
            }
        }
    } else {
        Screen(tabs = true, onRefresh = env::refresh, banner = banner, scroll = scroll) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                H1(t["shop_title"])
                if (!owner) Chip { Pp(counted(balance), it, t.currency) }
            }
            if (owner) Btn(t["new_reward"], { edit(null) }, Modifier.fillMaxWidth())
            if (rewards.isEmpty()) {
                P(t["no_rewards"])
            } else {
                AnimatedItems(rewards, { it.id }, gap = 12.dp) { reward -> Card(reward, Modifier, false) }
            }
        }
    }

    // The sheet still shows the reward while it slides away.
    val last = latest(draft)
    Sheet(draft != null, t[if (last?.id != null) "edit_reward" else "new_reward"], { draft = null }) {
        val reward = draft ?: last ?: return@Sheet
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(t["reward_title"]) {
                Input(
                    reward.title,
                    {
                        draft = reward.copy(title = it)
                    },
                    maxLength = 80,
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next,
                    label = t["reward_title"],
                    autoFocus = true,
                )
            }
            Field(t["reward_desc"]) {
                Input(
                    reward.description,
                    {
                        draft = reward.copy(description = it)
                    },
                    maxLength = 300,
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next,
                    label = t["reward_desc"],
                )
            }
            Field(t["reward_cost"]) {
                Input(
                    reward.cost,
                    { draft = reward.copy(cost = it) },
                    maxLength = 16,
                    keyboard = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                    onImeAction = ::save,
                    label = t["reward_cost"],
                )
            }
            Check(reward.active, { draft = reward.copy(active = it) }) { Txt(t["reward_active"], CheckLabel) }
            val filled = reward.title.isNotBlank() && reward.cost.isNotBlank()
            Btn(t["save"], ::save, Modifier.fillMaxWidth(), enabled = !busy && filled)
            if (reward.id != null) {
                Btn(t["delete"], { confirmDelete = true }, Modifier.fillMaxWidth(), ghost = true)
            }
        }
    }

    LaunchedEffect(rewards) { if (rewards.none { it.id == asking }) asking = null }
    // Looked up afresh: the price may change, or the reward go, while the question is up.
    rewards.firstOrNull { it.id == asking }?.let { reward ->
        val question = if (waiting(reward) > 0) "redeem_again" else "redeem_confirm"
        Confirm(
            env,
            t(question, "reward" to reward.title, "n" to reward.cost),
            onDismiss = { asking = null },
            confirm = t["canjear"],
        ) { redeem(reward) }
    }

    if (confirmDelete) {
        Confirm(env, t["confirm_delete"], onDismiss = { confirmDelete = false }) {
            draft?.id?.let(::delete)
        }
    }
}

/** A reward, what it costs and, at its foot, what can be done with it. [fill] takes a grid cell's height. */
@Composable
private fun RewardCard(
    env: Env,
    data: ServerData,
    reward: Reward,
    modifier: Modifier,
    fill: Boolean,
    action: @Composable () -> Unit,
) {
    val t = env.t
    val waiting = if (data.isOwner) 0 else data.requests.count { it.requestedBy == env.myId && it.isFor(reward) }
    val note = listOf(reward.description, if (reward.active) "" else t["inactive"])
        .filter { it.isNotEmpty() }
        .joinToString(" · ")
    // On a phone, the price and what can be done stand beside the words: a shorter card.
    if (!fill) {
        Cd(modifier) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                TitleSmall(reward.title, note)
                if (waiting > 0) Txt(pendingText(env, waiting), font(13, 800, colors.sub))
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip { Pp(reward.cost, it, t.currency) }
                action()
            }
        }
        return
    }
    Column(
        modifier.fillMaxWidth().background(colors.card, RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TitleSmall(reward.title, note, Modifier.weight(1f))
            Chip { Pp(reward.cost, it, t.currency) }
        }
        // Every card of a row is as tall as the tallest: what can be done stays level along their feet.
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).padding(end = 12.dp)) {
                if (waiting > 0) Txt(pendingText(env, waiting), font(13, 800, colors.sub))
            }
            action()
        }
    }
}

@Composable
fun PuppiesTab(env: Env, data: ServerData, banner: @Composable () -> Unit, points: PointsForm) {
    val t = env.t
    val vm = env.vm
    val owner = data.isOwner
    var promoting by remember { mutableStateOf<Member?>(null) }

    @Composable
    fun Invite(modifier: Modifier = Modifier, sm: Boolean = false) =
        Btn(t["invite_someone"], { vm.push(Route.Invite(add = true)) }, modifier, sm = sm)

    val scroll = rememberScrollState()
    if (windowClass().wide) {
        Pane(
            t["puppies_title"],
            subtitle = t["members_sub"],
            width = 880.dp,
            onRefresh = env::refresh,
            banner = banner,
            actions = {
                RefreshButton(env)
                if (owner) Invite(sm = true)
            },
            scroll = scroll,
        ) {
            if (!owner) P(t["owners_only"], small = true)
            // A line each, so that a small group fits on one screen.
            BoxWithConstraints {
                // A name, a balance and two things to do don't fit one narrow line in every language.
                val stacked = maxWidth < 720.dp
                Panel(gap = 0.dp, padding = 0.dp) {
                    data.state.members.forEachIndexed { index, member ->
                        key(member.id) {
                            val divider = index < data.state.members.lastIndex
                            MemberLine(env, data, member, points, stacked, divider) { promoting = member }
                        }
                    }
                }
            }
        }
    } else {
        Screen(tabs = true, onRefresh = env::refresh, banner = banner, scroll = scroll) {
            PageHeading(t["puppies_title"], t["members_sub"])
            if (!owner) P(t["owners_only"], small = true)
            AnimatedItems(data.state.members, { it.id }, gap = 12.dp) { member ->
                Cd {
                    Row(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(member.avatarKey, 48.dp)
                        TitleSmall(member.name, t.role(member.role))
                    }
                    if (member.role == ROLE_PUPPY) {
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip { Pp(counted(member.balance), it, t.currency) }
                            if (owner) Btn(t["promote"], { promoting = member }, ghost = true, sm = true)
                        }
                    }
                }
            }
            if (owner) Invite(Modifier.fillMaxWidth())
        }
    }

    promoting?.let { member ->
        Confirm(env, t("promote_confirm", "name" to member.name), onDismiss = { promoting = null }) {
            vm.request {
                env.graph.engine.act { it.action("members/promote", buildJsonObject { put("user_id", member.id) }) }
                vm.showToast(vm.strings["promoted"])
            }
        }
    }
}

@Composable
private fun MemberLine(
    env: Env,
    data: ServerData,
    member: Member,
    points: PointsForm,
    /** What can be done goes under the name instead of beside it. */
    stacked: Boolean,
    divider: Boolean,
    onPromote: () -> Unit,
) {
    val t = env.t
    val puppy = member.role == ROLE_PUPPY
    val manage = puppy && data.isOwner
    val line = colors.bd

    @Composable
    fun Actions() {
        // Done once, if ever, and not what someone came here for: a link beside the daily button.
        Link(t["promote"], onPromote, padding = 8.dp)
        Btn(t["add_points"], { points.open(member.id) }, sm = true, enabled = data.isActive)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                if (divider) {
                    val y = size.height - 0.5.dp.toPx()
                    val inset = 20.dp.toPx()
                    drawLine(line, Offset(inset, y), Offset(size.width - inset, y), 1.dp.toPx())
                }
            }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(member.avatarKey, 44.dp)
            TitleSmall(member.name, t.role(member.role), Modifier.weight(1f))
            if (puppy) Chip { Pp(counted(member.balance), it, t.currency) }
            if (manage && !stacked) Actions()
        }
        if (manage && stacked) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) { Actions() }
        }
    }
}
