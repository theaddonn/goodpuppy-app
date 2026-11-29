package dev.theaddonn.goodpuppy

import androidx.lifecycle.SavedStateHandle
import dev.theaddonn.goodpuppy.ui.AppViewModel
import dev.theaddonn.goodpuppy.ui.Direction
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.Slot
import dev.theaddonn.goodpuppy.ui.keepDeparted
import kotlin.test.Test
import kotlin.test.assertEquals

class MotionTest {
    /** What a list draws, as letters; a departed entry is in brackets. */
    private fun drawn(slots: List<Slot<String>>) =
        slots.joinToString("") { if (it.present) it.item else "(${it.item})" }

    private fun after(vararg lists: String): String {
        var slots = emptyList<Slot<String>>()
        lists.forEach { list -> slots = keepDeparted(slots, list.map { it.toString() }) { it } }
        return drawn(slots)
    }

    @Test
    fun `a removed entry closes where it was`() {
        assertEquals("a(b)c", after("abc", "ac"))
        assertEquals("(a)bc", after("abc", "bc"))
        assertEquals("ab(c)", after("abc", "ab"))
        assertEquals("(a)(b)", after("ab", ""))
    }

    @Test
    fun `entries that are still closing stay put while others change`() {
        assertEquals("(a)(b)c", after("abc", "bc", "c"))
        assertEquals("nab(c)", after("abc", "nab"))
        assertEquals("a(b)cd", after("abc", "ac", "acd"))
    }

    @Test
    fun `an entry that comes back is there once`() {
        assertEquals("abc", after("abc", "ac", "abc"))
    }

    @Test
    fun `pages move the way one is going`() {
        val vm = AppViewModel(Graph(FakePlatform(), "http://127.0.0.1:1"), SavedStateHandle())
        vm.reset(Route.Welcome)
        assertEquals(Direction.FADE, vm.direction)
        vm.push(Route.Login)
        assertEquals(Direction.FORWARD, vm.direction)
        vm.back()
        assertEquals(Direction.BACK, vm.direction)
    }
}
