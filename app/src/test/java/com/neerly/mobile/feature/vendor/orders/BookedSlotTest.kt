package com.neerly.mobile.feature.vendor.orders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class BookedSlotTest {
    private fun order(start: String?, end: String?) =
        VendorOrderView(id = "o", orderNumber = "NEE-1", status = "VENDOR_ASSIGNED", placedAt = "2026-12-24T06:24:00Z",
            slotStart = start, slotEnd = end)

    @Test fun booked_readsTheWindowOnShopTime() {
        // 11:30–15:30 UTC is 5–9 PM in India.
        assertEquals(Booked(LocalDate.of(2026, 12, 24), LocalTime.of(17, 0), LocalTime.of(21, 0)),
            booked(order("2026-12-24T11:30:00Z", "2026-12-24T15:30:00Z")))
    }

    @Test fun booked_rightNowOrder_null() { assertNull(booked(order(null, null))) }

    @Test fun booked_crossesMidnightIndiaTime_usesIndianDay() {
        assertEquals(LocalDate.of(2026, 12, 25), booked(order("2026-12-24T19:00:00Z", "2026-12-24T21:00:00Z"))?.day)
    }
}
