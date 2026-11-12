package com.neerly.mobile.feature.driver

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.neerly.mobile.R
import com.neerly.mobile.core.design.*
import java.math.BigDecimal

/** The day heading: "Today", "Yesterday", else "Mon 9 Nov". */
@Composable
internal fun dayTitle(date: String): String = dayWord(date)?.let { stringResource(it) } ?: shortDay(date)

@Composable
internal fun failReasonText(reason: String?): String = when (reason) {
    "NOT_HOME" -> stringResource(R.string.drv_reason_not_home)
    "WRONG_ADDRESS" -> stringResource(R.string.drv_reason_wrong_address)
    "REFUSED" -> stringResource(R.string.drv_reason_refused)
    "UNSAFE" -> stringResource(R.string.drv_reason_unsafe)
    else -> stringResource(R.string.drv_reason_other)
}

/** "cash ₹460 collected" / "paid online" / "Not delivered · No one home" / "Cancelled". */
@Composable
internal fun pastOutcomeLine(d: PastDrop): String = when (d.outcome) {
    "NOT_DELIVERED" -> stringResource(R.string.drv_past_not_delivered, failReasonText(d.failReason))
    "CANCELLED" -> stringResource(R.string.drv_past_cancelled)
    else -> when (d.payment) {
        "CASH" -> stringResource(R.string.drv_past_cash_collected, d.cashCollected.rupeesWhole())
        "PART_PAID" -> stringResource(R.string.drv_past_part_paid, d.cashCollected.rupeesWhole())
        "UPI_AT_DOOR" -> stringResource(R.string.drv_past_upi_door)
        "NOT_COLLECTED" -> stringResource(R.string.drv_past_no_cash)
        else -> stringResource(R.string.drv_paid_online_lower)
    }
}

/**
 * DRoute's finished row: ticked circle, "Rahul V. · Road No. 5" struck through, the order
 * and how it was paid, the time at the right. Tapping opens the drop.
 */
@Composable
internal fun PastDropRow(d: PastDrop, onOpen: () -> Unit, showPay: Boolean = false) {
    val delivered = d.outcome == "DELIVERED"
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onOpen).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(32.dp).background(if (delivered) NeerlyColors.OkSoft else NeerlyColors.Ink100, CircleShape),
            contentAlignment = Alignment.Center) {
            Text(if (delivered) "✓" else "–", color = if (delivered) NeerlyColors.Ok else NeerlyColors.Ink600, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Column(Modifier.weight(1f)) {
            Text(listOfNotNull(d.customerName, d.area).joinToString(" · "), fontSize = 16.sp, fontWeight = FontWeight.Bold,
                color = NeerlyColors.Ink600, textDecoration = if (showPay) null else TextDecoration.LineThrough,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            val extras = buildList {
                add(d.orderNumber); add(pastOutcomeLine(d))
                d.tip?.takeIf { it.signum() > 0 }?.let { add(stringResource(R.string.drv_past_tip, it.rupeesWhole())) }
                if (showPay && d.emptiesExpected > 0) add(stringResource(R.string.drv_past_empties, d.emptiesCollected, d.emptiesExpected))
            }
            Text(extras.joinToString(" · "), fontSize = 14.sp, color = NeerlyColors.Ink700, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(clockOf(d.endedAt)?.substringBefore(' ') ?: "", fontSize = 15.sp, color = NeerlyColors.Ink700)
            if (showPay) Text(d.yourPay.rupees(), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
        }
    }
}

/** "Past drops": every finished drop, by day, with filter chips; more load as you scroll. */
@Composable
fun DriverPastDropsScreen(onBack: () -> Unit, onOpen: (String) -> Unit, vm: DriverPastDropsViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    BoondhPage(title = stringResource(R.string.drv_past_drops), onBack = onBack) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL" to R.string.drv_past_filter_all, "DELIVERED" to R.string.drv_past_filter_delivered,
                    "NOT_DELIVERED" to R.string.drv_past_filter_not).forEach { (key, label) ->
                    ChoiceChip(selected = s.filter == key, onClick = { vm.setFilter(key) }, label = stringResource(label))
                }
            }
        }
        s.onlyDay?.let { day -> item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.drv_past_only_day, dayTitle(day)), fontSize = 14.sp, color = NeerlyColors.Ink700, modifier = Modifier.weight(1f))
                TextButton(onClick = vm::showAllDays, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.drv_past_show_all), fontSize = 15.sp) }
            }
        } }
        when {
            s.loading -> item { LoadState(true, null, {}) }
            s.error != null && s.rows.isEmpty() -> item { LoadState(false, s.error, vm::reload) }
            s.rows.isEmpty() -> item { LoadState(false, null, {},
                if (s.filter == "ALL") stringResource(R.string.drv_past_none) else stringResource(R.string.drv_past_none_filter),
                if (s.filter == "ALL") stringResource(R.string.drv_past_none_body) else null) }
            else -> {
                s.groups.forEach { g ->
                    item(key = "h-${g.date}") {
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                            Text(dayTitle(g.date), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900, modifier = Modifier.weight(1f))
                            val drops = pluralStringResource(R.plurals.drv_drops_n, g.drops, g.drops)
                            Text(stringResource(R.string.drv_past_day_totals, drops, g.earned.rupees()), fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold, color = NeerlyColors.Ink700)
                        }
                    }
                    item(key = "d-${g.date}") {
                        BoondhCard {
                            g.rows.forEachIndexed { i, d ->
                                if (i > 0) HorizontalDivider(color = NeerlyColors.Ink200)
                                PastDropRow(d, onOpen = { onOpen(d.orderId) }, showPay = true)
                            }
                        }
                    }
                }
                item(key = "end") {
                    if (s.hasMore) {
                        LaunchedEffect(s.rows.size) { vm.loadMore() }
                        LoadState(true, null, {})
                    } else s.error?.let { Notice(it, Tone.Bad) }
                }
            }
        }
    }
}

