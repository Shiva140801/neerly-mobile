package com.neerly.mobile.feature.vendor.orders

import com.neerly.mobile.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neerly.mobile.core.design.*
import com.neerly.mobile.core.util.userMessage
import com.neerly.mobile.data.repo.VendorRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class OfferStage { Offer, Declining, Accepted, Declined, TimedOut, Withdrawn }

/** Board V19 reasons — what the shop picks is what the server gets as the reject reason. */
enum class DeclineReason(@androidx.annotation.StringRes val label: Int, /** What the server records — kept in English. */ val serverText: String) {
    Busy(R.string.vend_decline_busy, "All my drivers are out"), Stock(R.string.vend_decline_stock, "Out of one of the items"),
    Far(R.string.vend_decline_far, "Too far for us today"), Closing(R.string.vend_decline_closing, "Closing soon"),
    Other(R.string.vend_decline_other, "Something else")
}

data class NewOrderUiState(
    val order: VendorOrderView? = null,
    val stage: OfferStage = OfferStage.Offer,
    val reason: DeclineReason? = null,
    val otherText: String = "",
    val pausedUntil: String? = null,
    val working: Boolean = false,
    val error: String? = null,
    /** Offers this shop let run out in the last 7 days (board V20), once known. */
    val missedThisWeek: Long? = null,
    /** The order's status once declined: VENDOR_ASSIGNED (another shop has it) or FAILED (none could take it). */
    val afterDecline: String? = null
) {
    val canDecline get() = reason != null && (reason != DeclineReason.Other || otherText.isNotBlank()) && !working
}

@HiltViewModel
class VendorNewOrderViewModel @Inject constructor(
    private val ops: VendorOpsApi,
    private val repo: VendorRepository,
    val alertPrefs: VendorAlertPrefsStore,
    saved: SavedStateHandle,
    private val strings: com.neerly.mobile.core.util.Strings
) : ViewModel() {
    private val orderId: String = saved["orderId"] ?: error("orderId required")
    private val _state = MutableStateFlow(NewOrderUiState())
    val state = _state.asStateFlow()

    init {
        // "Can't take" on the ring screen or the notification opens the reason sheet directly.
        if (com.neerly.mobile.push.PendingDecline.take(orderId)) _state.value = _state.value.copy(stage = OfferStage.Declining)
        load()
        viewModelScope.launch {
            runCatching { ops.dashboard().missedOffersLast7d }.onSuccess { _state.value = _state.value.copy(missedThisWeek = it) }
        }
    }

    /** While the alert rings, re-check every few seconds so a cancelled order stops it at once. */
    suspend fun watchWhileRinging() {
        while (_state.value.stage == OfferStage.Offer || _state.value.stage == OfferStage.Declining) {
            kotlinx.coroutines.delay(RECHECK_MS)
            load().join()
        }
    }

    fun load() = viewModelScope.launch {
        runCatching { ops.order(orderId) }
            .onSuccess { o ->
                val st = _state.value.stage
                val open = st == OfferStage.Offer || st == OfferStage.Declining || st == OfferStage.TimedOut
                _state.value = _state.value.copy(order = o,
                    stage = when {
                        // The customer cancelled while it was ringing — not a miss.
                        o.status == "CANCELLED" && open -> OfferStage.Withdrawn
                        o.status != "VENDOR_ASSIGNED" && st == OfferStage.Offer -> OfferStage.TimedOut
                        else -> st
                    })
            }
            // A 404 here means the offer moved on to another shop.
            .onFailure { _state.value = _state.value.copy(stage = OfferStage.TimedOut) }
    }

    /** Clock hit zero: check with the server before saying it's gone. */
    fun expired() {
        if (_state.value.stage == OfferStage.Offer || _state.value.stage == OfferStage.Declining) {
            _state.value = _state.value.copy(stage = OfferStage.TimedOut)
            load()
        }
    }

    fun accept() {
        _state.value = _state.value.copy(working = true, error = null)
        viewModelScope.launch {
            runCatching { repo.accept(orderId) }
                .onSuccess { _state.value = _state.value.copy(working = false, stage = OfferStage.Accepted) }
                .onFailure { _state.value = _state.value.copy(working = false,
                    error = it.userMessage(context = "accept order", fallback = strings.get(R.string.vend_err_accept))); load() }
        }
    }

    fun startDecline() { _state.value = _state.value.copy(stage = OfferStage.Declining) }
    fun keep() { _state.value = _state.value.copy(stage = OfferStage.Offer) }
    fun pick(r: DeclineReason) { _state.value = _state.value.copy(reason = r) }
    fun other(t: String) { _state.value = _state.value.copy(otherText = t.take(200)) }

    fun decline() {
        val s = _state.value
        val r = s.reason ?: return
        val text = if (r == DeclineReason.Other) s.otherText.trim() else r.serverText
        _state.value = s.copy(working = true, error = null)
        viewModelScope.launch {
            runCatching { repo.reject(orderId, text) }
                .onSuccess { out -> _state.value = _state.value.copy(working = false, stage = OfferStage.Declined, afterDecline = out.status) }
                .onFailure { _state.value = _state.value.copy(working = false,
                    error = it.userMessage(context = "decline order", fallback = strings.get(R.string.vend_err_decline))) }
        }
    }

    /** "Pause 1 hour" on V19 — stops new offers; this one can still be taken. */
    fun pauseHour() {
        _state.value = _state.value.copy(working = true, error = null)
        viewModelScope.launch {
            runCatching { repo.emergencyClose(1, "Busy — paused from a new order") }
                .onSuccess { _state.value = _state.value.copy(working = false, pausedUntil = it.pausedUntil ?: "") }
                .onFailure { _state.value = _state.value.copy(working = false,
                    error = it.userMessage(context = "pause orders", fallback = strings.get(R.string.vend_err_pause))) }
        }
    }

    companion object {
        const val RECHECK_MS = 5_000L
    }
}

