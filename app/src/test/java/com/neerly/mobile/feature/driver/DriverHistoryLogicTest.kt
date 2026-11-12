package com.neerly.mobile.feature.driver

import com.neerly.mobile.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class DriverHistoryLogicTest {
    private fun drop(id: String, day: String, outcome: String = "DELIVERED", at: String = "${day}T03:00:00Z", pay: String = "30") =
        PastDrop(orderId = id, orderNumber = "BND-$id", outcome = outcome, endedAt = at, day = day, pay = BigDecimal(pay))

    @Test
    fun groupPastDrops_usesServerDayTotals_whenItHasThem() {
        val rows = listOf(drop("a", "2026-11-12"), drop("b", "2026-11-12", "NOT_DELIVERED", pay = "15"), drop("c", "2026-11-11"))
        val groups = groupPastDrops(rows, mapOf("2026-11-12" to PastDay("2026-11-12", drops = 9, notDelivered = 1, earned = BigDecimal("300"))))
        assertEquals(listOf("2026-11-12", "2026-11-11"), groups.map { it.date })
        assertEquals(9, groups[0].drops)
        assertEquals(BigDecimal("300"), groups[0].earned)
        // No server line for the 11th: counted from the rows.
        assertEquals(1, groups[1].drops)
        assertEquals(BigDecimal("30"), groups[1].earned)
    }

    @Test
    fun foldDone_keepsFirstAndLast_andFoldsTheRun() {
        val done = (1..9).map { drop("$it", "2026-11-12", at = "2026-11-12T0$it:00:00Z") }
        val lines = foldDone(done, expanded = false)
        assertEquals(3, lines.size)
        assertEquals("1", (lines[0] as DoneLine.Row).drop.orderId)
        val folded = lines[1] as DoneLine.Folded
        assertEquals(7, folded.count)
        assertEquals("2026-11-12T02:00:00Z", folded.fromIso)
        assertEquals("2026-11-12T08:00:00Z", folded.toIso)
        assertEquals("9", (lines[2] as DoneLine.Row).drop.orderId)
        assertEquals(9, foldDone(done, expanded = true).size)
        assertEquals(3, foldDone(done.take(3), expanded = false).size)
    }

    @Test
    fun dayWord_todayAndYesterday_elseNull() {
        val today = LocalDate.parse("2026-11-12")
        assertEquals(R.string.drv_past_today, dayWord("2026-11-12", today))
        assertEquals(R.string.drv_yesterday, dayWord("2026-11-11", today))
        assertNull(dayWord("2026-11-09", today))
        assertNull(dayWord("not a date", today))
    }

    @Test
    fun distanceText_metresThenKm() {
        assertEquals("140 m", distanceText(140))
        assertEquals("1.2 km", distanceText(1234))
    }

    @Test
    fun geofenceState_blocksOnlyWhenTheServerSaysOutside() {
        assertEquals(false, GeofenceState().blocked)
        assertEquals(true, GeofenceState(DriverGeofence(inside = false, distanceM = 1200, reason = "OUTSIDE")).blocked)
        assertEquals(false, GeofenceState(DriverGeofence(inside = true, reason = "OVERRIDE")).blocked)
    }
}
