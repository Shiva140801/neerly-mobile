package com.neerly.mobile.feature.driver

import com.neerly.mobile.feature.driver.DriverLocationTicker.Companion.parked
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriverParkedTest {
    @Test fun noSpeed_butMoved_isMoving() = assertFalse(parked(speed = null, movedM = 120f))
    @Test fun noSpeed_stillInPlace_isParked() = assertTrue(parked(speed = null, movedM = 3f))
    @Test fun noSpeed_firstFix_isNotParked() = assertFalse(parked(speed = null, movedM = null))
    @Test fun zeroSpeed_butMovedFar_isMoving() = assertFalse(parked(speed = 0f, movedM = 80f))
    @Test fun slowAndStill_isParked() = assertTrue(parked(speed = 0.1f, movedM = 2f))
    @Test fun driving_isMoving() = assertFalse(parked(speed = 8f, movedM = 5f))
}