/** Boards V10 (new order, rings for 3 minutes), V19 (decline) and V20 (time ran out). */
@Composable
fun VendorNewOrderScreen(
    onDone: () -> Unit,
    onAccepted: (String) -> Unit,
    onAlertSettings: () -> Unit = {},
    onCatalog: () -> Unit = {},
    onCloseForHours: () -> Unit = {},
    vm: VendorNewOrderViewModel = hiltViewModel()
) {
    val s by vm.state.collectAsState()
    val context = LocalContext.current
    val player = remember { AlertPlayer(context.applicationContext) }
    val ringing = s.stage == OfferStage.Offer && s.order?.status == "VENDOR_ASSIGNED"
    DisposableEffect(ringing) {
        if (ringing) player.start(vm.alertPrefs.load())
        onDispose { player.stop() }
    }
    LaunchedEffect(s.stage) { if (s.stage == OfferStage.Accepted) s.order?.let { onAccepted(it.id) } }
    val left by rememberSecondsLeft(s.order?.acceptDeadlineAt)
    LaunchedEffect(left) { if (left == 0L) vm.expired() }
    LaunchedEffect(Unit) { vm.watchWhileRinging() }

    val o = s.order
    // Only Today opens the next offer. Left on "Declined" or "Withdrawn", the shop never saw
    // the order that came in behind it (push may be late or off) — go back by itself.
    if (s.stage == OfferStage.Declined || s.stage == OfferStage.Withdrawn) {
        LaunchedEffect(s.stage) { kotlinx.coroutines.delay(4_000); onDone() }
    }
    when (s.stage) {
        OfferStage.TimedOut -> TimedOut(o, s.missedThisWeek, onAlertSettings, onDone)
        OfferStage.Withdrawn -> BoondhPage(stringResource(R.string.vend_withdrawn_title),
            subtitle = o?.let { stringResource(R.string.vend_withdrawn_sub, it.customerFirstName, it.orderNumber) },
            footer = { PrimaryButton(stringResource(R.string.vend_back_to_today), onDone) }) {}
        // Say what really happened: it went to another shop, no shop could take it, or (unknown) we're looking.
        OfferStage.Declined -> BoondhPage(stringResource(R.string.vend_declined_title), subtitle = stringResource(when (s.afterDecline) {
                "VENDOR_ASSIGNED" -> R.string.vend_declined_sub
                "FAILED" -> R.string.vend_declined_sub_none
                else -> R.string.vend_declined_sub_looking
            }),
            footer = { PrimaryButton(stringResource(R.string.vend_back_to_today), onDone) }) {}
        OfferStage.Declining -> Decline(s, vm, onCatalog, onCloseForHours)
        else -> OfferRing(o, left, s, vm)
    }
}

