package dev.theaddonn.goodpuppy.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.ROLE_OWNER
import dev.theaddonn.goodpuppy.data.parseServerTime
import dev.theaddonn.goodpuppy.ui.Avatar
import dev.theaddonn.goodpuppy.ui.Btn
import dev.theaddonn.goodpuppy.ui.Direction
import dev.theaddonn.goodpuppy.ui.Dots
import dev.theaddonn.goodpuppy.ui.EmptySlot
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.GpCard
import dev.theaddonn.goodpuppy.ui.H1
import dev.theaddonn.goodpuppy.ui.Link
import dev.theaddonn.goodpuppy.ui.LocalMotion
import dev.theaddonn.goodpuppy.ui.LocalWideForm
import dev.theaddonn.goodpuppy.ui.P
import dev.theaddonn.goodpuppy.ui.PageEffect
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.Screen
import dev.theaddonn.goodpuppy.ui.StepBar
import dev.theaddonn.goodpuppy.ui.Txt
import dev.theaddonn.goodpuppy.ui.colors
import dev.theaddonn.goodpuppy.ui.font
import dev.theaddonn.goodpuppy.ui.pageTransition
import dev.theaddonn.goodpuppy.ui.windowLowerThan
import qrcode.raw.ErrorCorrectionLevel
import qrcode.raw.QRCodeProcessor
import kotlin.math.ceil
import kotlin.time.Clock

/** Whole hours until the invitation lapses; zero or less means it has. */
private fun hoursLeft(expires: String): Int {
    val end = parseServerTime(expires) ?: return 0
    return ceil((end - Clock.System.now()).inWholeMilliseconds / 3_600_000.0).toInt()
}

/** Dark modules, row by row. */
fun qrModules(content: String): List<List<Boolean>> =
    QRCodeProcessor(content, ErrorCorrectionLevel.MEDIUM).encode().map { row -> row.map { it.dark } }

