package dev.theaddonn.goodpuppy

import androidx.lifecycle.SavedStateHandle
import dev.theaddonn.goodpuppy.data.ApiException
import dev.theaddonn.goodpuppy.data.Redemption
import dev.theaddonn.goodpuppy.data.Reward
import dev.theaddonn.goodpuppy.ui.AppViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RedeemTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = AppViewModel(Graph(FakePlatform(), "http://127.0.0.1:1"), SavedStateHandle())

    @Test
    fun `a second press while the first is on its way sends nothing`() {
        val vm = viewModel()
        val answer = CompletableDeferred<Unit>()
        var sent = 0
        repeat(2) {
            vm.once("redeem:walk") {
                sent++
                answer.await()
            }
        }
        assertEquals(1, sent)
        assertTrue(vm.isSending("redeem:walk"))
        assertFalse(vm.isSending("redeem:film"))
        answer.complete(Unit)
        assertFalse(vm.isSending("redeem:walk"))
    }

    @Test
    fun `a refused request can be tried again`() {
        val vm = viewModel()
        var sent = 0
        repeat(2) {
            vm.once("decide") {
                sent++
                throw ApiException(500, "")
            }
        }
        assertEquals(2, sent)
        assertFalse(vm.isSending("decide"))
    }

    @Test
    fun `a request belongs to a reward by id or else by title and price`() {
        val walk = Reward("r1", "Extra walk", cost = 20)
        assertTrue(Redemption("a", reward = "r1", rewardTitle = "Renamed since", cost = 5).isFor(walk))
        assertFalse(Redemption("b", reward = "r2", rewardTitle = "Extra walk", cost = 20).isFor(walk))
        assertTrue(Redemption("c", rewardTitle = "Extra walk", cost = 20).isFor(walk))
        assertTrue(Redemption("d", rewardTitle = "Extra walk", cost = -20).isFor(walk))
        assertFalse(Redemption("e", rewardTitle = "Extra walk", cost = 25).isFor(walk))
    }
}
