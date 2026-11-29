package dev.theaddonn.goodpuppy.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import dev.theaddonn.goodpuppy.ui.Confirm
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.Field
import dev.theaddonn.goodpuppy.ui.H1
import dev.theaddonn.goodpuppy.ui.Input
import dev.theaddonn.goodpuppy.ui.P
import dev.theaddonn.goodpuppy.ui.Pp
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.Screen
import dev.theaddonn.goodpuppy.ui.Sheet
import dev.theaddonn.goodpuppy.ui.TitleSmall
import dev.theaddonn.goodpuppy.ui.Txt
import dev.theaddonn.goodpuppy.ui.colors
import dev.theaddonn.goodpuppy.ui.counted
import dev.theaddonn.goodpuppy.ui.font
import dev.theaddonn.goodpuppy.ui.latest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
private fun PageHeading(title: String, sub: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        H1(title)
        P(sub)
    }
}

@Composable
fun LedgerTab(env: Env, data: ServerData, banner: @Composable () -> Unit) {
    val t = env.t
    Screen(tabs = true, onRefresh = env::refresh, banner = banner) {
        PageHeading(t["ledger_title"], t["ledger_sub"])
        if (data.ledger.isEmpty()) P(t["no_moves"]) else LedgerLines(env, data, data.ledger)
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

    Screen(tabs = true, onRefresh = env::refresh, banner = banner) {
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
            AnimatedItems(rewards, { it.id }, gap = 12.dp) { reward ->
                Cd {
                    val note = reward.description + if (reward.active) "" else " · " + t["inactive"]
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        TitleSmall(reward.title, note)
                        val waiting = if (owner) 0 else waiting(reward)
                        if (waiting > 0) Txt(pendingText(env, waiting), font(13, 800, colors.sub))
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip { Pp(reward.cost, it, t.currency) }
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
                }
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

@Composable
fun PuppiesTab(env: Env, data: ServerData, banner: @Composable () -> Unit) {
    val t = env.t
    val vm = env.vm
    val owner = data.isOwner
    var promoting by remember { mutableStateOf<Member?>(null) }

    Screen(tabs = true, onRefresh = env::refresh, banner = banner) {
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
        if (owner) Btn(t["invite_someone"], { vm.push(Route.Invite(add = true)) }, Modifier.fillMaxWidth())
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
