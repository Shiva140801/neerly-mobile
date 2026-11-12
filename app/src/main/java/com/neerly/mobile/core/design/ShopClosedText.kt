package com.neerly.mobile.core.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.neerly.mobile.R
import com.neerly.mobile.core.util.AppLocale
import com.neerly.mobile.data.dto.VendorCardResponse
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val IST: ZoneId = ZoneId.of("Asia/Kolkata")

/** When a closed shop is back, relative to today in India: today, tomorrow or a named day. */
enum class BackDay { TODAY, TOMORROW, LATER }

data class BackAt(val day: BackDay, val at: ZonedDateTime)

/** Parses the server's `backOn`. A day boundary uses India time, not the phone's zone. */
fun backAt(iso: String?, today: LocalDate = LocalDate.now(IST)): BackAt? {
    val at = iso?.let { runCatching { Instant.parse(it).atZone(IST) }.getOrNull() } ?: return null
    val day = when (at.toLocalDate()) {
        today -> BackDay.TODAY
        today.plusDays(1) -> BackDay.TOMORROW
        else -> BackDay.LATER
    }
    return BackAt(day, at)
}

/** "9:08 AM", or "9 AM" on the hour. */
fun clockTime(at: ZonedDateTime): String =
    at.format(DateTimeFormatter.ofPattern(if (at.minute == 0) "h a" else "h:mm a", AppLocale.locale))

private fun dayName(at: ZonedDateTime): String =
    at.format(DateTimeFormatter.ofPattern("EEEE, d MMM", AppLocale.locale))

/**
 * The shop page's "Back …" line: "Back today at 9:08 AM", "Back tomorrow at 6 AM" or
 * "Back on Thursday, 12 Nov, 9 AM". A pause ending today used to read as a weekday
 * (final test 2026-11-12).
 */
@Composable
fun backLine(iso: String?): String? {
    val b = backAt(iso) ?: return null
    return when (b.day) {
        BackDay.TODAY -> stringResource(R.string.cust_shop_back_today, clockTime(b.at))
        BackDay.TOMORROW -> stringResource(R.string.cust_shop_back_tomorrow, clockTime(b.at))
        BackDay.LATER -> stringResource(R.string.cust_shop_back_on, dayName(b.at) + ", " + clockTime(b.at))
    }
}

/**
 * One line for Home and the cart when the customer's shop can't take a right-now order:
 * "Sri Ganesh is paused till 9:08 AM" or "Sri Ganesh is closed right now · Back tomorrow at 6 AM".
 * Null when the shop is taking orders.
 */
@Composable
fun shopClosedLine(v: VendorCardResponse?): String? {
    if (v == null || v.takingOrders) return null
    val name = v.businessName
    val b = backAt(v.backOn)
    if (v.openState == "PAUSED" && b != null) return when (b.day) {
        BackDay.TODAY -> stringResource(R.string.cust_shop_paused_till_today, name, clockTime(b.at))
        BackDay.TOMORROW -> stringResource(R.string.cust_shop_paused_till_tomorrow, name, clockTime(b.at))
        BackDay.LATER -> stringResource(R.string.cust_shop_paused_till_day, name, dayName(b.at), clockTime(b.at))
    }
    val closed = stringResource(R.string.cust_shop_closed_now, name)
    return backLine(v.backOn)?.let { "$closed · $it" } ?: closed
}

/**
 * Whether the shop has a bookable delivery window in the next few days — a pause still
 * takes slots for after it ends, a holiday only blocks that day. Null when it couldn't be read.
 */
suspend fun canScheduleAt(api: com.neerly.mobile.data.api.DiscoveryApi, vendorId: String): Boolean? =
    runCatching { api.slotDays(vendorId).days.any { d -> d.open && d.slots.any { it.bookable } } }.getOrNull()
