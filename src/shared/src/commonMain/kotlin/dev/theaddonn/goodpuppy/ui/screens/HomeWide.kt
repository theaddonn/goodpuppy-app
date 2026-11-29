package dev.theaddonn.goodpuppy.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.theaddonn.goodpuppy.data.Member
import dev.theaddonn.goodpuppy.data.Part
import dev.theaddonn.goodpuppy.data.ROLE_PUPPY
import dev.theaddonn.goodpuppy.data.Reward
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.ui.Avatar
import dev.theaddonn.goodpuppy.ui.Banner
import dev.theaddonn.goodpuppy.ui.Btn
import dev.theaddonn.goodpuppy.ui.Chip
import dev.theaddonn.goodpuppy.ui.CollapseValue
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.Grid
import dev.theaddonn.goodpuppy.ui.Link
import dev.theaddonn.goodpuppy.ui.P
import dev.theaddonn.goodpuppy.ui.Pane
import dev.theaddonn.goodpuppy.ui.Panel
import dev.theaddonn.goodpuppy.ui.Paw
import dev.theaddonn.goodpuppy.ui.Pp
import dev.theaddonn.goodpuppy.ui.PressFeedback
import dev.theaddonn.goodpuppy.ui.RefreshButton
import dev.theaddonn.goodpuppy.ui.Section
import dev.theaddonn.goodpuppy.ui.TitleSmall
import dev.theaddonn.goodpuppy.ui.Txt
import dev.theaddonn.goodpuppy.ui.WindowClass
import dev.theaddonn.goodpuppy.ui.colors
import dev.theaddonn.goodpuppy.ui.counted
import dev.theaddonn.goodpuppy.ui.font
import dev.theaddonn.goodpuppy.ui.tap
import dev.theaddonn.goodpuppy.ui.windowClass

/** Home in a wide window: what can be done on the left, what has happened on the right. */
@Composable
internal fun HomeWide(
    env: Env,
    data: ServerData,
    banner: @Composable () -> Unit,
    points: PointsForm,
    scroll: ScrollState,
) {
    val t = env.t

    Pane(
        t("hello", "name" to env.user?.name.orEmpty()),
        onRefresh = env::refresh,
        banner = banner,
        // Points are given from the puppy's card, so there is no button for it up here.
        actions = { RefreshButton(env) },
        scroll = scroll,
    ) {
        BoxWithConstraints {
            // A tablet on its side has 696 to give.
            if (maxWidth >= 680.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(Modifier.weight(1.35f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        Doing(env, data, points)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) { Seen(env, data) }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    Doing(env, data, points)
                    Seen(env, data)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Doing(env: Env, data: ServerData, points: PointsForm) {
    val t = env.t
    val state = data.state
    val puppies = state.members.filter { it.role == ROLE_PUPPY }

    if (data.isOwner) {
        // Its space below is its own, so that nothing is left behind when it closes.
        Column {
            CollapseValue(data.requests.ifEmpty { null }) {
                // In a narrow column, answers beside what is asked would crush it.
                BoxWithConstraints {
                    val beside = maxWidth >= 460.dp
                    PendingRequests(env, data, it, Modifier.padding(bottom = 20.dp), beside = beside, gap = 12.dp)
                }
            }
            val unlisted = data.requests.isEmpty() || Part.REQUESTS in data.missing
            CollapseValue(state.pending.takeIf { it > 0 && unlisted }) {
                Column(Modifier.padding(bottom = 20.dp)) { Banner(pendingText(env, it)) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Section(t["puppies_balances"])
                // Narrower than this and the two buttons' words wrap in some languages.
                Grid(puppies, min = 300.dp, key = { it.id }, fill = true) { puppy, modifier ->
                    BalanceCard(env, data, puppy, points, modifier)
                }
            }
        }
    } else {
        Column {
            Column(
                Modifier.fillMaxWidth().background(colors.balbg, RoundedCornerShape(28.dp)).padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                P(t["your_points"], color = colors.baltx)
                Txt(counted(state.balance).toString(), font(64, 800, colors.baltx, 1f))
                CollapseValue(state.pending.takeIf { it > 0 }) { P(pendingText(env, it), color = colors.baltx) }
            }
            CollapseValue(data.requests.ifEmpty { null }) {
                PendingRequests(env, data, it, Modifier.padding(top = 20.dp), gap = 12.dp)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // A gap: a long heading would run into the link.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Section(t["tab_shop"], Modifier.weight(1f))
            Link(t["see_all"], { env.vm.selectTab("shop") }, padding = 0.dp)
        }
        val rewards = data.rewards.filter { it.active }.take(6)
        if (rewards.isEmpty()) {
            P(t["no_rewards"])
        } else {
            Grid(rewards, min = 120.dp, key = { it.id }, fill = true) { reward, modifier ->
                RewardTile(env, reward, modifier)
            }
        }
    }
}

@Composable
private fun ColumnScope.Seen(env: Env, data: ServerData) {
    val t = env.t
    // Starts as what is on the left does, so that the two columns are level: an Owner's with a heading
    // over its cards, a puppy's with the card of their points.
    val recent = data.ledger.take(8)
    val seeAll = @Composable { Link(t["see_all"], { env.vm.selectTab("ledger") }, padding = 0.dp) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (data.isOwner) {
            // A gap: a long heading would run into the link.
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Section(t["last_moves"], Modifier.weight(1f))
                seeAll()
            }
        }
        Panel(title = if (data.isOwner) "" else t["last_moves"], gap = 4.dp, action = { seeAll() }) {
            if (recent.isEmpty()) P(t["no_moves"]) else Column { LedgerLines(env, data, recent, closed = false) }
        }
    }

    // The sidebar already lists them.
    if (windowClass() == WindowClass.EXPANDED) return
    val others = data.state.members.filter { it.id != env.myId }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Section(t[if (data.state.members.size > 2) "group_section" else "partner_section"])
        Panel {
            others.forEach { member ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(member.avatarKey, 40.dp)
                    TitleSmall(member.name, t.role(member.role))
                }
            }
        }
    }
}

/** A puppy's points, with what an Owner can do about them. */
@Composable
internal fun BalanceCard(env: Env, data: ServerData, puppy: Member, points: PointsForm, modifier: Modifier) {
    val t = env.t
    Panel(modifier, gap = 14.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(puppy.avatarKey, 44.dp)
            TitleSmall(puppy.name, t.role(puppy.role), Modifier.weight(1f))
            Row(
                Modifier.semantics(mergeDescendants = true) { contentDescription = "${puppy.balance} ${t.currency}" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(counted(puppy.balance).toString(), font(34, 800, colors.tx, 1.1f))
                Spacer(Modifier.width(8.dp))
                Paw(22.dp, colors.sub)
            }
        }
        // No wider than their words: a puppy's buttons mustn't outweigh the answer someone is waiting for.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            Btn(
                "− " + t["subtract"],
                { points.open(puppy.id, -1) },
                ghost = true,
                sm = true,
                enabled = data.isActive,
            )
            Btn("+ " + t["add"], { points.open(puppy.id, 1) }, sm = true, enabled = data.isActive)
        }
    }
}

/** A reward as a glimpse of the shop, which is where it leads. */
@Composable
private fun RewardTile(env: Env, reward: Reward, modifier: Modifier) {
    Column(
        modifier
            .tap(feedback = PressFeedback.Card) { env.vm.selectTab("shop") }
            .background(colors.card, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Txt(reward.title, font(16, 700, colors.tx))
        Spacer(Modifier.height(12.dp))
        Chip { Pp(reward.cost, it, env.t.currency) }
    }
}
