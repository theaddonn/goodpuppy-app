package dev.theaddonn.goodpuppy.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.theaddonn.goodpuppy.data.Member
import dev.theaddonn.goodpuppy.data.ROLE_PUPPY
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.ui.AVATAR_PAW
import dev.theaddonn.goodpuppy.ui.Avatar
import dev.theaddonn.goodpuppy.ui.Badge
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.Icon
import dev.theaddonn.goodpuppy.ui.IconButton
import dev.theaddonn.goodpuppy.ui.LocalDesktop
import dev.theaddonn.goodpuppy.ui.Paw
import dev.theaddonn.goodpuppy.ui.Pp
import dev.theaddonn.goodpuppy.ui.PressFeedback
import dev.theaddonn.goodpuppy.ui.RAIL
import dev.theaddonn.goodpuppy.ui.SIDEBAR
import dev.theaddonn.goodpuppy.ui.Scrollbar
import dev.theaddonn.goodpuppy.ui.Tab
import dev.theaddonn.goodpuppy.ui.TabIcon
import dev.theaddonn.goodpuppy.ui.TabItem
import dev.theaddonn.goodpuppy.ui.TitleSmall
import dev.theaddonn.goodpuppy.ui.Tooltip
import dev.theaddonn.goodpuppy.ui.Txt
import dev.theaddonn.goodpuppy.ui.avatarDisc
import dev.theaddonn.goodpuppy.ui.colors
import dev.theaddonn.goodpuppy.ui.counted
import dev.theaddonn.goodpuppy.ui.font
import dev.theaddonn.goodpuppy.ui.headerHeight
import dev.theaddonn.goodpuppy.ui.pawLanding
import dev.theaddonn.goodpuppy.ui.ruledBelow
import dev.theaddonn.goodpuppy.ui.shortWindow
import dev.theaddonn.goodpuppy.ui.statusTop
import dev.theaddonn.goodpuppy.ui.tap

private const val SETTINGS = "settings"

/** The paw's share of the app's mark. */
private const val MARK_PAW = 0.6f

/** The card-coloured column down the left, as far as it reaches under a phone's notch and bars. */
@Composable
private fun Modifier.side(): Modifier {
    val c = colors
    return background(c.card)
        // Over what is in the column, so that a highlighted box at its foot doesn't paint the border out.
        .drawWithContent {
            drawContent()
            val x = size.width - 0.5.dp.toPx()
            drawLine(c.bd, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        }
        .windowInsetsPadding(
            WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                .only(WindowInsetsSides.Left + WindowInsetsSides.Bottom),
        )
        .padding(top = statusTop())
}

@Composable
private fun Mark(size: Int, modifier: Modifier = Modifier) {
    Box(modifier.size(size.dp).background(colors.pk, CircleShape), contentAlignment = Alignment.Center) {
        Paw((size * MARK_PAW).dp)
    }
}

/** How a desktop's keys are written. */
internal fun Env.keys(key: String) = (if (graph.platform.name == "macOS") "⌘" else t["key_ctrl"] + "+") + key

/**
 * The tabs, the group's members and who is signed in, as a computer's apps keep them: always there, to the
 * left of the page.
 */
@Composable
internal fun Sidebar(
    env: Env,
    data: ServerData,
    tabs: List<Tab>,
    current: String,
    filter: MutableState<LedgerFilter>,
    points: PointsForm,
) {
    val t = env.t
    val others = data.state.members.filter { it.id != env.myId }
    // The settings are not a row among the pages but the gear beside one's own name.
    val (settings, pages) = tabs.partition { it.id == SETTINGS }
    // The width after the insets: a notch adds to the column rather than eating into it.
    Column(Modifier.fillMaxHeight().side().width(SIDEBAR)) {
        Row(
            Modifier.fillMaxWidth().height(headerHeight()).ruledBelow().padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Mark(40)
            TitleSmall("GoodPuppy", t.currency, size = 18, weight = 800)
        }
        val scroll = rememberScrollState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(scroll).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                pages.forEachIndexed { index, tab ->
                    key(tab.id) {
                        NavRow(tab, tab.id == current, env.keys((index + 1).toString())) { env.vm.selectTab(tab.id) }
                    }
                }
                Txt(
                    t[if (data.state.members.size > 2) "group_section" else "partner_section"],
                    font(13, 800, colors.sub),
                    Modifier.padding(start = 12.dp, top = 20.dp, bottom = 6.dp),
                )
                others.forEach { member ->
                    key(member.id) {
                        MemberRow(env, data, member, points) {
                            filter.value = LedgerFilter(puppy = member.id)
                            env.vm.selectTab("ledger")
                        }
                    }
                }
            }
            Scrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(2.dp))
        }
        settings.forEach { Me(env, data, it, on = current == SETTINGS) }
    }
}

