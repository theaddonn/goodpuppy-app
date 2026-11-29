package dev.theaddonn.goodpuppy.desktop.ui

import dev.theaddonn.goodpuppy.data.ROLE_PUPPY
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.i18n.amount

/** What the tray says about the points. */
data class TrayFace(
    /** The number the icon shows; null for the paw. */
    val points: Int? = null,
    /** The same in words, for the menu and the tooltip. */
    val lines: List<String> = emptyList(),
)

/**
 * A puppy sees their own points. An owner sees their puppy's; with several puppies no one number
 * would be right, so the icon stays a paw and the words list them all.
 */
fun trayFace(data: ServerData?, t: Strings): TrayFace {
    val state = data?.state?.takeIf { it.pair != null } ?: return TrayFace()
    if (state.role == ROLE_PUPPY) return TrayFace(state.balance, listOf(t.amount(state.balance)))
    val puppies = state.members.filter { it.role == ROLE_PUPPY }
    return TrayFace(puppies.singleOrNull()?.balance, puppies.map { "${it.name}: ${t.amount(it.balance)}" })
}