/**
 * Board VNewOrder: a navy full screen while it rings — the countdown ring, "7 jars, 2.3 km
 * away", the bill on a paper card ending in "You earn", amber Accept and a quiet "Can't take".
 */
@Composable
private fun OfferRing(o: VendorOrderView?, left: Long?, s: NewOrderUiState, vm: VendorNewOrderViewModel) {
    val windowSec = com.neerly.mobile.data.config.LocalAppConfig.current.vendorAcceptWindowSec.coerceAtLeast(1)
    Column(Modifier.fillMaxSize().background(NeerlyColors.CustomerDark).statusBarsPadding().navigationBarsPadding()
        .padding(horizontal = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(28.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.vend_new_order_caps), fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp,
                    color = Color.White, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Assertive })
                o?.let { Text(it.orderNumber, fontSize = 14.sp, color = Boondh.MutedOnNavy) }
            }
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                val secs = (left ?: windowSec.toLong()).coerceAtLeast(0)
                val frac = (secs.toFloat() / windowSec).coerceIn(0f, 1f)
                val mins = (secs / 60).toInt(); val rest = (secs % 60).toInt()
                // "1 minute 11 seconds", not "1 minutes 11 seconds".
                val clockCd = stringResource(R.string.vend_ring_left_cd,
                    androidx.compose.ui.res.pluralStringResource(R.plurals.vend_ring_min_n, mins, mins),
                    androidx.compose.ui.res.pluralStringResource(R.plurals.vend_ring_sec_n, rest, rest))
                Box(Modifier.size(112.dp).semantics { contentDescription = clockCd }, contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 9.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        val inset = stroke.width / 2
                        val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke.width, size.height - stroke.width)
                        val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                        drawArc(Color.White.copy(alpha = 0.16f), 0f, 360f, false, topLeft, arcSize, style = stroke)
                        drawArc(Boondh.Amber, -90f, -360f * frac, false, topLeft, arcSize, style = stroke)
                    }
                    Text(if (left != null) mmss(secs) else "–:––", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
                        fontSize = 30.sp, color = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    if (o != null) {
                        val what = if (o.jarsGoingOut > 0) pluralStringResource(R.plurals.vend_n_jars, o.jarsGoingOut, o.jarsGoingOut)
                            else { val n = o.items.sumOf { it.quantity }; pluralStringResource(R.plurals.vend_n_items, n, n) }
                        Text(o.distanceKm?.let { stringResource(R.string.vend_ring_head_km, what, com.neerly.mobile.core.util.kmNumber(it)) } ?: what,
                            fontFamily = FontFamily.Serif, fontSize = 24.sp, lineHeight = 29.sp, color = Color.White)
                    }
                    val mins = (windowSec + 59) / 60
                    Text(pluralStringResource(R.plurals.vend_ring_minutes_to_accept, mins, mins), fontSize = 15.sp, color = Boondh.MutedOnNavy)
                }
            }
            Spacer(Modifier.height(24.dp))
            if (o == null) LoadState(true, null, {}) else RingBill(o)
            o?.notes?.let { n -> Spacer(Modifier.height(12.dp)); Notice(stringResource(R.string.vend_customer_note, n), Tone.Info) }
            Spacer(Modifier.height(16.dp))
        }
        s.error?.let { Notice(it, Tone.Bad); Spacer(Modifier.height(8.dp)) }
        Button(onClick = vm::accept, enabled = o != null && !s.working && (left ?: 1) > 0,
            colors = ButtonDefaults.buttonColors(containerColor = Boondh.Amber, contentColor = NeerlyColors.Ink900,
                disabledContainerColor = Boondh.Amber.copy(alpha = 0.5f), disabledContentColor = NeerlyColors.Ink900.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(NeerlyRadius.lg), modifier = Modifier.fillMaxWidth().height(64.dp)) {
            Icon(androidx.compose.material.icons.Icons.Filled.Check, null, Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Text(if (s.working) stringResource(R.string.vend_accepting) else stringResource(R.string.vend_accept_order), fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = vm::startDecline, enabled = !s.working, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.vend_cant_take), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** The paper card on the navy ring: who, the lines with dotted leaders, the fee, "You earn". */
@Composable
private fun RingBill(o: VendorOrderView) {
    Column(Modifier.fillMaxWidth().background(NeerlyColors.Paper, RoundedCornerShape(NeerlyRadius.lg)).padding(horizontal = 18.dp, vertical = 16.dp)) {
        Text(o.customerFirstName, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
        val area = (com.neerly.mobile.feature.driver.splitAddress(o.deliveryAddress).second ?: o.deliveryAddress).replace(Regex("[,\\s]*\\d{6}$"), "")
        val sub = listOfNotNull(area.ifBlank { null },
            o.distanceKm?.let { stringResource(R.string.vend_km, com.neerly.mobile.core.util.kmNumber(it)) },
            o.customerOrderCount?.takeIf { it > 0 }?.let { n -> if (n == 1) stringResource(R.string.vend_first_order_with_you)
                else stringResource(R.string.vend_nth_order_with_you, orderOrdinal(n)) })
        Text(sub.joinToString(" · "), fontSize = 14.sp, color = NeerlyColors.Ink600)
        bookedLine(o)?.let { Text(it, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900) }
        secondTryLine(o)?.let { Text(it, fontSize = 14.sp, color = NeerlyColors.Ink700) }
        DashedRule()
        val bill = vendorBill(o)
        o.items.forEach { RingLeader(stringResource(R.string.vend_bill_line, it.quantity, it.productName), (it.unitPrice * it.quantity.toBigDecimal()).rupees()) }
        if (bill.delivery.signum() > 0) RingLeader(stringResource(R.string.vend_bill_delivery), bill.delivery.rupees())
        if (bill.busyHour.signum() > 0) RingLeader(stringResource(R.string.vend_bill_busy), bill.busyHour.rupees())
        if (bill.boondhCut.signum() > 0) RingLeader(stringResource(R.string.vend_bill_fee_gst), stringResource(R.string.vend_minus, bill.boondhCut.rupees()), muted = true)
        DashedRule()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(stringResource(R.string.vend_bill_earn), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900, modifier = Modifier.weight(1f))
            Text(o.yourEarning.rupees(), fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 34.sp, color = NeerlyColors.Ink900)
        }
        val foot = listOfNotNull(
            o.emptiesExpected?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.vend_collect_empties, it, it) },
            stringResource(if (o.paidOnline) R.string.vend_paid_online else R.string.vend_cash_door))
        Spacer(Modifier.height(6.dp))
        if (bill.offer.signum() > 0) Text(stringResource(R.string.vend_bill_offer_note, bill.offer.rupees()), fontSize = 14.sp, color = NeerlyColors.Ink700)
        Text(foot.joinToString(" · "), fontSize = 14.sp, color = NeerlyColors.Ink600)
    }
}

@Composable
private fun RingLeader(label: String, value: String, muted: Boolean = false) {
    val c = if (muted) NeerlyColors.Ink600 else NeerlyColors.Ink900
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Bottom) {
        Text(label, fontSize = 16.sp, color = c, maxLines = 2)
        androidx.compose.foundation.Canvas(Modifier.weight(1f).padding(horizontal = 6.dp).padding(bottom = 6.dp).height(2.dp)) {
            drawLine(NeerlyColors.Ink300, androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, size.height),
                strokeWidth = 1.5f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2f, 5f)))
        }
        Text(value, fontSize = 16.sp, color = c)
    }
}

