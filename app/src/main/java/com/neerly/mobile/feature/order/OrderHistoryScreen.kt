package com.neerly.mobile.feature.order

import com.neerly.mobile.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.neerly.mobile.core.design.*
import com.neerly.mobile.data.dto.OrderResponse

private val ACTIVE = setOf("PLACED", "VENDOR_ASSIGNED", "VENDOR_REJECTED", "VENDOR_ACCEPTED", "PREPARING", "DISPATCHED", "ARRIVING")

/**
 * User design Orders: filter chips (All · Active · Cancelled · Refunds), "In progress · n" led
 * by the order on the road (navy card: "Ravi is 8 min away", Track ›, the code), then each day
 * of history as rows with a round state tile and what happened to the money on the right
 * ("₹75 back", "₹50 coming"). Cancelled orders that never charged anything fold into one
 * "5 cancelled orders · Nothing was charged" row at the end.
 */
@Composable
fun OrderHistoryScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onSelectTab: (CustomerTab) -> Unit = {},
    onRate: (String, String) -> Unit = { _, _ -> },
    onInvoice: (String) -> Unit = {},
    onCart: () -> Unit = {},
    onRefunds: () -> Unit = {},
    onTryAgain: (String) -> Unit = {},
    vm: OrderHistoryViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsState()
    // Re-read on every return, when a push says an order moved, and on a timer while one is
    // open — the shop and driver change its status from their phones.
    com.neerly.mobile.core.design.OnReturn(vm::refresh)
    com.neerly.mobile.core.util.OnLiveChange(action = vm::refresh)
    com.neerly.mobile.core.util.LivePoll(state.orders.any { it.status in ACTIVE },
        com.neerly.mobile.data.config.LocalAppConfig.current.liveRefreshMs) { vm.refresh() }
    val refundDays = com.neerly.mobile.data.config.LocalAppConfig.current.refundDaysMax
    BoondhPage(stringResource(R.string.cust_oh_title), bottomBar = { CustomerBottomBar(current = CustomerTab.Orders, onSelect = onSelectTab) }) {
        if (state.orders.isEmpty()) {
            item { LoadState(state.loading, state.error, vm::refresh, stringResource(R.string.cust_oh_empty), stringResource(R.string.cust_oh_empty_body)) }
            return@BoondhPage
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(OrdersFilter.ALL to R.string.cust_oh_f_all, OrdersFilter.ACTIVE to R.string.cust_oh_f_active,
                    OrdersFilter.CANCELLED to R.string.cust_oh_f_cancelled, OrdersFilter.REFUNDS to R.string.cust_oh_f_refunds
                ).forEach { (f, label) -> BoondhChip(stringResource(label), state.filter == f) { vm.setFilter(f) } }
            }
        }
        val f = state.filter
        val active = state.orders.filter { it.status in ACTIVE }
        val ended = state.orders.filter { it.status !in ACTIVE }.filter {
            when (f) {
                OrdersFilter.ALL -> true
                OrdersFilter.ACTIVE -> false
                OrdersFilter.CANCELLED -> it.status == "CANCELLED"
                OrdersFilter.REFUNDS -> it.moneyState in REFUND_STATES
            }
        }
        // All: cancelled orders that never took money fold into one row at the end.
        val (quiet, shown) = if (f == OrdersFilter.ALL) ended.partition(::quietCancel) else emptyList<OrderResponse>() to ended
        val showActive = f == OrdersFilter.ALL || f == OrdersFilter.ACTIVE
        if ((!showActive || active.isEmpty()) && shown.isEmpty() && quiet.isEmpty()) {
            item { Text(stringResource(R.string.cust_oh_none_here), fontSize = 15.sp, color = NeerlyColors.Ink600) }
        }
        if (showActive && active.isNotEmpty()) item(key = "active") {
            Column {
                SectionLabel(stringResource(R.string.cust_oh_in_progress, active.size), Modifier.padding(bottom = 10.dp))
                val hero = active.firstOrNull { it.status in setOf("DISPATCHED", "ARRIVING") }
                hero?.let { HeroCard(it, vm.codeFor(it.id), state) { onOpen(it.id) } }
                active.filter { it.id != hero?.id }.forEach { o ->
                    TileRow(o, Tile.WAIT, activeLine(o), activeAmount(o), NeerlyColors.Ink900, divider = true) { onOpen(o.id) }
                }
            }
        }
        shown.groupBy { dayKey(it.placedAt) }.forEach { (_, day) ->
            item(key = "day-" + day.first().id) {
                Column {
                    SectionLabel(dayHeader(day.first().placedAt), Modifier.padding(bottom = 2.dp))
                    day.forEach { o -> EndedRow(o, refundDays) { onOpen(o.id) } }
                }
            }
        }
        if (quiet.isNotEmpty()) item(key = "quiet") {
            Column {
                val first = quiet.first().orderNumber.shortNo(); val last = quiet.last().orderNumber.shortNo()
                Row(Modifier.fillMaxWidth().clickable(onClick = vm::toggleCancelled).padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TileIcon(Tile.QUIET)
                    Column(Modifier.weight(1f)) {
                        Text(androidx.compose.ui.res.pluralStringResource(R.plurals.cust_oh_cancelled_group, quiet.size, quiet.size),
                            fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                        Text(if (quiet.size == 1) stringResource(R.string.cust_oh_group_sub_one, first)
                             else stringResource(R.string.cust_oh_group_sub, first, last), fontSize = 14.sp, color = NeerlyColors.Ink600)
                    }
                    Text(if (state.showCancelled) stringResource(R.string.cust_oh_hide) else stringResource(R.string.cust_oh_show),
                        fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.CustomerPrimary)
                }
                if (state.showCancelled) quiet.forEach { o -> EndedRow(o, refundDays) { onOpen(o.id) } }
            }
        }
    }
}

