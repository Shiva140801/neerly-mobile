package com.neerly.mobile.data.dto

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FssaiVerifiedTest {
    private fun card(number: String?, expires: String?) = VendorCardResponse(
        id = "v", businessName = "Shop", tier = "TIER_1", status = "ACTIVE", businessCity = "Hyd",
        businessPincode = "500001", avgRating = null, totalOrders = 0, fssaiNumber = number, fssaiExpiresAt = expires)
    private val today = LocalDate.of(2026, 12, 24)

    @Test fun fssaiVerified_lapsedLicence_isNotVerified() = assertFalse(card("12345678901234", "2026-09-17").fssaiVerified(today))
    @Test fun fssaiVerified_expiresToday_isNotVerified() = assertFalse(card("12345678901234", "2026-12-24").fssaiVerified(today))
    @Test fun fssaiVerified_expiresTomorrow_isVerified() = assertTrue(card("12345678901234", "2026-12-25").fssaiVerified(today))
    @Test fun closedForNow_blockedShop_isListedAsClosed() = assertTrue(card("12345678901234", "2026-09-17").copy(openState = "BLOCKED").closedForNow)
    @Test fun fssaiVerified_noExpiryOnFile_trustsTheNumber() = assertTrue(card("12345678901234", null).fssaiVerified(today))
    @Test fun fssaiVerified_noNumber_isNotVerified() = assertFalse(card(null, "2027-01-01").fssaiVerified(today))
}
