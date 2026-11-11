package com.neerly.mobile.feature.event

import com.neerly.mobile.data.dto.AddressResponse
import com.neerly.mobile.data.dto.EventBookingResponse
import com.neerly.mobile.data.dto.OpenEventRequest
import com.neerly.mobile.data.repo.CustomerRepository
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import java.time.LocalTime

/** Board EventBooking: one page, nearby shops asked — no shop picked first. */
@OptIn(ExperimentalCoroutinesApi::class)
class EventBookingViewModelTest {
    private val repo: CustomerRepository = mockk(relaxed = true)
    private val home = mockk<AddressResponse>(relaxed = true).also {
        io.mockk.every { it.id } returns "a1"; io.mockk.every { it.isPrimary } returns true }

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { repo.addresses() } returns listOf(home)
    }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test
    fun suggestedJars_roundsUpPerGuests() {
        assertEquals(20, EventBookingViewModel.suggestedJars(300, 15))
        assertEquals(1, EventBookingViewModel.suggestedJars(10, 15))
        assertEquals(7, EventBookingViewModel.suggestedJars(100, 15))
    }

    @Test
    fun guests_stayWithinLimits() {
        val vm = EventBookingViewModel(repo, com.neerly.mobile.support.TestStrings)
        vm.guests(2); assertEquals(EventBookingViewModel.MIN_GUESTS, vm.state.value.guests)
        vm.guests(99_999); assertEquals(EventBookingViewModel.MAX_GUESTS, vm.state.value.guests)
    }

    @Test
    fun submit_sendsAnOpenRequest_forThePrimaryAddress_withSuggestedJars() {
        val sent = slot<OpenEventRequest>()
        coEvery { repo.requestEventQuote(capture(sent)) } returns mockk<EventBookingResponse>(relaxed = true).also {
            io.mockk.every { it.id } returns "ev1" }
        val vm = EventBookingViewModel(repo, com.neerly.mobile.support.TestStrings)
        vm.kind(EventKind.Puja); vm.guests(300); vm.venue("  Sri Sai Function Hall "); vm.arriveBy(LocalTime.of(7, 0))
        var created: String? = null
        vm.submit(15) { created = it }
        assertEquals("ev1", created)
        assertEquals("a1", sent.captured.addressId)
        assertEquals("PUJA", sent.captured.eventType)
        assertEquals(20, sent.captured.jars)
        assertEquals("Sri Sai Function Hall", sent.captured.venue)
    }

    @Test
    fun submit_failure_showsAReason() {
        coEvery { repo.requestEventQuote(any()) } throws RuntimeException("boom")
        val vm = EventBookingViewModel(repo, com.neerly.mobile.support.TestStrings)
        vm.submit(15) {}
        assertNotNull(vm.state.value.error)
        assertEquals(false, vm.state.value.submitting)
    }
}