private val REFUND_STATES = setOf("REFUND_PENDING", "REFUNDED", "REFUND_FAILED")

/** Cancelled and nothing was ever taken — nothing for the customer to follow up. */
private fun quietCancel(o: OrderResponse): Boolean = o.status == "CANCELLED" &&
    (o.moneyState == "NOT_CHARGED" || (o.moneyState == null && o.paymentMethod == "COD"))

private fun String.shortNo() = "#" + substringAfterLast('-')

private enum class Tile { WAIT, BACK, COMING, STUCK, DELIVERED, QUIET, MISSED }

@Composable
private fun TileIcon(t: Tile) {
    val (bg, fg, icon) = when (t) {
        Tile.WAIT -> Triple(NeerlyColors.CustomerSoft, NeerlyColors.CustomerPrimary, androidx.compose.material.icons.Icons.Outlined.Schedule)
        Tile.BACK -> Triple(NeerlyColors.OkSoft, NeerlyColors.Ok, androidx.compose.material.icons.Icons.AutoMirrored.Filled.Undo)
        Tile.COMING -> Triple(NeerlyColors.WarnSoft, NeerlyColors.Warn, androidx.compose.material.icons.Icons.AutoMirrored.Filled.Undo)
        Tile.STUCK -> Triple(NeerlyColors.ErrSoft, NeerlyColors.Err, androidx.compose.material.icons.Icons.AutoMirrored.Filled.Undo)
        Tile.DELIVERED -> Triple(NeerlyColors.OkSoft, NeerlyColors.Ok, androidx.compose.material.icons.Icons.Outlined.Check)
        Tile.QUIET -> Triple(NeerlyColors.Ink100, NeerlyColors.Ink600, androidx.compose.material.icons.Icons.Outlined.Close)
        Tile.MISSED -> Triple(NeerlyColors.WarnSoft, NeerlyColors.Warn, androidx.compose.material.icons.Icons.Outlined.Close)
    }
    Box(Modifier.size(48.dp).background(bg, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun TileRow(o: OrderResponse, tile: Tile, sub: String, amount: String, amountColor: androidx.compose.ui.graphics.Color,
                    divider: Boolean, strike: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        TileIcon(tile)
        Column(Modifier.weight(1f)) {
            Text(o.vendorName ?: stringResource(R.string.cust_oh_order_no, o.orderNumber), fontSize = 17.sp,
                fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
            Text(sub, fontSize = 14.sp, lineHeight = 19.sp, color = NeerlyColors.Ink600)
        }
        Text(amount, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = amountColor,
            textDecoration = if (strike) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
        Icon(Icons.Outlined.KeyboardArrowRight, null, tint = NeerlyColors.Ink600, modifier = Modifier.size(22.dp))
    }
    if (divider) HorizontalDivider(color = NeerlyColors.Ink200)
}

/** One ended order: the tile and the right-hand money say what happened to the money. */
@Composable
private fun EndedRow(o: OrderResponse, refundDays: Int, onClick: () -> Unit) {
    val no = o.orderNumber.shortNo()
    val items = itemsLine(o)
    val what = when (o.status) {
        "CANCELLED" -> stringResource(R.string.cust_oh_cancelled)
        "FAILED" -> stringResource(R.string.cust_oh_not_delivered)
        else -> stringResource(R.string.cust_oh_delivered)
    }
    val back = o.refundedAmount ?: o.failedDelivery?.refundIfCancelled?.takeIf { it.signum() > 0 } ?: o.totalAmount
    when {
        o.status == "DELIVERED" ->
            TileRow(o, Tile.DELIVERED, listOf(what, items, no).filter { it.isNotBlank() }.joinToString(" · "),
                o.totalAmount.rupees(), NeerlyColors.Ink900, divider = true, onClick = onClick)
        o.moneyState == "REFUNDED" ->
            TileRow(o, Tile.BACK, listOf(what, items, no).filter { it.isNotBlank() }.joinToString(" · "),
                stringResource(R.string.cust_oh_back, back.rupees()), NeerlyColors.Ok, divider = true, onClick = onClick)
        o.moneyState == "REFUND_FAILED" ->
            TileRow(o, Tile.STUCK, listOf(what, stringResource(R.string.cust_oh_refund_stuck), no).joinToString(" · "),
                back.rupees(), NeerlyColors.Err, divider = true, onClick = onClick)
        o.moneyState == "REFUND_PENDING" || (o.moneyState == null && o.paymentMethod != "COD" && o.status != "DELIVERED") -> {
            // To UPI/card: the bank's promise ("refund by Mon 16 Nov"); to the wallet it's instant.
            val by = if (o.refundMode == "WALLET") stringResource(R.string.cust_oh_refund_line)
                else stringResource(R.string.cust_oh_refund_by, shortDay(refundBy(o.failedDelivery?.failedAt ?: o.placedAt, refundDays)))
            TileRow(o, Tile.COMING, listOf(what, by, no).joinToString(" · "),
                stringResource(R.string.cust_oh_coming, back.rupees()), NeerlyColors.Warn, divider = true, onClick = onClick)
        }
        o.status == "FAILED" ->
            TileRow(o, Tile.MISSED, listOf(what, orderMoneyLine(o), no).joinToString(" · "),
                o.totalAmount.rupees(), NeerlyColors.Ink500, divider = true, strike = true, onClick = onClick)
        else ->
            TileRow(o, Tile.QUIET, listOf(what, items, no).filter { it.isNotBlank() }.joinToString(" · "),
                o.totalAmount.rupees(), NeerlyColors.Ink500, divider = true, strike = true, onClick = onClick)
    }
}

/** [days] working days (Mon–Fri) after [fromIso], as an ISO instant for [shortDay]. */
internal fun refundBy(fromIso: String?, days: Int): String? {
    val zone = java.time.ZoneId.of("Asia/Kolkata")
    val from = runCatching { java.time.OffsetDateTime.parse(fromIso).atZoneSameInstant(zone).toLocalDate() }
        .recoverCatching { java.time.Instant.parse(fromIso).atZone(zone).toLocalDate() }.getOrNull() ?: return null
    var d = from; var left = days
    while (left > 0) {
        d = d.plusDays(1)
        if (d.dayOfWeek != java.time.DayOfWeek.SATURDAY && d.dayOfWeek != java.time.DayOfWeek.SUNDAY) left--
    }
    return d.atTime(12, 0).atZone(zone).toInstant().toString()
}

/** What an in-progress order is doing right now, for its row. */
@Composable
private fun activeLine(o: OrderResponse): String {
    val no = o.orderNumber.shortNo()
    val state = when (o.status) {
        "PLACED", "VENDOR_ASSIGNED", "VENDOR_REJECTED" ->
            if (o.vendorId != null) stringResource(R.string.cust_oh_row_waiting) else stringResource(R.string.cust_home_finding_shop)
        "DISPATCHED", "ARRIVING" -> stringResource(R.string.cust_oh_on_way)
        else -> slotLine(o) ?: stringResource(R.string.cust_oh_packing)
    }
    return "$state · $no"
}

/** "Coming again today, 12–3 PM" for a booked window that hasn't started. */
@Composable
private fun slotLine(o: OrderResponse): String? {
    val zone = java.time.ZoneId.of("Asia/Kolkata")
    val start = runCatching { java.time.Instant.parse(o.requestedSlotStart).atZone(zone) }.getOrNull() ?: return null
    val end = runCatching { java.time.Instant.parse(o.requestedSlotEnd).atZone(zone) }.getOrNull() ?: return null
    if (end.toInstant().isBefore(java.time.Instant.now())) return null
    val today = java.time.LocalDate.now(zone)
    val day = when (start.toLocalDate()) {
        today -> stringResource(R.string.cust_oh_day_today)
        today.plusDays(1) -> stringResource(R.string.cust_oh_day_tomorrow)
        else -> shortDay(start.toInstant().toString())
    }
    val window = timeWindow(start.toLocalTime().toString(), end.toLocalTime().toString())
    return if (o.redeliveryOf != null) stringResource(R.string.cust_oh_row_coming_again, day, window)
           else stringResource(R.string.cust_oh_row_coming, day, window)
}

@Composable
private fun activeAmount(o: OrderResponse): String =
    if (o.redeliveryOf != null && o.paymentMethod != "COD") stringResource(R.string.cust_oh_amount_paid, o.totalAmount.rupees())
    else o.totalAmount.rupees()

/** The order on the road: "ON THE WAY · #0035 · 1 × 20L", "Ravi is 8 min away   Track ›", the code. */
@Composable
private fun HeroCard(o: OrderResponse, code: String?, s: OrderHistoryUiState, onTrack: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).background(NeerlyColors.CustomerDark, RoundedCornerShape(NeerlyRadius.lg))
        .clickable(onClick = onTrack).padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The label never wraps; a long item name gives way and ellipsizes instead.
            // Same words as the tracking sheet once the driver is at the door.
            val atDoor = o.status == "ARRIVING"
            Text(stringResource(if (atDoor) R.string.cust_lt_label_door else R.string.cust_oh_on_way).uppercase(), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp, color = Boondh.Amber, maxLines = 1, softWrap = false)
            Text(listOf(o.orderNumber.shortNo(), itemsLine(o)).filter { it.isNotBlank() }.joinToString(" · "),
                Modifier.weight(1f).padding(start = 12.dp), fontSize = 14.sp, color = Boondh.MutedOnNavy, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val name = (s.heroDriver ?: o.driverName)?.substringBefore(' ')
            val eta = s.heroEtaSeconds
            Text(when {
                name != null && o.status == "ARRIVING" -> stringResource(R.string.cust_lt_here, name)
                name == null -> stringResource(R.string.cust_home_on_the_way)
                eta == null -> stringResource(R.string.cust_tr_driver_on_way, name)
                eta < 60 || s.heroNear -> stringResource(R.string.cust_tr_driver_arriving_now, name)
                else -> ((eta + 59) / 60).toInt().let { m -> androidx.compose.ui.res.pluralStringResource(R.plurals.cust_tr_driver_min_away, m, m, name) }
            }, Modifier.weight(1f), fontFamily = FontFamily.Serif, fontSize = 26.sp, lineHeight = 30.sp, color = NeerlyColors.Paper)
            Text(stringResource(R.string.cust_oh_track), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Paper)
            Icon(Icons.Outlined.KeyboardArrowRight, contentDescription = null, tint = NeerlyColors.Paper, modifier = Modifier.size(24.dp))
        }
        code?.let { c ->
            val label = stringResource(R.string.cust_oh_code, "\u0000")
            Text(androidx.compose.ui.text.buildAnnotatedString {
                append(label.substringBefore("\u0000"))
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, letterSpacing = 2.sp)); append(c.chunked(3).joinToString(" ")); pop()
                append(label.substringAfter("\u0000"))
            }, fontSize = 17.sp, color = Boondh.MutedOnNavy)
        }
    }
}