@Composable
private fun NavRow(tab: Tab, on: Boolean, hint: String, onClick: () -> Unit) {
    val c = colors
    val tint = if (on) c.ghost else c.tx
    val back = if (on) c.chip else c.card
    val pointer = remember { MutableInteractionSource() }
    val hovered by pointer.collectIsHoveredAsState()
    val desktop = LocalDesktop.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .hoverable(pointer)
            .tap(role = Role.Tab, feedback = PressFeedback.Row, onClick = onClick)
            .background(back, RoundedCornerShape(12.dp))
            .semantics { selected = on }
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabIcon(tab.id, filled = on, tint = tint, behind = back)
        Txt(tab.label, font(15, if (on) 800 else 700, tint), Modifier.weight(1f), maxLines = 1)
        if (tab.badge > 0) {
            Badge(tab.badge)
        } else if (desktop && hovered) {
            Txt(hint, font(12, 700, c.ph), maxLines = 1)
        }
    }
}

/** A puppy leads to their part of the ledger, and an Owner can give them points from here. */
@Composable
private fun MemberRow(env: Env, data: ServerData, member: Member, points: PointsForm, onClick: () -> Unit) {
    val t = env.t
    val puppy = member.role == ROLE_PUPPY
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (puppy) Modifier.tap(feedback = PressFeedback.Row, onClick = onClick) else Modifier)
            .padding(start = 10.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(member.avatarKey, 32.dp)
        Column(Modifier.weight(1f)) {
            Txt(member.name, font(14, 800, colors.tx), maxLines = 1)
            if (puppy) {
                Pp(counted(member.balance), font(12, 600, colors.sub), t.currency)
            } else {
                Txt(t.role(member.role), font(12, 600, colors.sub), maxLines = 1)
            }
        }
        if (puppy && data.isOwner) {
            IconButton(
                Icon.PLUS_MINUS,
                t["add_points"],
                { points.open(member.id) },
                tint = colors.ghost,
                size = 36.dp,
                enabled = data.isActive,
            )
        }
    }
}

/** Who is signed in here, at the foot of the sidebar, with the gear of the settings at its end. */
@Composable
private fun Me(env: Env, data: ServerData, settings: Tab, on: Boolean) {
    val c = colors
    val line = c.bd
    val back = if (on) c.chip else c.card
    val name = env.user?.name.orEmpty()
    Box(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val y = 0.5.dp.toPx()
                drawLine(line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            .padding(12.dp),
    ) {
        // Its key is a tooltip: written into the box, it would push a long name onto a second line.
        Tooltip("${settings.label} (${env.keys(",")})") {
            // Marked like the rows above it when the settings are open.
            Row(
                Modifier
                    .fillMaxWidth()
                    .tap(role = Role.Tab, feedback = PressFeedback.Row) { env.vm.selectTab(SETTINGS) }
                    .background(back, RoundedCornerShape(12.dp))
                    .semantics {
                        selected = on
                        contentDescription = "$name, ${settings.label}"
                    }
                    .padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // As on a phone, the launch animation's paw comes to rest in one's own avatar.
                val landing = Modifier.pawLanding(avatarDisc(env.user?.avatarKey), AVATAR_PAW)
                Avatar(env.user?.avatarKey, 40.dp, landing)
                Column(Modifier.weight(1f)) {
                    Txt(name, font(15, 700, c.tx), maxLines = 1)
                    data.state.role?.let { Txt(env.t.role(it), font(13, 600, c.sub), maxLines = 1) }
                }
                TabIcon(SETTINGS, filled = on, tint = if (on) c.ghost else c.tx, behind = back)
            }
        }
    }
}

/** The bottom bar stood on end, for a window with no room for a [Sidebar]. The settings are at its foot. */
@Composable
internal fun NavRail(env: Env, tabs: List<Tab>, current: String) {
    val (settings, pages) = tabs.partition { it.id == SETTINGS }

    @Composable
    fun Item(tab: Tab) =
        TabItem(tab, tab.id == current, env.vm::selectTab, Modifier.fillMaxWidth().padding(horizontal = 6.dp))

    Column(
        Modifier.fillMaxHeight().side().width(RAIL),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val scroll = rememberScrollState()
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // On a phone on its side there is no room for the paw as well as the tabs.
            if (!shortWindow()) {
                // Nobody's avatar is on a rail, so the launch animation ends here.
                Mark(40, Modifier.pawLanding(colors.pk, MARK_PAW))
                Spacer(Modifier.height(4.dp))
            }
            pages.forEach { tab -> key(tab.id) { Item(tab) } }
        }
        Column(Modifier.padding(bottom = 10.dp)) { settings.forEach { Item(it) } }
    }
}