/** One finished drop, read-only: what, when, the door photo, the cash and your pay. */
@Composable
fun DriverPastDropScreen(onBack: () -> Unit, vm: DriverPastDropViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    val d = s.detail
    var photo by remember { mutableStateOf<String?>(null) }
    BoondhPage(title = d?.row?.orderNumber ?: stringResource(R.string.drv_past_drops), onBack = onBack,
        subtitle = d?.let { listOfNotNull(it.row.customerName, it.row.area, it.row.shopName).joinToString(" · ") }) {
        if (d == null) { item { LoadState(s.loading, s.error, vm::load) }; return@BoondhPage }
        val r = d.row
        item {
            Pill(when (r.outcome) { "DELIVERED" -> stringResource(R.string.drv_pd_delivered_pill)
                    "CANCELLED" -> stringResource(R.string.drv_past_cancelled)
                    else -> stringResource(R.string.drv_past_not_delivered, failReasonText(r.failReason)) },
                if (r.outcome == "DELIVERED") Tone.Ok else Tone.Warn)
        }
        item { BoondhCard {
            SectionLabel(stringResource(R.string.drv_pd_items))
            d.items.forEach { InfoRow(it.name, trailing = "× ${it.quantity}") }
        } }
        item { BoondhCard {
            SectionLabel(stringResource(R.string.drv_pd_times))
            d.acceptedAt?.let { InfoRow(stringResource(R.string.drv_pd_accepted), trailing = clockOf(it)) }
            d.pickedUpAt?.let { InfoRow(stringResource(R.string.drv_pd_picked), trailing = clockOf(it)) }
            d.arrivedAt?.let { InfoRow(stringResource(R.string.drv_pd_arrived), trailing = clockOf(it)) }
            d.deliveredAt?.let { InfoRow(stringResource(R.string.drv_pd_delivered), trailing = clockOf(it)) }
            d.failedAt?.let { InfoRow(stringResource(R.string.drv_pd_failed), trailing = clockOf(it)) }
            d.cancelledAt?.let { InfoRow(stringResource(R.string.drv_past_cancelled), trailing = clockOf(it)) }
            when (d.handOver) {
                "CODE" -> Text(stringResource(R.string.drv_pd_code_ok), fontSize = 14.sp, color = NeerlyColors.Ok, fontWeight = FontWeight.SemiBold)
                "SHOP" -> Text(stringResource(R.string.drv_pd_code_shop), fontSize = 14.sp, color = NeerlyColors.Warn, fontWeight = FontWeight.SemiBold)
            }
            d.failNote?.let { Text(stringResource(R.string.drv_quote, it), fontSize = 14.sp, color = NeerlyColors.Ink700) }
        } }
        (d.doorPhotoKey ?: d.failPhotoKey)?.let { key -> item {
            BoondhCard(onClick = { photo = key }) {
                InfoRow(if (d.doorPhotoKey != null) stringResource(R.string.drv_pd_photo) else stringResource(R.string.drv_pd_gate_photo),
                    stringResource(R.string.drv_pd_tap_photo), onClick = { photo = key })
            }
        } }
        if (r.outcome == "DELIVERED") item { BoondhCard {
            SectionLabel(stringResource(R.string.drv_pd_cash))
            InfoRow(pastOutcomeLine(r).replaceFirstChar { it.uppercase() }, trailing = r.cashCollected.takeIf { it.signum() > 0 }?.rupees())
            d.cashConfirmedByShop?.let {
                Text(if (it) stringResource(R.string.drv_pd_cash_confirmed) else stringResource(R.string.drv_pd_cash_pending),
                    fontSize = 14.sp, color = if (it) NeerlyColors.Ok else NeerlyColors.Warn)
            }
            if (r.emptiesExpected > 0) {
                HorizontalDivider(color = NeerlyColors.Ink200)
                InfoRow(stringResource(R.string.drv_pd_empties), d.emptiesShortReason?.let { reason -> SHORT_REASONS.toMap()[reason]?.let { stringResource(it) } },
                    trailing = stringResource(R.string.drv_past_empties, r.emptiesCollected, r.emptiesExpected))
            }
        } }
        item { BoondhCard {
            SectionLabel(stringResource(R.string.drv_pd_pay))
            if (d.tripPay.signum() > 0) InfoRow(stringResource(R.string.drv_pd_trip_pay), trailing = d.tripPay.rupees())
            if (d.failedTripPay.signum() > 0) InfoRow(stringResource(R.string.drv_pd_failed_pay), trailing = d.failedTripPay.rupees())
            if (r.bonus.signum() > 0) InfoRow(d.bonusReason ?: stringResource(R.string.drv_bonus), trailing = stringResource(R.string.drv_plus_amount, r.bonus.rupees()))
            r.tip?.takeIf { it.signum() > 0 }?.let { InfoRow(stringResource(R.string.drv_pd_tip), trailing = it.rupees()) }
            HorizontalDivider(color = NeerlyColors.Ink200)
            InfoRow(stringResource(R.string.drv_pd_total), trailing = r.yourPay.rupees())
        } }
        item { Text(stringResource(R.string.drv_pd_private), fontSize = 13.sp, color = NeerlyColors.Ink600) }
    }
    photo?.let { MediaPhotoViewer(it) { photo = null } }
}
