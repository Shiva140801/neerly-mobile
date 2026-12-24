package com.neerly.mobile.feature.vendor.orders

import androidx.lifecycle.SavedStateHandle
import com.neerly.mobile.R
import com.neerly.mobile.data.repo.VendorRepository
import com.neerly.mobile.support.TestStrings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

/** PRD v2 §14.3 — the shop cancels an order it accepted: warning, reason, confirm. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShopCancelFlowTest {
    private val dispatcher = StandardTestDispatcher()
    private val ops: VendorOpsApi = mockk(relaxed = true)
    private val repo: VendorRepository = mockk(relaxed = true)
    private val override: CodeOverrideApi = mockk(relaxed = true)

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun o(status: String) = VendorOrderView(id = "o1", orderNumber = "NEE-1", status = status,
        placedAt = "2026-12-24T09:00:00Z", driverId = null, orderValue = BigDecimal("120"), yourEarning = BigDecimal("0"))

    private fun vm() = VendorOrderDetailViewModel(repo, ops, SavedStateHandle(mapOf("orderId" to "o1")), override, TestStrings)

    private val quote = ShopCancelQuote(allowed = true, fine = BigDecimal("50"), refund = BigDecimal("120"),
        paymentMethod = "WALLET", strikes = 1, strikeLimit = 3, strikeWindowDays = 30, pauseDays = 7)

    @Test fun cancel_offeredOnlyBetweenAcceptAndLeaving() = runTest(dispatcher) {
        listOf("VENDOR_ASSIGNED" to false, "VENDOR_ACCEPTED" to true, "PREPARING" to true, "DISPATCHED" to false, "CANCELLED" to false)
            .forEach { (status, offered) ->
                coEvery { ops.order("o1") } returns o(status)
                val vm = vm(); advanceUntilIdle()
                assertEquals(status, offered, vm.state.value.canCancel)
            }
    }

    @Test fun confirm_needsAReason_thenSendsItAndSaysCustomerRefunded() = runTest(dispatcher) {
        coEvery { ops.order("o1") } returns o("VENDOR_ACCEPTED")
        coEvery { ops.cancelQuote("o1") } returns quote
        coEvery { ops.cancel("o1", any()) } returns ShopCancelResult("o1", "CANCELLED", strikes = 2, strikeLimit = 3)
        val vm = vm(); advanceUntilIdle()

        vm.openCancel(); advanceUntilIdle()
        assertNotNull(vm.state.value.cancelQuote)
        vm.confirmCancel(); advanceUntilIdle()
        coVerify(exactly = 0) { ops.cancel(any(), any()) }

        vm.pickCancelReason(ShopCancelReason.STAFF)
        vm.typeCancelNote("  two drivers off sick ")
        vm.confirmCancel(); advanceUntilIdle()

        coVerify { ops.cancel("o1", ShopCancelBody("STAFF_ISSUE", "two drivers off sick")) }
        assertNull(vm.state.value.cancelQuote)
        assertEquals(TestStrings.get(R.string.vend_cancel_done), vm.state.value.toast)
    }

    @Test fun refusedQuote_showsServerReason_andNoDialog() = runTest(dispatcher) {
        coEvery { ops.order("o1") } returns o("PREPARING")
        coEvery { ops.cancelQuote("o1") } returns ShopCancelQuote(allowed = false, reason = "It has left the shop")
        val vm = vm(); advanceUntilIdle()
        vm.openCancel(); advanceUntilIdle()
        assertNull(vm.state.value.cancelQuote)
        assertEquals("It has left the shop", vm.state.value.error)
        assertFalse(vm.state.value.working)
    }

    @Test fun pausingCancel_saysUntilWhen() = runTest(dispatcher) {
        coEvery { ops.order("o1") } returns o("VENDOR_ACCEPTED")
        coEvery { ops.cancelQuote("o1") } returns quote.copy(strikes = 2, pausesShop = true)
        coEvery { ops.cancel("o1", any()) } returns ShopCancelResult("o1", "CANCELLED", strikes = 3, strikeLimit = 3,
            pausedUntil = "2026-12-31T10:00:00Z")
        val vm = vm(); advanceUntilIdle()
        vm.openCancel(); advanceUntilIdle()
        vm.pickCancelReason(ShopCancelReason.EMERGENCY)
        vm.confirmCancel(); advanceUntilIdle()
        assertEquals(TestStrings.get(R.string.vend_cancel_done_paused, com.neerly.mobile.core.design.shortDay("2026-12-31T10:00:00Z")),
            vm.state.value.toast)
    }

    @Test fun reasons_matchServerCodes() {
        assertEquals(listOf("PRODUCT_UNAVAILABLE", "STAFF_ISSUE", "EMERGENCY", "OTHER"), ShopCancelReason.entries.map { it.code })
        assertEquals(ShopCancelReason.OTHER, ShopCancelReason.of("OTHER"))
        assertNull(ShopCancelReason.of("BORED"))
    }
}