@Composable
private fun DashedRule() {
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp)) {
        drawLine(NeerlyColors.Ink300, androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.geometry.Offset(size.width, 0f),
            strokeWidth = 2f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
    }
}

/**
 * The shop's sale (deposit excluded, Boondh's promo added back), its delivery and busy-hour
 * parts, and Boondh's fee + GST. The surge used to be lumped into "Delivery" (₹25 + ₹42.50
 * read as ₹67.50 delivery), and a promo made the fee line look bigger than it was.
 */
internal data class VendorBill(
    val sale: java.math.BigDecimal,
    val delivery: java.math.BigDecimal,
    val boondhCut: java.math.BigDecimal,
    val busyHour: java.math.BigDecimal = java.math.BigDecimal.ZERO,
    val offer: java.math.BigDecimal = java.math.BigDecimal.ZERO
)

internal fun vendorBill(o: VendorOrderView): VendorBill {
    val items = o.items.fold(java.math.BigDecimal.ZERO) { acc, it -> acc + it.unitPrice * it.quantity.toBigDecimal() }
    val sale = o.orderValue - o.depositTotal + o.discount
    val delivery = o.deliveryFee ?: (sale - items - o.surgeSurcharge)
    return VendorBill(sale, delivery, sale - o.yourEarning, o.surgeSurcharge, o.discount)
}

