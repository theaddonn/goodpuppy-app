package dev.theaddonn.goodpuppy

import androidx.lifecycle.SavedStateHandle
import dev.theaddonn.goodpuppy.ui.AppViewModel
import dev.theaddonn.goodpuppy.ui.BADGE_ZOOM
import dev.theaddonn.goodpuppy.ui.HOP_LANDS_MS
import dev.theaddonn.goodpuppy.ui.HOP_MS
import dev.theaddonn.goodpuppy.ui.INTRO_MS
import dev.theaddonn.goodpuppy.ui.Pose
import dev.theaddonn.goodpuppy.ui.Route
import dev.theaddonn.goodpuppy.ui.hopPose
import dev.theaddonn.goodpuppy.ui.introPose
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LaunchTest {
    private fun Pose.numbers() = listOf(lift / 100f, wide, tall, turn / 100f, zoom, badge)

    private fun assertClose(expected: Pose, actual: Pose, by: Float, message: String) {
        expected.numbers().zip(actual.numbers()).forEach { (a, b) -> assertTrue(abs(a - b) <= by, message) }
    }

    @Test
    fun `the paw starts as the splash screen leaves it`() {
        assertClose(Pose(), introPose(0f), 0.001f, "anything else would be a jump")
    }

    @Test
    fun `the introduction ends at rest on its badge`() {
        val rest = Pose(zoom = BADGE_ZOOM, badge = 1f)
        assertClose(rest, introPose(INTRO_MS), 0.001f, "still moving at the end")
        assertClose(rest, hopPose(0f), 0.001f, "a hop starts somewhere else")
        assertClose(rest, hopPose(HOP_LANDS_MS), 0.001f, "not down yet")
        assertClose(rest, hopPose(HOP_MS), 0.001f, "a hop ends somewhere else")
    }

    @Test
    fun `the paw is never squashed out of shape`() {
        val poses = (0..INTRO_MS.toInt()).map { introPose(it.toFloat()) } +
            (0..HOP_MS.toInt()).map { hopPose(it.toFloat()) }
        poses.forEach { assertTrue(it.wide in 0.9f..1.1f && it.tall in 0.9f..1.1f, "$it") }
    }

    @Test
    fun `nothing jumps between one millisecond and the next`() {
        for (t in 0 until INTRO_MS.toInt()) {
            assertClose(introPose(t.toFloat()), introPose(t + 1f), 0.05f, "a jump at $t ms")
        }
        for (t in 0 until HOP_MS.toInt()) {
            assertClose(hopPose(t.toFloat()), hopPose(t + 1f), 0.05f, "a jump at $t ms of a hop")
        }
    }

    private fun viewModel() = AppViewModel(Graph(FakePlatform(), "http://127.0.0.1:1"), SavedStateHandle())

    @Test
    fun `a cold start is welcomed once`() {
        val vm = viewModel()
        assertTrue(vm.launching)
        vm.launched()
        vm.reset(Route.Splash)
        assertFalse(vm.launching)
    }

    @Test
    fun `a link goes where it points without the welcome`() {
        val tab = viewModel()
        tab.openLink("goodpuppy://open/ledger")
        assertFalse(tab.launching)

        val join = viewModel()
        join.openLink("goodpuppy://join?c=TESTCODE")
        assertFalse(join.launching)
        assertEquals(Route.Join("TESTCODE"), join.route)

        val elsewhere = viewModel()
        elsewhere.openLink("https://example.org/app/ledger")
        assertTrue(elsewhere.launching)
    }
}
