package com.neerly.mobile.feature.order

import com.neerly.mobile.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.neerly.mobile.core.design.NeerlyColors
import com.neerly.mobile.core.design.NeerlyRadius
import com.neerly.mobile.core.design.NeerlySpacing
import com.neerly.mobile.core.design.OfflineBanner
import com.neerly.mobile.core.design.OfflineCapabilityCard
import com.neerly.mobile.core.design.OrderTrackingSkeleton
import com.neerly.mobile.core.design.StaleDataStamp
import com.neerly.mobile.core.util.asRupees

/**
 * Live tracking — vertical timeline of status events.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderTrackingScreen(
    onBack: () -> Unit,
    onRateOrder: (orderId: String, orderNumber: String) -> Unit,
    onFileComplaint: (String) -> Unit,
    onCancel: (String) -> Unit = {},
    /** Board DeliveryFailed: "time" (try again later) or "place" (somewhere else). */
    onRedeliver: (orderId: String, mode: String) -> Unit = { _, _ -> },
    onOpenOrder: (String) -> Unit = {},
    /** Board NoVendor: no shop took it — same order, other shops. */
    onOtherShops: (orderId: String) -> Unit = {},
    onOrderAgain: () -> Unit = {},
    onWallet: () -> Unit = {},
    onRefunds: () -> Unit = {},
    onInvoice: (String) -> Unit = {},
    onPhoto: (String) -> Unit = {},
    vm: OrderTrackingViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsState()
    val online by vm.isOnline.collectAsState()
    com.neerly.mobile.core.util.OnLiveChange({ it.orderId == null || it.orderId == state.order?.id }) { vm.refresh() }
    // Back from the try-again or cancel screens: a failed drop the customer just re-booked still
    // offered "choose what happens next" until the screen was reopened.
    com.neerly.mobile.core.design.OnReturn(vm::refresh)
    val order = state.order
    val t = state.tracking
    // Board 15: the heading is the one thing the customer wants to know right now.
    val cantShow = stringResource(R.string.cust_tr_cant_show)
    val headline = when (order?.status) {
        null -> stringResource(R.string.cust_tr_your_order)
        "PLACED", "VENDOR_ASSIGNED", "VENDOR_REJECTED" -> stringResource(R.string.cust_home_finding_shop)
        "VENDOR_ACCEPTED", "PREPARING" -> stringResource(R.string.cust_tr_getting_ready)
        // Ride-hailing header: "Ravi is 6 min away" once the road ETA is known.
        "DISPATCHED", "ARRIVING" -> t?.driverName?.substringBefore(' ')?.let { name ->
            val eta = t.etaSeconds
            when {
                eta == null -> stringResource(R.string.cust_tr_driver_on_way, name)
                eta < 60 || (t.routeDistanceMeters ?: Int.MAX_VALUE) < 80 -> stringResource(R.string.cust_tr_driver_arriving_now, name)
                else -> ((eta + 59) / 60).toInt().let { m -> androidx.compose.ui.res.pluralStringResource(R.plurals.cust_tr_driver_min_away, m, m, name) }
            }
        } ?: stringResource(R.string.cust_home_on_the_way)
        "DELIVERED" -> stringResource(R.string.cust_tr_delivered)
        "CANCELLED" -> stringResource(R.string.cust_tr_cancelled)
        // Failed before any driver means no shop took it, not a missed drop.
        else -> if (order.status == "FAILED" && order.driverId == null) stringResource(R.string.cust_end_title_no_shop)
            else stringResource(R.string.cust_tr_failed)
    }
    // User designs: waiting for the shop to accept, and the ended-order page. A failed drop
    // still waiting for the customer's choice keeps the DeliveryFailed card below.
    if (order != null && online) {
        val awaitingChoice = order.status == "FAILED" && order.failedDelivery?.state in setOf("AWAITING", "DISPUTED")
        if (order.status in OrderTrackingViewModel.SEARCHING) {
            WaitingForShop(order, state.deliveryCode, t?.shopPhone, state.routing, onBack,
                onCancel = { onCancel(order.id) }, onHelp = { onFileComplaint(order.id) }, shopCard = state.shop)
            return
        }
        // User design v91: once a driver has it, the map fills the screen under a sheet.
        if (order.status in OrderTrackingViewModel.IN_FLIGHT && t != null) {
            LiveTrackingPage(order, t, state.deliveryCode, state.codeRequesting, vm::requestNewDeliveryCode,
                onBack = onBack, onHelp = { onFileComplaint(order.id) }, onCancel = { onCancel(order.id) })
            return
        }
        // No shop took it (failed before any driver) keeps the existing "See other shops" state.
        val noShop = order.status == "FAILED" && order.driverId == null
        if (order.status in OrderTrackingViewModel.TERMINAL && !awaitingChoice && !noShop) {
            var photo by remember { mutableStateOf<String?>(null) }
            EndedOrderPage(order, state.timeline, state.reviewed, onBack,
                onOrderAgain = { if (vm.reorder()) onOrderAgain() }, onWallet = onWallet, onRefunds = onRefunds,
                onHelp = { onFileComplaint(order.id) }, onIWasHome = { onFileComplaint(order.id) },
                onRate = { onRateOrder(order.id, order.vendorName ?: order.orderNumber) }, onInvoice = { onInvoice(order.id) },
                onPhoto = { key -> photo = key; onPhoto(key) })
            // The driver's gate/door photo from the timeline, full screen.
            photo?.let { com.neerly.mobile.core.design.MediaPhotoViewer(it) { photo = null } }
            return
        }
    }
    Column(Modifier.fillMaxSize().background(NeerlyColors.Canvas)) {
        if (!online) OfflineBanner(onRetry = vm::refresh)
        com.neerly.mobile.core.design.BoondhPage(
            title = headline, onBack = onBack, backLabel = stringResource(R.string.cust_tr_back_orders),
            subtitle = order?.let { stringResource(R.string.cust_tr_subtitle, it.orderNumber, it.totalAmount.asRupees()) }
        ) {
            if (state.loading && order == null) { item { OrderTrackingSkeleton() }; return@BoondhPage }
            if (order == null) { item { com.neerly.mobile.core.design.LoadState(false, state.error ?: cantShow, vm::refresh) }; return@BoondhPage }
            if (!online) state.lastUpdatedLabel?.let { l -> item { StaleDataStamp(l) } }
            // Board Offline: reassure first — the order doesn't stop because the phone lost signal.
            if (!online && order.status !in OrderTrackingViewModel.TERMINAL) item {
                com.neerly.mobile.core.design.Notice(
                    t?.driverName?.takeIf { order.status in OrderTrackingViewModel.IN_FLIGHT }
                        ?.let { stringResource(R.string.cust_tr_offline_still_coming_driver, it.substringBefore(' ')) }
                        ?: stringResource(R.string.cust_tr_offline_still_coming),
                    com.neerly.mobile.core.design.Tone.Info)
            }
            if (order.status !in OrderTrackingViewModel.TERMINAL) item {
                DeliveryCodeCard(state.deliveryCode, state.codeRequesting, state.codeError, vm::requestNewDeliveryCode)
            }
            if (order.status in OrderTrackingViewModel.IN_FLIGHT && t != null && com.neerly.mobile.BuildConfig.MAPS_ENABLED) item { OrderLiveMap(t) }
            item { StatusSteps(order.status) }
            if (t?.driverName != null) item {
                com.neerly.mobile.core.design.BoondhCard {
                    com.neerly.mobile.core.design.InfoRow(t.driverName!!, listOfNotNull(
                        t.deliveriesWithCustomer?.takeIf { it > 0 }?.let { n -> androidx.compose.ui.res.pluralStringResource(R.plurals.cust_tr_delivered_times, n, n) },
                        t.vehicle, t.driverPhoneMask).joinToString(" · "))
                }
            }
            if (t != null && (t.driverPhone != null || t.shopPhone != null)) item {
                androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    com.neerly.mobile.core.design.CallButton(t.driverPhone, stringResource(R.string.cust_call_driver))
                    com.neerly.mobile.core.design.CallButton(t.shopPhone, stringResource(R.string.cust_call_shop))
                }
            }
            when (order.status) {
                "DELIVERED" -> item {
                    if (state.reviewed) Text(stringResource(R.string.cust_tr_rated), fontSize = 14.sp, color = NeerlyColors.Ink600)
                    else com.neerly.mobile.core.design.PrimaryButton(stringResource(R.string.cust_tr_rate), { onRateOrder(order.id, order.vendorName ?: order.orderNumber) })
                }
                "FAILED", "CANCELLED" -> item {
                    val failed = order.failedDelivery
                    if (order.status == "FAILED" && failed != null)
                        com.neerly.mobile.feature.order.redeliver.FailedDeliveryCard(order, failed,
                            shopName = order.vendorName ?: stringResource(R.string.cust_the_shop),
                            onTryAgain = { onRedeliver(order.id, "time") }, onElsewhere = { onRedeliver(order.id, "place") },
                            onOpenOrder = onOpenOrder, onChanged = vm::refresh)
                    else {
                        EndedCard(order.status, order.paymentMethod, orderMoneyLine(order))
                        // Failed before any driver had it = no shop said yes (board NoVendor).
                        if (order.status == "FAILED" && order.driverId == null) {
                            Spacer(Modifier.height(NeerlySpacing.x3))
                            com.neerly.mobile.core.design.PrimaryButton(stringResource(R.string.cust_nv_see_others), { onOtherShops(order.id) })
                        }
                    }
                }
            }
            if (!online) item { OfflineCapabilityCard(Modifier.fillMaxWidth()) }
            // Board Tracking: "Need help?" and "Cancel order" as an equal pair at the bottom.
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    com.neerly.mobile.core.design.SecondaryButton(stringResource(R.string.cust_tr_need_help_short), { onFileComplaint(order.id) },
                        modifier = Modifier.weight(1f), color = NeerlyColors.Ink900)
                    if (order.status !in OrderTrackingViewModel.TERMINAL && order.status != "DELIVERED")
                        com.neerly.mobile.core.design.SecondaryButton(stringResource(R.string.cust_tr_cancel), { onCancel(order.id) },
                            modifier = Modifier.weight(1f), color = NeerlyColors.Ink900)
                }
            }
        }
    }
}