@Composable
internal fun BillCard(o: VendorOrderView, earning: VendorOrderEarning? = null) {
    BoondhCard {
        o.items.forEach { InfoRow(stringResource(R.string.vend_bill_line, it.quantity, it.productName), null, (it.unitPrice * it.quantity.toBigDecimal()).rupees()) }
        // The jar deposit is in the customer's total but is Boondh's to hold, not the shop's
        // sale — leaving it in made the fee line read "−₹623" on a ₹195 order.
        val (sale, delivery, boondhCut, busyHour, offer) = vendorBill(o)
        if (delivery.signum() > 0) InfoRow(stringResource(R.string.vend_bill_delivery), trailing = delivery.rupees())
        if (busyHour.signum() > 0) InfoRow(stringResource(R.string.vend_bill_busy), trailing = busyHour.rupees())
        HorizontalDivider(color = NeerlyColors.Ink200)
        InfoRow(stringResource(R.string.vend_bill_sale), trailing = sale.rupees())
        if (earning != null) {
            InfoRow(stringResource(R.string.vend_bill_fee_rate, earning.commissionRate.stripTrailingZeros().toPlainString()), trailing = stringResource(R.string.vend_minus, earning.commissionAmount.rupees()))
            val gst = earning.grossAmount - earning.commissionAmount - earning.netPayable
            if (gst.signum() > 0) InfoRow(stringResource(R.string.vend_bill_gst), trailing = stringResource(R.string.vend_minus, gst.rupees()))
        } else {
            if (boondhCut.signum() > 0 && o.status != "CANCELLED") InfoRow(stringResource(R.string.vend_bill_fee_gst), trailing = stringResource(R.string.vend_minus, boondhCut.rupees()))
        }
        InfoRow(stringResource(if (o.status == "CANCELLED") R.string.vend_bill_paid else R.string.vend_bill_earn), trailing = o.yourEarning.rupees(), trailingColor = NeerlyColors.Ok)
        val jars = listOfNotNull(
            o.emptiesExpected?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.vend_collect_empties, it, it) },
            stringResource(if (o.paidOnline) R.string.vend_paid_online else R.string.vend_cash_door),
            o.depositTotal.takeIf { it.signum() > 0 }?.let { stringResource(R.string.vend_deposit_held, it.rupees()) })
        Text(jars.joinToString(" · "), fontSize = 13.sp, color = NeerlyColors.Ink600)
        if (offer.signum() > 0) Text(stringResource(R.string.vend_bill_offer_note, offer.rupees()), fontSize = 13.sp, color = NeerlyColors.Ink700)
    }
}

