package com.neerly.mobile.feature.auth

import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayPhoneTest {
    @Test fun displayPhone_e164_groupsFiveAndFive() = assertEquals("+91 98765 00999", displayPhone("+919876500999"))
    @Test fun displayPhone_tenDigits_addsCountryCode() = assertEquals("+91 98765 00999", displayPhone("9876500999"))
    @Test fun displayPhone_unexpected_isShownAsGiven() = assertEquals("12345", displayPhone("12345"))
}
