package dev.theaddonn.goodpuppy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

/** Stands in for the browser's confirm() dialog, in the app's own colors. */
@Composable
fun Confirm(
    env: Env,
    message: String,
    onDismiss: () -> Unit,
    /** What the button that goes ahead says. */
    confirm: String = env.t["ok"],
    onConfirm: () -> Unit,
) {
    DisposableEffect(env.vm) {
        env.vm.modals++
        onDispose { env.vm.modals-- }
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .trackPointer()
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .popIn(0.92f)
                .background(colors.bg, RoundedCornerShape(24.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Txt(message, font(16, 700, colors.tx, 1.45f))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            ) {
                Btn(env.t["cancel"], onDismiss, ghost = true, sm = true)
                Btn(confirm, {
                    onDismiss()
                    onConfirm()
                }, sm = true)
            }
        }
    }
}
