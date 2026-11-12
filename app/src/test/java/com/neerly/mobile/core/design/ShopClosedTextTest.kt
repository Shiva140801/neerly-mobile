package com.neerly.mobile.core.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ShopClosedTextTest {
    private val today = LocalDate.of(2026, 11, 12)

    @Test fun `a pause ending later today reads as today, in India time`() {
        // 03:38 UTC is 9:08 AM IST on the 12th.
        val b = backAt("2026-11-12T03:38:00Z", today)!!
        assertEquals(BackDay.TODAY, b.day)
        assertEquals(9, b.at.hour); assertEquals(8, b.at.minute)
    }

    @Test fun `just after midnight IST is tomorrow even though UTC is still the same day`() {
        // 19:00 UTC on the 12th is 00:30 IST on the 13th.
        assertEquals(BackDay.TOMORROW, backAt("2026-11-12T19:00:00Z", today)!!.day)
    }

    @Test fun `further out is a named day`() {
        assertEquals(BackDay.LATER, backAt("2026-11-15T00:30:00Z", today)!!.day)
    }

    @Test fun `missing or bad times give nothing`() {
        assertNull(backAt(null, today))
        assertNull(backAt("soon", today))
    }
}
