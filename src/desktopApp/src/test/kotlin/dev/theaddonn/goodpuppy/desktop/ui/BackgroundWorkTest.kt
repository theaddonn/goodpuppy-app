package dev.theaddonn.goodpuppy.desktop.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class BackgroundWorkTest {
    @Test
    fun `holds the connection once and checks every quarter hour while signed in`() = runTest {
        var held = 0
        var checks = 0
        val work = BackgroundWork(backgroundScope, { held++ }, { held-- }, {
            checks++
            if (checks == 1) error("a bad check")
        })
        work.update(false)
        work.update(true)
        work.update(true)
        assertEquals(1, held)
        advanceTimeBy(14.minutes)
        assertEquals(0, checks)
        advanceTimeBy(17.minutes)
        assertEquals(2, checks, "a failed check doesn't end the later ones")
        work.update(false)
        work.update(false)
        assertEquals(0, held)
        advanceTimeBy(60.minutes)
        runCurrent()
        assertEquals(2, checks)
    }
}
