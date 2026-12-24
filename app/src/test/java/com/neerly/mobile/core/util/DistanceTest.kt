package com.neerly.mobile.core.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

class DistanceTest {
    @Test fun nextDoor_isUnderATenth_notZero() {
        assertEquals("<0.1", kmNumber(BigDecimal("0.00")))
        assertEquals("<0.1", kmNumber(0.04))
    }
    @Test fun oneDecimal_noTrailingZero_noScientific() {
        assertEquals("1.5", kmNumber(BigDecimal("1.46")))
        assertEquals("2", kmNumber(BigDecimal("2.00")))
        assertEquals("10", kmNumber(10.0))
    }
}