@Composable
private fun TimedOut(o: VendorOrderView?, missedThisWeek: Long?, onAlertSettings: () -> Unit, onDone: () -> Unit) {
    BoondhPage(
        title = stringResource(R.string.vend_timeout_title),
        subtitle = o?.let { stringResource(R.string.vend_timeout_sub_order, it.customerFirstName, it.orderNumber, it.orderValue.rupees()) }
            ?: stringResource(R.string.vend_timeout_sub),
        footer = { PrimaryButton(stringResource(R.string.vend_back_to_today), onDone) }
    ) {
        missedThisWeek?.takeIf { it > 0 }?.let { n -> item {
            InfoRow(stringResource(R.string.vend_missed_week), trailing = pluralStringResource(R.plurals.vend_n_orders, n.toInt(), n.toInt()))
        } }
        item { Notice(stringResource(R.string.vend_timeout_tip), Tone.Warn) }
        item { SecondaryButton(stringResource(R.string.vend_alert_settings), onAlertSettings) }
    }
}

@Composable
private fun Decline(s: NewOrderUiState, vm: VendorNewOrderViewModel, onCatalog: () -> Unit, onCloseForHours: () -> Unit) {
    val o = s.order
    BoondhPage(
        title = stringResource(R.string.vend_decline_title),
        subtitle = stringResource(R.string.vend_decline_sub, o?.customerFirstName ?: stringResource(R.string.vend_the_customer)),
        footer = {
            s.error?.let { Notice(it, Tone.Bad) }
            PrimaryButton(stringResource(if (s.working) R.string.vend_declining else if (s.reason == null) R.string.vend_pick_reason else R.string.vend_decline_order), vm::decline,
                enabled = s.canDecline, color = NeerlyColors.Err)
            SecondaryButton(stringResource(R.string.vend_keep_order), vm::keep, enabled = !s.working)
        }
    ) {
        o?.let { item {
            val parts = listOfNotNull(it.orderNumber,
                it.jarsGoingOut.takeIf { j -> j > 0 }?.let { j -> pluralStringResource(R.plurals.vend_n_jars, j, j) },
                it.distanceKm?.let { d -> stringResource(R.string.vend_km_away, com.neerly.mobile.core.util.kmNumber(d)) })
            Text(stringResource(R.string.vend_decline_head, parts.joinToString(" · ")),
                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink600) } }
        DeclineReason.entries.forEach { r -> item(key = r.name) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected = s.reason == r, role = Role.RadioButton, onClick = { vm.pick(r) }),
                verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = s.reason == r, onClick = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(r.label), fontSize = 16.sp, fontWeight = if (s.reason == r) FontWeight.Bold else FontWeight.Medium, color = NeerlyColors.Ink900)
            }
        } }
        when (s.reason) {
            DeclineReason.Busy -> item {
                BoondhCard {
                    val until = s.pausedUntil?.takeIf { it.isNotBlank() }?.let { runCatching { istClock(it) }.getOrDefault(it) }
                    Text(when {
                        s.pausedUntil == null -> stringResource(R.string.vend_breather)
                        until != null -> stringResource(R.string.vend_paused_until, until)
                        else -> stringResource(R.string.vend_paused)
                    }, fontSize = 14.sp, color = NeerlyColors.Ink700)
                    if (s.pausedUntil == null) SecondaryButton(stringResource(R.string.vend_pause_hour), vm::pauseHour, enabled = !s.working)
                }
            }
            DeclineReason.Stock -> item { BoondhCard(onClick = onCatalog) { InfoRow(stringResource(R.string.vend_mark_sold_out), stringResource(R.string.vend_mark_sold_out_sub)) } }
            DeclineReason.Closing -> item { BoondhCard(onClick = onCloseForHours) { InfoRow(stringResource(R.string.vend_closing_early), stringResource(R.string.vend_closing_early_sub)) } }
            DeclineReason.Other -> item {
                OutlinedTextField(s.otherText, vm::other, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.vend_tell_us)) }, minLines = 2)
            }
            else -> Unit
        }
    }
}

/** "12th" in English; other languages put the suffix in the string itself, so just the number. */
@Composable
internal fun orderOrdinal(n: Int): String {
    val lang = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language
    return if (lang == "en") englishOrdinal(n) else n.toString()
}

internal fun englishOrdinal(n: Int): String {
    val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
    return "$n$suffix"
}