@Composable
private fun itemsLine(o: OrderResponse) = o.items.map { stringResource(R.string.cust_qty_item, it.quantity, it.productName) }.joinToString(", ")

/** The India date an order was placed — the same day [dayHeader] prints (a 12:35 AM IST order is "today", not UTC yesterday). */
private fun dayKey(iso: String?): String {
    val zone = java.time.ZoneId.of("Asia/Kolkata")
    return runCatching { java.time.OffsetDateTime.parse(iso).atZoneSameInstant(zone).toLocalDate().toString() }
        .recoverCatching { java.time.Instant.parse(iso).atZone(zone).toLocalDate().toString() }
        .getOrDefault(iso?.take(10).orEmpty())
}

/** "Today · Tue 10 Nov", "Yesterday · Mon 9 Nov", else "Sun 8 Nov" — uppercased by SectionLabel. */
@Composable
private fun dayHeader(iso: String?): String {
    val zone = java.time.ZoneId.of("Asia/Kolkata")
    val day = runCatching { java.time.OffsetDateTime.parse(iso).atZoneSameInstant(zone).toLocalDate() }
        .recoverCatching { java.time.Instant.parse(iso).atZone(zone).toLocalDate() }.getOrNull()
    val today = java.time.LocalDate.now(zone)
    return when (day) {
        today -> stringResource(R.string.cust_oh_today, shortDay(iso))
        today.minusDays(1) -> stringResource(R.string.cust_oh_yesterday, shortDay(iso))
        else -> shortDay(iso)
    }
}
