package com.neerly.mobile.feature.order.redeliver

import com.neerly.mobile.R
import org.junit.Assert.assertEquals
import org.junit.Test

/** The ended-order timeline once printed the raw code “NOT_HOME”; every code maps to customer words. */
class FailedReasonTest {
    @Test
    fun driverReasonCodes_mapToCustomerWords() {
        assertEquals(R.string.cust_fd_reason_not_home, failedReasonRes("NOT_HOME"))
        assertEquals(R.string.cust_fd_reason_wrong_address, failedReasonRes("WRONG_ADDRESS"))
        assertEquals(R.string.cust_fd_reason_refused, failedReasonRes("REFUSED"))
        assertEquals(R.string.cust_fd_reason_unsafe, failedReasonRes("UNSAFE"))
        assertEquals(R.string.cust_fd_reason_other, failedReasonRes("SOMETHING_NEW"))
    }
}
