package com.neerly.mobile.core.util

import org.junit.Assert.assertEquals
import org.junit.Test

class GreetingTest {
    @Test fun lateNightIsNotMorning() {
        assertEquals(DayPart.NIGHT, dayPart(0))
        assertEquals(DayPart.NIGHT, dayPart(4))
        assertEquals(DayPart.NIGHT, dayPart(23))
        assertEquals(DayPart.NIGHT, dayPart(22))
    }

    @Test fun dayParts() {
        assertEquals(DayPart.MORNING, dayPart(5))
        assertEquals(DayPart.MORNING, dayPart(11))
        assertEquals(DayPart.AFTERNOON, dayPart(12))
        assertEquals(DayPart.AFTERNOON, dayPart(16))
        assertEquals(DayPart.EVENING, dayPart(17))
        assertEquals(DayPart.EVENING, dayPart(21))
    }
}
