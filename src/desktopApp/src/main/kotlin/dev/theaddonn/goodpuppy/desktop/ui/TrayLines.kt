package dev.theaddonn.goodpuppy.desktop.ui

import dev.theaddonn.goodpuppy.data.ROLE_PUPPY
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.i18n.amount

/**
 * What the tray's menu and tooltip say about the points: a puppy's own, or for an owner a line for
 * each puppy. Nothing without a group.
 */
fun trayLines(data: ServerData?, t: Strings): List<String> {
    val state = data?.state?.takeIf { it.pair != null } ?: return emptyList()
    if (state.role == ROLE_PUPPY) return listOf(t.amount(state.balance))
    return state.members.filter { it.role == ROLE_PUPPY }.map { "${it.name}: ${t.amount(it.balance)}" }
}
