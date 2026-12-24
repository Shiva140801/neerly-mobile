package com.neerly.mobile.feature.vendor.orders

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.neerly.mobile.R
import com.neerly.mobile.core.design.timeWindow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private val IST: ZoneId = ZoneId.of("Asia/Kolkata")

/** The window a customer booked, on the shop's clock. Null for a right-now order. */
internal data class Booked(val day: LocalDate, val from: LocalTime, val to: LocalTime)

internal fun booked(o: VendorOrderView): Booked? = runCatching {
    val s = Instant.parse(o.slotStart ?: return null).atZone(IST)
    val e = Instant.parse(o.slotEnd ?: return null).atZone(IST)
    Booked(s.toLocalDate(), s.toLocalTime(), e.toLocalTime())
}.getOrNull()

/**
 * "Deliver today, 5–9 PM" — a booked order used to reach the shop with no time on it, so a
 * "try again this evening" redelivery looked like a right-now order.
 */
@Composable
internal fun bookedLine(o: VendorOrderView, today: LocalDate = LocalDate.now(IST)): String? {
    val b = booked(o) ?: return null
    val day = when (b.day) {
        today -> stringResource(R.string.vend_day_today)
        today.plusDays(1) -> stringResource(R.string.vend_day_tomorrow)
        else -> b.day.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", com.neerly.mobile.core.util.AppLocale.locale))
    }
    return stringResource(R.string.vend_deliver_window, day, timeWindow(b.from.toString(), b.to.toString()))
}

/** "Second try of NEE-26358-0101" — the jars from the first drop are already back at the shop. */
@Composable
internal fun secondTryLine(o: VendorOrderView): String? =
    o.redeliveryOfNumber?.let { stringResource(R.string.vend_second_try, it) }
