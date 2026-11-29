package dev.theaddonn.goodpuppy

import dev.theaddonn.goodpuppy.data.GpState
import dev.theaddonn.goodpuppy.data.LedgerEntry
import dev.theaddonn.goodpuppy.data.Member
import dev.theaddonn.goodpuppy.data.Pair
import dev.theaddonn.goodpuppy.data.Part
import dev.theaddonn.goodpuppy.data.Redemption
import dev.theaddonn.goodpuppy.data.Reward
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.i18n.Language
import dev.theaddonn.goodpuppy.i18n.Strings
import dev.theaddonn.goodpuppy.notify.Event
import dev.theaddonn.goodpuppy.notify.diff
import dev.theaddonn.goodpuppy.notify.outcome
import dev.theaddonn.goodpuppy.notify.snapshotOf
import dev.theaddonn.goodpuppy.notify.withoutEchoes
import dev.theaddonn.goodpuppy.ui.screens.wholeAmount
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiffTest {
    private val alex = Member("alex", "Alex", role = "owner")
    private val luna = Member("luna", "Luna", role = "puppy")
    private val milo = Member("milo", "Milo", role = "puppy")

    private fun data(
        role: String,
        status: String = "active",
        members: List<Member> = listOf(alex, luna),
        ledger: List<LedgerEntry> = emptyList(),
        rewards: List<Reward> = emptyList(),
        requests: List<Redemption> = emptyList(),
    ) = ServerData(GpState(Pair("pair", status), role, members = members), ledger, rewards, requests)

    private fun entry(
        id: String,
        amount: Int,
        puppy: String = "luna",
        type: String = "manual",
        at: String = "2026-01-02",
    ) = LedgerEntry(id, type, "why", amount, at, puppy)

    private fun request(id: String, cost: Int = 20) = Redemption(id, "requested", "luna", "luna", "Walk", cost)

    private fun changes(user: String, before: ServerData, after: ServerData): List<Event> =
        diff(snapshotOf(null, user, before), user, after)

    @Test
    fun `first sync and account switch are silent`() {
        val now = data("puppy", ledger = listOf(entry("a", 5)))
        assertTrue(diff(null, "luna", now).isEmpty())
        assertTrue(diff(snapshotOf(null, "someone-else", data("puppy")), "luna", now).isEmpty())
    }

    @Test
    fun `nothing changed means nothing to report`() {
        val same = data("owner", ledger = listOf(entry("a", 5)), requests = listOf(request("r")))
        assertTrue(changes("alex", same, same).isEmpty())
    }

    @Test
    fun `a puppy hears about their own points only oldest first`() {
        val after = data(
            "puppy",
            ledger = listOf(entry("c", 3, at = "2026-01-04"), entry("x", 9, "milo"), entry("b", 2, at = "2026-01-03")),
        )
        val events = changes("luna", data("puppy"), after)
        assertEquals(listOf("b", "c"), events.map { (it as Event.Points).entry.id })
    }

    @Test
    fun `an old entry sliding back into the window is not news`() {
        val before = data("puppy", ledger = listOf(entry("new", 1, at = "2026-01-05")))
        val after =
            data("puppy", ledger = listOf(entry("new", 1, at = "2026-01-05"), entry("old", 1, at = "2026-01-01")))
        assertTrue(changes("luna", before, after).isEmpty())
    }

    @Test
    fun `an owner hears about a new request a puppy does not`() {
        val after = data("owner", requests = listOf(request("r")))
        assertEquals(listOf(Event.Requested(request("r"), "Luna")), changes("alex", data("owner"), after))
        assertTrue(changes("luna", data("puppy"), data("puppy", requests = listOf(request("r")))).isEmpty())
    }

    @Test
    fun `a request that disappears is closed`() {
        val events = changes("luna", data("puppy", requests = listOf(request("r"))), data("puppy"))
        assertEquals(listOf(Event.RequestClosed(request("r"))), events)
    }

    @Test
    fun `a reward is announced once even after being hidden and shown again`() {
        val shown = data("puppy", rewards = listOf(Reward("w", "Walk", cost = 5)))
        val hidden = data("puppy", rewards = listOf(Reward("w", "Walk", cost = 5, active = false)))
        val first = snapshotOf(null, "luna", data("puppy"))
        assertEquals(1, diff(first, "luna", shown).size)
        val second = snapshotOf(first, "luna", shown)
        val third = snapshotOf(second, "luna", hidden)
        assertTrue(diff(third, "luna", shown).isEmpty())
    }

    @Test
    fun `members roles pausing and removal`() {
        val joined = changes("alex", data("owner"), data("owner", members = listOf(alex, luna, milo)))
        assertEquals(listOf(Event.Joined(milo)), joined)
        assertEquals(listOf(Event.Left(luna)), changes("alex", data("owner"), data("owner", members = listOf(alex))))
        assertEquals(listOf(Event.RoleChanged("owner")), changes("luna", data("puppy"), data("owner")))
        assertEquals(
            listOf(Event.PausedChanged(true)),
            changes("luna", data("puppy"), data("puppy", status = "paused")),
        )
        assertEquals(listOf(Event.RemovedFromGroup), changes("luna", data("puppy"), ServerData(GpState())))
    }

    @Test
    fun `an approval replaces its ledger entry`() {
        val approved = Event.Resolved(request("r"), "approved", "Luna", mine = true)
        val booked = Event.Points(entry("l", -20, type = "redemption"), "Luna", forMe = true)
        val manual = Event.Points(entry("m", -20), "Luna", forMe = true)
        assertEquals(listOf(approved, manual), withoutEchoes(listOf(approved, booked, manual)))
    }

    @Test
    fun `a rejected request does not swallow an unrelated redemption entry`() {
        val rejected = Event.Resolved(request("r"), "rejected", "Luna", mine = true)
        val booked = Event.Points(entry("l", -20, type = "redemption"), "Luna", forMe = true)
        assertEquals(listOf(rejected, booked), withoutEchoes(listOf(rejected, booked)))
    }

    @Test
    fun `a ledger entry that names its redemption is matched by that`() {
        val approved = Event.Resolved(request("r"), "approved", "Luna", mine = true)
        val other = Event.Points(entry("x", -20, type = "redemption").copy(redemption = "q"), "Luna", forMe = true)
        val own = Event.Points(entry("l", -20, type = "redemption").copy(redemption = "r"), "Luna", forMe = true)
        assertEquals(listOf(approved, other), withoutEchoes(listOf(approved, other, own)))
    }

    @Test
    fun `custom names fill the placeholders`() {
        val t = Strings("en", Pair("p", currency = "Stars", puppyLabel = "Kitten"))
        assertEquals("You don't have enough Stars.", t["err_funds"])
        assertEquals("Only a Kitten can request redemptions.", t["err_pup_only"])
        assertEquals("Kitten", t.role("puppy", plural = true))
        // A name that looks like a placeholder stays as typed.
        assertEquals("Hi, {pp}", t("hello", "name" to "{pp}"))
    }

    @Test
    fun `server errors are localized`() {
        val t = Strings("en")
        assertEquals("Wrong password.", t.serverError(400, "Contraseña incorrecta."))
        assertEquals("No connection. Check your internet.", t.serverError(0, ""))
        assertEquals("Value must be unique.", t.serverError(400, "Value must be unique."))
    }

    @Test
    fun `both languages have the same keys`() {
        // A key missing from one language would silently fall back to another, and a misspelt
        // placeholder would show up as it is written.
        val placeholders = { text: String -> Strings.PLACEHOLDER.findAll(text).map { it.value }.toSet() }
        for (language in Language.entries) {
            assertEquals(Strings.EN.keys, language.strings.keys, language.code)
            for ((key, text) in language.strings) {
                // Polish and Russian get around plural forms by naming the group instead of each puppy.
                if (key == "puppies_balances") continue
                assertEquals(placeholders(Strings.EN.getValue(key)), placeholders(text), "${language.code} $key")
            }
        }
    }

    @Test
    fun `a list that failed to load neither reports nor forgets anything`() {
        val full = data("owner", ledger = listOf(entry("a", 5)), requests = listOf(request("r")))
        val baseline = snapshotOf(null, "alex", full)
        val broken = data("owner").copy(missing = setOf(Part.LEDGER, Part.REQUESTS))
        assertTrue(diff(baseline, "alex", broken).isEmpty())
        // Once it loads again, only what is really new gets announced.
        assertTrue(diff(snapshotOf(baseline, "alex", broken), "alex", full).isEmpty())
    }

    @Test
    fun `a list that has never loaded is not news when it first does`() {
        val broken = data("owner").copy(missing = setOf(Part.LEDGER, Part.REQUESTS))
        val baseline = snapshotOf(null, "alex", broken)
        val loaded = data("owner", ledger = listOf(entry("a", 5)), requests = listOf(request("r")))
        assertTrue(diff(baseline, "alex", loaded).isEmpty())
    }

    @Test
    fun `a request whose outcome couldn t be looked up is retried`() {
        val baseline = snapshotOf(null, "luna", data("puppy", requests = listOf(request("r"))))
        val next = snapshotOf(baseline, "luna", data("puppy"), stillOpen = listOf(request("r")))
        assertEquals(listOf(Event.RequestClosed(request("r"))), diff(next, "luna", data("puppy")))
    }

    @Test
    fun `outcome names tolerate variants`() {
        assertEquals("cancelled", outcome("canceled"))
        assertEquals("approved", outcome("Approved"))
        assertEquals("redeem", outcome("something_new"))
    }

    @Test
    fun `amounts are taken as typed or not at all`() {
        assertEquals(25, wholeAmount(" 25 "))
        listOf("2.5", "2,5", "-5", "0", "1.000", "12345678", "").forEach { assertNull(wholeAmount(it), it) }
    }
}
