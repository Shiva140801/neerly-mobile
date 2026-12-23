package com.neerly.mobile.feature.vendor.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallNameTest {
    @Test fun uniqueFirstName_isUsedAlone() {
        assertEquals("Madhu", callName("Madhu Driver", listOf("Madhu Driver", "Ramesh Kumar")))
    }

    @Test fun sharedFirstName_usesFullName() {
        val team = listOf("Ramesh Kumar", "Ramesh Test", "Madhu Driver")
        assertEquals("Ramesh Kumar", callName("Ramesh Kumar", team))
        assertEquals("Ramesh Test", callName("Ramesh Test", team))
    }

    @Test fun blankName_isNull() {
        assertNull(callName("  ", listOf("  ")))
    }
}