/** Confirmed → Packed → On the way → At your door, as on the board. */
@Composable
private fun StatusSteps(current: String) {
    val steps = listOf(stringResource(R.string.cust_tr_step_confirmed), stringResource(R.string.cust_tr_step_packed), stringResource(R.string.cust_tr_step_on_way), stringResource(R.string.cust_tr_step_door))
    val idx = when (current) {
        "PLACED", "VENDOR_ASSIGNED", "VENDOR_REJECTED" -> -1
        "VENDOR_ACCEPTED" -> 0
        "PREPARING" -> 1
        "DISPATCHED" -> 2
        "ARRIVING", "DELIVERED" -> 3
        else -> -1
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEachIndexed { i, label ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                    .background(if (i <= idx) NeerlyColors.CustomerPrimary else NeerlyColors.Ink200))
                Text(label, fontSize = 12.sp, fontWeight = if (i == idx) FontWeight.Bold else FontWeight.Normal,
                    color = if (i <= idx) NeerlyColors.Ink900 else NeerlyColors.Ink600)
            }
        }
    }
}

@Composable
private fun DeliveryCodeCard(code: String?, requesting: Boolean, error: String?, onRequest: () -> Unit) {
    // Board Tracking: navy card, "Delivery code / Tell the driver at the door", digits in tiles.
    Column(Modifier.fillMaxWidth().background(NeerlyColors.CustomerDark, RoundedCornerShape(NeerlyRadius.md))
        .padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            Text(stringResource(R.string.cust_tr_code_title), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Paper)
            Text(if (code != null) stringResource(R.string.cust_tr_code_tell) else stringResource(R.string.cust_tr_code_missing),
                fontSize = 14.sp, color = com.neerly.mobile.core.design.Boondh.MutedOnNavy)
        }
        if (code != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = code.toCharArray().joinToString(" ") }) {
                code.forEach { c ->
                    Box(Modifier.weight(1f).heightIn(min = 56.dp).background(NeerlyColors.Paper, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                        Text(c.toString(), fontSize = 28.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                    }
                }
            }
        } else {
            OutlinedButton(onClick = onRequest, enabled = !requesting, modifier = Modifier.heightIn(min = 48.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, com.neerly.mobile.core.design.Boondh.MutedOnNavy)) {
                Text(if (requesting) stringResource(R.string.cust_tr_code_getting) else stringResource(R.string.cust_tr_code_get),
                    color = NeerlyColors.Paper, fontWeight = FontWeight.SemiBold)
            }
        }
        error?.let { Text(it, fontSize = 13.sp, color = NeerlyColors.ErrSoft) }
    }
}

@Composable
private fun EndedCard(status: String, paymentMethod: String?, money: String) {
    // The money line is the server's truth (refunded / on its way / nothing charged); a
    // failed order adds what to do next.
    val (title, body) = if (status == "FAILED") {
        stringResource(R.string.cust_tr_failed_title) to stringResource(R.string.cust_tr_failed_next, money)
    } else {
        stringResource(R.string.cust_tr_cancelled_title) to money
    }
    Surface(
        color = NeerlyColors.ErrSoft,
        shape = RoundedCornerShape(NeerlyRadius.md),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(NeerlySpacing.x4)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.Err)
            Spacer(Modifier.height(4.dp))
            Text(body, fontSize = 13.sp, color = NeerlyColors.Ink700)
        }
    }
}
