package dev.theaddonn.goodpuppy.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.theaddonn.goodpuppy.data.ROLE_PUPPY
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.notify.Event
import dev.theaddonn.goodpuppy.ui.Btn
import dev.theaddonn.goodpuppy.ui.Choice
import dev.theaddonn.goodpuppy.ui.Env
import dev.theaddonn.goodpuppy.ui.Field
import dev.theaddonn.goodpuppy.ui.Input
import dev.theaddonn.goodpuppy.ui.P
import dev.theaddonn.goodpuppy.ui.Select
import dev.theaddonn.goodpuppy.ui.Sheet
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What an Owner is giving or taking. One for all the places that can open it, and kept between them. */
class PointsForm(
    open: Boolean = false,
    target: String = "",
    sign: Int = 1,
    amount: String = "",
    reason: String = "",
    saved: Boolean = false,
) {
    var open by mutableStateOf(open)
    var target by mutableStateOf(target)
    var sign by mutableIntStateOf(sign)
    var amount by mutableStateOf(amount)
    var reason by mutableStateOf(reason)

    // Emptied when next opened, not when saved: the sheet is still showing them as it slides away.
    var saved by mutableStateOf(saved)
    var busy by mutableStateOf(false)

    /** Opens for [puppy], set to adding or removing if [give] says which. */
    fun open(puppy: String, give: Int? = null) {
        target = puppy
        if (saved) {
            amount = ""
            reason = ""
            sign = 1
            saved = false
            busy = false
        }
        if (give != null) sign = give
        open = true
    }

    companion object {
        val Saver = listSaver<PointsForm, Any>(
            save = { listOf(it.open, it.target, it.sign, it.amount, it.reason, it.saved) },
            restore = {
                PointsForm(
                    it[0] as Boolean,
                    it[1] as String,
                    it[2] as Int,
                    it[3] as String,
                    it[4] as String,
                    it[5] as Boolean,
                )
            },
        )
    }
}

@Composable
fun rememberPointsForm(): PointsForm = rememberSaveable(saver = PointsForm.Saver) { PointsForm() }

/** The puppy points can be given to without being asked which: the one last chosen, or the first. */
fun PointsForm.likely(data: ServerData): String? {
    val puppies = data.state.members.filter { it.role == ROLE_PUPPY }
    return puppies.firstOrNull { it.id == target }?.id ?: puppies.firstOrNull()?.id
}

@Composable
fun PointsSheet(env: Env, data: ServerData, form: PointsForm) {
    val t = env.t
    val vm = env.vm
    val puppies = data.state.members.filter { it.role == ROLE_PUPPY }

    fun save() {
        val n = wholeAmount(form.amount)
        if (form.busy || form.amount.isBlank() || form.reason.isBlank()) return
        if (n == null) return vm.showToast(vm.strings["err_number"])
        form.busy = true
        val delta = form.sign * n
        val puppy = form.target
        val why = form.reason
        vm.request(onError = {
            vm.showToast(vm.strings.serverError(it.status, it.serverMessage))
            form.busy = false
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
            form.open = false
            form.saved = true
        }
    }

    Sheet(form.open, t["points_title"], { form.open = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (puppies.size > 1) {
                Field(t["for_puppy"]) {
                    Select(puppies.map { it.id to it.name }, form.target) { form.target = it }
                }
            } else {
                P(puppies.firstOrNull { it.id == form.target }?.name ?: "—")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Choice("+ " + t["add"], form.sign == 1, { form.sign = 1 }, Modifier.weight(1f))
                Choice("− " + t["subtract"], form.sign == -1, { form.sign = -1 }, Modifier.weight(1f))
            }
            Field(t["amount"]) {
                Input(
                    form.amount,
                    { form.amount = it },
                    maxLength = 16,
                    keyboard = KeyboardType.Number,
                    imeAction = ImeAction.Next,
                    label = t["amount"],
                    autoFocus = true,
                )
            }
            Field(t["reason"]) {
                Input(
                    form.reason,
                    { form.reason = it },
                    placeholder = t["reason_ph"],
                    maxLength = 200,
                    imeAction = ImeAction.Done,
                    onImeAction = ::save,
                    label = t["reason"],
                )
            }
            val filled = form.amount.isNotBlank() && form.reason.isNotBlank()
            Btn(t["save"], ::save, Modifier.fillMaxWidth(), enabled = !form.busy && filled)
        }
    }
}
