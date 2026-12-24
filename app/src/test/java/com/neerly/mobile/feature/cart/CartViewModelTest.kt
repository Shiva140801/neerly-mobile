package com.neerly.mobile.feature.cart

import com.neerly.mobile.data.api.NeerlyApi
import com.neerly.mobile.data.cart.CartItem
import com.neerly.mobile.data.cart.CartStore
import com.neerly.mobile.data.dto.PromoQuoteResponse
import io.mockk.coEvery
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class CartViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val api: NeerlyApi = mockk()
    private lateinit var store: CartStore
    private lateinit var vm: CartViewModel

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        store = CartStore()
        vm = CartViewModel(store, api, mockk(relaxed = true), com.neerly.mobile.support.TestStrings)
        store.addItem("v1", "Sri Ganesh",
            CartItem("p1", "20L Cool", BigDecimal("100"), 2, keepContainer = true))
    }

    @After fun tearDown() { Dispatchers.resetMain() }

    @Test
    fun updateQuantity_delegatesToStore() {
        vm.updateQuantity("p1", 5)
        assertEquals(5, store.snapshot.items.single().quantity)
    }

    @Test
    fun removeLine_clearsPromo() {
        store.applyPromoQuote("X", BigDecimal("10"))
        vm.removeLine("p1")
        assertTrue(store.snapshot.isEmpty)
        assertNull(store.snapshot.promoCode)
    }

    @Test
    fun quotePromo_eligible_applies() = runTest(dispatcher) {
        coEvery { api.quotePromo(any()) } returns PromoQuoteResponse(
            code = "NEERLY50", eligible = true, reason = null,
            discount = BigDecimal("50"), finalTotal = BigDecimal("150")
        )
        vm.quotePromo("NEERLY50", isFirstOrder = true)
        advanceUntilIdle()

        assertTrue(vm.promo.value.applied)
        assertEquals("NEERLY50", store.snapshot.promoCode)
        assertEquals(BigDecimal("50.00"), store.snapshot.discount)
    }

    @Test
    fun quotePromo_ineligible_surfacesReasonAndClearsPromo() = runTest(dispatcher) {
        coEvery { api.quotePromo(any()) } returns PromoQuoteResponse(
            code = "FIRST", eligible = false, reason = "First order only",
            discount = BigDecimal.ZERO, finalTotal = BigDecimal("200")
        )
        vm.quotePromo("FIRST", isFirstOrder = false)
        advanceUntilIdle()

        assertFalse(vm.promo.value.applied)
        assertEquals("First order only", vm.promo.value.error)
        assertNull(store.snapshot.promoCode)
    }

    @Test
    fun quotePromo_emptyCart_rejectsImmediately() = runTest(dispatcher) {
        store.clear()
        vm.quotePromo("X", isFirstOrder = false)
        advanceUntilIdle()
        assertEquals("Add items before applying a code", vm.promo.value.error)
    }

    @Test
    fun removePromo_clearsDiscount() {
        store.applyPromoQuote("X", BigDecimal("20"))
        vm.removePromo()
        assertNull(store.snapshot.promoCode)
        assertEquals(BigDecimal.ZERO, store.snapshot.discount)
    }

    // The cart said "20–30 min" (no-location default) while Home said 10–20: the location-less
    // reply could land last and overwrite the real one.
    @Test
    fun eta_isTheShopsAnswerForTheAddress_neverTheNoLocationDefault() = runTest(dispatcher) {
        val home = com.neerly.mobile.data.dto.AddressResponse(
            id = "a1", label = "Home", flatNumber = "12B", buildingName = "Sai Residency",
            street = "Road 3", landmark = null, city = "Hyderabad", pincode = "500032",
            latitude = 17.44, longitude = 78.3489, deliveryInstructions = null, hasLift = true, floorNumber = 1,
            securityContactName = null, securityContactPhone = null, isPrimary = true, isServiceable = true)
        fun shop(lo: Int, hi: Int) = com.neerly.mobile.data.dto.VendorCardResponse(
            id = "v1", businessName = "Sri Ganesh", tier = "TIER_1", status = "ACTIVE", businessCity = "Hyderabad",
            businessPincode = "500032", avgRating = null, totalOrders = 0, fssaiNumber = null,
            etaMinutesMin = lo, etaMinutesMax = hi)
        coEvery { api.addresses() } coAnswers { kotlinx.coroutines.delay(100); listOf(home) }
        coEvery { api.vendor("v1", null, null) } coAnswers { kotlinx.coroutines.delay(500); shop(20, 30) }
        coEvery { api.vendor("v1", 17.44, 78.3489) } returns shop(10, 20)
        coEvery { api.quoteOrder(any()) } throws java.io.IOException("offline")
        val store = CartStore()
        store.addItem("v1", "Sri Ganesh", CartItem("p1", "20L", BigDecimal("50"), 1, keepContainer = false))
        store.setAddress("a1")
        val cart = CartViewModel(store, api, mockk(relaxed = true), com.neerly.mobile.support.TestStrings)
        advanceUntilIdle()
        assertEquals(10, store.snapshot.etaMin)
        assertEquals(20, store.snapshot.etaMax)
        cart.hashCode()
    }
}
