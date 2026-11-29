package dev.theaddonn.goodpuppy

import androidx.compose.ui.unit.dp
import dev.theaddonn.goodpuppy.data.LedgerEntry
import dev.theaddonn.goodpuppy.ui.WindowClass
import dev.theaddonn.goodpuppy.ui.screens.LedgerFilter
import dev.theaddonn.goodpuppy.ui.screens.LedgerKind
import dev.theaddonn.goodpuppy.ui.screens.clockTime
import dev.theaddonn.goodpuppy.ui.screens.filterLedger
import dev.theaddonn.goodpuppy.ui.screens.mainTabs
import dev.theaddonn.goodpuppy.ui.screens.runs
import dev.theaddonn.goodpuppy.ui.windowClassFor
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class LayoutTest {
    @Test
    fun `the window's width picks the navigation`() {
        assertEquals(WindowClass.COMPACT, windowClassFor(360.dp))
        assertEquals(WindowClass.COMPACT, windowClassFor(599.dp))
        assertEquals(WindowClass.MEDIUM, windowClassFor(600.dp))
        assertEquals(WindowClass.MEDIUM, windowClassFor(959.dp))
        assertEquals(WindowClass.EXPANDED, windowClassFor(960.dp))
    }

    @Test
    fun `a group has a tab for its puppies`() {
        assertEquals(listOf("home", "ledger", "shop", "settings"), mainTabs(2))
        assertEquals(listOf("home", "ledger", "shop", "puppies", "settings"), mainTabs(3))
    }

    private val entries = listOf(
        LedgerEntry("1", "manual", "Did the dishes", 5, "2026-11-29 09:00:00.000Z", "a"),
        LedgerEntry("2", "manual", "Late again", -2, "2026-11-29 08:00:00.000Z", "b"),
        LedgerEntry("3", "redeem", "Canje: Movie night", -10, "2026-11-28 20:00:00.000Z", "a"),
    )

    private fun found(filter: LedgerFilter): List<String> =
        filterLedger(entries, filter, { it.reason }) { if (it == "a") "Luna" else "Max" }.map { it.id }

    @Test
    fun `the ledger is narrowed by kind and puppy and words`() {
        assertEquals(listOf("1", "2", "3"), found(LedgerFilter()))
        assertEquals(listOf("1"), found(LedgerFilter(LedgerKind.ADDED)))
        assertEquals(listOf("2"), found(LedgerFilter(LedgerKind.REMOVED)))
        assertEquals(listOf("3"), found(LedgerFilter(LedgerKind.REDEEMED)))
        assertEquals(listOf("1", "3"), found(LedgerFilter(puppy = "a")))
        assertEquals(listOf("1"), found(LedgerFilter(query = "  DISHES ")))
        assertEquals(listOf("3"), found(LedgerFilter(query = "luna movie")))
        assertEquals(emptyList(), found(LedgerFilter(LedgerKind.ADDED, query = "late")))
    }

    @Test
    fun `neighbours from one day are kept together`() {
        assertEquals(
            listOf("29" to listOf("1", "2"), "28" to listOf("3")),
            runs(entries) { it.created.substring(8, 10) }.map { (day, of) -> day to of.map { it.id } },
        )
        assertEquals(emptyList(), runs(emptyList<String>()) { it })
    }

    @Test
    fun `entries carry the time on the clock here`() {
        assertEquals("09:00", clockTime("2026-11-29 09:00:00.000Z", TimeZone.UTC))
        assertEquals("11:05", clockTime("2026-11-29 09:05:00.000Z", TimeZone.of("UTC+02:00")))
        assertEquals("", clockTime("soon", TimeZone.UTC))
    }
}