@Composable
private fun QrCode(content: String) {
    val modules = remember(content) { qrModules(content) }
    // Smaller where the buttons under it would otherwise drop out of sight, a wide window's or a phone's.
    // It still scans.
    val side = if (windowLowerThan(860.dp)) 136.dp else 176.dp
    Box(Modifier.background(Color.White, RoundedCornerShape(16.dp)).padding(10.dp)) {
        Canvas(Modifier.size(side)) {
            val quiet = 2
            val cell = size.width / (modules.size + quiet * 2)
            modules.forEachIndexed { y, row ->
                row.forEachIndexed { x, dark ->
                    if (dark) {
                        // Slightly oversized so neighbouring modules leave no seams.
                        drawRect(
                            Color.Black,
                            Offset((x + quiet) * cell, (y + quiet) * cell),
                            Size(
                                cell + 0.5f,
                                cell + 0.5f,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeText(code: String) = Txt(code, font(22, 800, colors.tx).copy(letterSpacing = 3.sp))

@Composable
private fun SmallText(text: String) = Txt(text, font(13, 400, colors.tx).copy(textAlign = TextAlign.Center))

@Composable
fun InviteScreen(env: Env, add: Boolean, fresh: Boolean) {
    val t = env.t
    val vm = env.vm
    val platform = env.graph.platform
    var waiting by rememberSaveable { mutableStateOf(!add && !fresh) }
    var loaded by remember { mutableStateOf(env.data != null) }
    val state = env.data?.state
    val pair = state?.pair

    PageEffect(Unit) {
        try {
            env.graph.engine.sync()
            loaded = true
        } catch (e: ApiException) {
            if (env.data == null) vm.reset(Route.Splash)
        }
    }
    // Live: the moment the partner joins, move on.
    PageEffect(loaded, pair?.id, state?.members?.size, state?.role) {
        if (!loaded || state == null) return@PageEffect
        when {
            state.pair == null -> vm.reset(Route.PairUp)
            add && state.role != ROLE_OWNER -> vm.selectTab("settings")
            !add && state.members.size > 1 -> vm.reset(Route.Main(vm.takeWantedTab()))
        }
    }

    if (pair == null) {
        Screen { P("…", center = true) }
        return
    }

    val raw = pair.inviteCode
    val code = if (raw.isEmpty()) "" else raw.take(4) + "-" + raw.drop(4)
    val link = "https://goodpuppy.app/join?c=$raw"
    val hours = hoursLeft(pair.inviteExpires)
    val expiry = if (hours > 0) t("expires_in", "n" to hours) else t["expired"]

    fun share() {
        if (!platform.share("GoodPuppy", t["share_text"] + " " + link)) {
            platform.copy(link)
            vm.showToast(t["link_copied"])
        }
    }

    fun regenerate() = vm.request { env.graph.engine.act { it.action("pairs/regenerate") } }

    fun useOther() {
        env.graph.signOut()
        vm.reset(Route.Welcome)
    }

    val moving = LocalMotion.current
    val shift = with(LocalDensity.current) { 36.dp.roundToPx() }
    AnimatedContent(
        targetState = waiting,
        transitionSpec = { pageTransition(if (targetState) Direction.FORWARD else Direction.BACK, shift, moving) },
    ) { showWaiting ->
        if (showWaiting) {
            Screen(
                onRefresh = env::refresh,
                bottom = {
                    if (hours > 0) {
                        Btn(t["share"], ::share, Modifier.fillMaxWidth())
                        Btn(t["show_qr"], { waiting = false }, Modifier.fillMaxWidth(), ghost = true)
                    } else {
                        Btn(t["regenerate"], ::regenerate, Modifier.fillMaxWidth())
                    }
                    Link(t["use_other"], ::useOther, Modifier.fillMaxWidth())
                },
            ) {
                // Level with the invitation's heading, which this page swaps places with: on a phone that is
                // below its step dots. A wide window centres it like all under it.
                val wide = LocalWideForm.current
                H1(t["wait_title"], Modifier.padding(top = if (wide) 0.dp else 24.dp), center = wide)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(env.user?.avatarKey, 88.dp)
                    EmptySlot()
                }
                P(t["wait_sub"], center = true)
                GpCard {
                    SmallText(t["your_code"])
                    CodeText(code)
                    SmallText(expiry)
                }
            }
        } else {
            Screen(
                onRefresh = env::refresh,
                bottom = {
                    if (hours > 0) {
                        Btn(t["share"], ::share, Modifier.fillMaxWidth())
                        Btn(t["copy_code"], {
                            platform.copy(raw)
                            vm.showToast(t["copied"])
                        }, Modifier.fillMaxWidth(), ghost = true)
                        if (add) {
                            Link(t["regenerate"], ::regenerate, Modifier.fillMaxWidth())
                        } else {
                            Link(t["i_shared"], { waiting = true }, Modifier.fillMaxWidth())
                        }
                    } else {
                        Btn(t["regenerate"], ::regenerate, Modifier.fillMaxWidth())
                    }
                    if (!add) Link(t["use_other"], ::useOther, Modifier.fillMaxWidth())
                },
            ) {
                val wide = LocalWideForm.current
                if (add) {
                    // Not a step of signing up: only the way back.
                    StepBar(t["back"], vm::back)
                    H1(t["invite_title"])
                } else if (wide) {
                    // The last step has no way back, so its progress shares the heading's line.
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        H1(t["invite_title"], Modifier.weight(1f))
                        Dots(3, 3)
                    }
                } else {
                    // A phone has no room beside the heading.
                    Dots(3, 3)
                    H1(t["invite_title"])
                }
                // An expired code no longer leads anywhere.
                val live = raw.isNotEmpty() && hours > 0
                GpCard {
                    if (live) {
                        QrCode(link)
                        CodeText(code)
                    }
                    SmallText(expiry)
                    if (live) {
                        SelectionContainer {
                            Txt(link, font(12, 400, colors.sub).copy(textAlign = TextAlign.Center))
                        }
                    }
                }
                if (live) P(t["invite_help"])
            }
        }
    }
}
