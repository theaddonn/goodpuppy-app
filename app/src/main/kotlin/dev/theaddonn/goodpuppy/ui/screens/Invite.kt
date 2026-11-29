package dev.theaddonn.goodpuppy.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.ROLE_OWNER
import dev.theaddonn.goodpuppy.ui.Avatar
import dev.theaddonn.goodpuppy.ui.Btn
import dev.theaddonn.goodpuppy.ui.Dots
import dev.theaddonn.goodpuppy.ui.EmptySlot
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.GpCard
import dev.theaddonn.goodpuppy.ui.H1
import dev.theaddonn.goodpuppy.ui.Link
import dev.theaddonn.goodpuppy.ui.P
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.Screen
import dev.theaddonn.goodpuppy.ui.Txt
import dev.theaddonn.goodpuppy.ui.colors
import dev.theaddonn.goodpuppy.ui.font
import java.time.Instant
import kotlin.math.ceil

/** Whole hours until the invitation lapses; zero or less means it has. */
private fun hoursLeft(expires: String): Int = runCatching {
    ceil((Instant.parse(expires.replace(' ', 'T')).toEpochMilli() - System.currentTimeMillis()) / 3_600_000.0).toInt()
}.getOrDefault(0)

@Composable
private fun QrCode(content: String) {
    val matrix = remember(content) {
        Encoder.encode(content, ErrorCorrectionLevel.M, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")).matrix
    }
    Box(Modifier.background(Color.White, RoundedCornerShape(16.dp)).padding(10.dp)) {
        Canvas(Modifier.size(176.dp)) {
            val quiet = 2
            val cell = size.width / (matrix.width + quiet * 2)
            for (y in 0 until matrix.height) {
                for (x in 0 until matrix.width) {
                    if (matrix.get(x, y).toInt() == 1) {
                        // Slightly oversized so neighbouring modules leave no seams.
                        drawRect(Color.Black, Offset((x + quiet) * cell, (y + quiet) * cell), Size(cell + 0.5f, cell + 0.5f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeText(code: String) =
    Txt(code, font(22, 800, colors.tx).copy(letterSpacing = 3.sp))

@Composable
private fun SmallText(text: String) = Txt(text, font(13, 400, colors.tx).copy(textAlign = TextAlign.Center))

private fun Context.copy(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("GoodPuppy", text))
}

@Composable
fun InviteScreen(env: Env, add: Boolean, fresh: Boolean) {
    val t = env.t
    val vm = env.vm
    val context = LocalContext.current
    var waiting by rememberSaveable { mutableStateOf(!add && !fresh) }
    var loaded by remember { mutableStateOf(env.data != null) }
    val state = env.data?.state
    val pair = state?.pair

    LaunchedEffect(Unit) {
        try {
            env.graph.engine.sync()
            loaded = true
        } catch (e: ApiException) {
            if (env.data == null) vm.reset(Route.Splash)
        }
    }
    // Live: the moment the partner joins, move on.
    LaunchedEffect(loaded, pair?.id, state?.members?.size, state?.role) {
        if (!loaded || state == null) return@LaunchedEffect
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
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "GoodPuppy")
            .putExtra(Intent.EXTRA_TEXT, t["share_text"] + " " + link)
        runCatching { context.startActivity(Intent.createChooser(send, null)) }
            .onFailure {
                context.copy(link)
                vm.showToast(t["link_copied"])
            }
    }

    fun regenerate() = vm.request { env.graph.engine.act { it.action("pairs/regenerate") } }

    fun useOther() {
        env.graph.signOut()
        vm.reset(Route.Welcome)
    }

    if (waiting) {
        Screen(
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
            H1(t["wait_title"], Modifier.padding(top = 24.dp))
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
            bottom = {
                if (hours > 0) {
                    Btn(t["share"], ::share, Modifier.fillMaxWidth())
                    Btn(t["copy_code"], {
                        context.copy(raw)
                        vm.showToast(t["copied"])
                    }, Modifier.fillMaxWidth(), ghost = true)
                    if (add) {
                        Link(t["regenerate"], ::regenerate, Modifier.fillMaxWidth())
                        Link(t["back"], { vm.back() }, Modifier.fillMaxWidth())
                    } else {
                        Link(t["i_shared"], { waiting = true }, Modifier.fillMaxWidth())
                    }
                } else {
                    Btn(t["regenerate"], ::regenerate, Modifier.fillMaxWidth())
                }
                if (!add) Link(t["use_other"], ::useOther, Modifier.fillMaxWidth())
            },
        ) {
            Dots(3, 3)
            H1(t["invite_title"])
            GpCard {
                if (raw.isNotEmpty()) QrCode(link)
                CodeText(code)
                SmallText(expiry)
                SelectionContainer {
                    Txt(link, font(12, 400, colors.sub).copy(textAlign = TextAlign.Center))
                }
            }
            P(t["invite_help"])
        }
    }
}
