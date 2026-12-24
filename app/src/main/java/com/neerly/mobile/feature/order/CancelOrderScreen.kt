package com.neerly.mobile.feature.order

import com.neerly.mobile.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.hilt.navigation.compose.hiltViewModel
import com.neerly.mobile.core.design.*
import com.neerly.mobile.core.util.userMessage
import com.neerly.mobile.data.api.NeerlyApi
import com.neerly.mobile.data.config.LocalAppConfig
import com.neerly.mobile.data.dto.CancelOrderRequest
import com.neerly.mobile.data.dto.CancelQuote
import com.neerly.mobile.data.dto.OrderResponse
import com.neerly.mobile.data.dto.UserSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CancelUiState(
    val loading: Boolean = true,
    val order: OrderResponse? = null,
    val quote: CancelQuote? = null,
    val me: UserSummary? = null,
    val cancelling: Boolean = false,
    val cancelled: Boolean = false,
    /** When the cancel went through and the reason the customer picked — shown on the done page. */
    val cancelledAt: java.time.Instant? = null,
    val reason: String? = null,
    /** Read back after the cancel: the ended-order page tells the story from the server. */
    val timeline: com.neerly.mobile.data.dto.OrderTimelineResponse? = null,
    val error: String? = null
)

@HiltViewModel
class CancelOrderViewModel @Inject constructor(
    private val api: NeerlyApi,
    saved: SavedStateHandle,
    private val strings: com.neerly.mobile.core.util.Strings,
    private val cart: com.neerly.mobile.data.cart.CartStore
) : ViewModel() {
    private val orderId: String = checkNotNull(saved["orderId"])
    private val _state = MutableStateFlow(CancelUiState())
    val state = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            runCatching { Triple(api.order(orderId), api.cancelQuote(orderId), runCatching { api.me() }.getOrNull()) }
                .onSuccess { (o, q, me) -> _state.value = CancelUiState(loading = false, order = o, quote = q, me = me) }
                .onFailure { _state.value = CancelUiState(loading = false, error = it.userMessage("cancel quote", strings.get(R.string.cust_cx_quote_failed))) }
        }
    }

    fun cancel(reason: String) {
        _state.value = _state.value.copy(cancelling = true, error = null)
        viewModelScope.launch {
            runCatching { api.cancelOrder(orderId, CancelOrderRequest(reason)) }
                // The cancel response leaves out the shop's name; keep the one we already had.
                .onSuccess { _state.value = _state.value.copy(cancelling = false, cancelled = true,
                    order = it.copy(vendorName = it.vendorName ?: _state.value.order?.vendorName),
                    cancelledAt = java.time.Instant.now(), reason = reason)
                    readBack() }
                .onFailure { _state.value = _state.value.copy(cancelling = false,
                    error = it.userMessage("cancel", strings.get(R.string.cust_cx_failed))) }
        }
    }

    /**
     * After the cancel, the order and its timeline again: the refund row and the money state
     * are written in the same request, so the ended-order page (user design "You cancelled
     * this order") can show them. A failure keeps the local done page.
     */
    private fun readBack() {
        viewModelScope.launch {
            val shop = _state.value.order?.vendorName
            runCatching { api.order(orderId) }.onSuccess { o ->
                _state.value = _state.value.copy(order = o.copy(vendorName = o.vendorName ?: shop))
            }
            runCatching { api.orderTimeline(orderId) }.onSuccess { _state.value = _state.value.copy(timeline = it) }
        }
    }

    /** "Order again" on the done page: the same lines back in the cart. */
    fun reorder(): Boolean {
        val o = _state.value.order ?: return false
        val vendorId = o.vendorId ?: return false
        if (o.items.isEmpty()) return false
        o.items.forEachIndexed { i, it ->
            val item = com.neerly.mobile.data.cart.CartItem(productId = it.productId, productName = it.productName,
                unitPrice = it.unitPrice, quantity = it.quantity, keepContainer = it.containerMode != "TRANSFER_AND_RETURN")
            val shop = o.vendorName ?: strings.get(R.string.cust_your_shop)
            if (i == 0) cart.replaceWithNewVendor(vendorId, shop, item) else cart.addItem(vendorId, shop, item)
        }
        return true
    }
}

private val REASONS = listOf(R.string.cust_cx_r_late, R.string.cust_cx_r_mistake, R.string.cust_cx_r_address,
    R.string.cust_cx_r_elsewhere, R.string.cust_cx_r_other)

/**
 * Boards 44 (free cancel) and 68 (after pickup). The backend's quote decides which: before
 * the driver leaves it's free; after, a prepaid order keeps the trip fee. The refund line
 * says where the money goes (the customer's refund setting) and by when.
 */
@Composable
fun CancelOrderScreen(onBack: () -> Unit, onRefunds: () -> Unit, onRefundSetting: () -> Unit,
                      onOrderAgain: () -> Unit = {}, onWallet: () -> Unit = {}, onOrders: () -> Unit = onBack,
                      onHelp: (String) -> Unit = {},
                      vm: CancelOrderViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    val cfg = LocalAppConfig.current
    var reason by remember { mutableStateOf<Int?>(null) }
    val reasonText = reason?.let { stringResource(it) }
    val q = s.quote
    val o = s.order
    val toWallet = s.me?.refundDestination == "WALLET"
    val prepaid = o?.paymentMethod in setOf("UPI", "CARD", "WALLET")
    val notAllowed = stringResource(R.string.cust_cx_not_allowed)
    val destination = when {
        o?.paymentMethod == "WALLET" || toWallet -> stringResource(R.string.cust_cx_dest_wallet)
        o?.paymentMethod == "CARD" -> stringResource(R.string.cust_cx_dest_card, cfg.refundDaysMin, cfg.refundDaysMax)
        else -> stringResource(R.string.cust_cx_dest_upi, cfg.refundDaysMin, cfg.refundDaysMax)
    }

    if (s.cancelled && o != null && s.timeline != null) {
        var photo by remember { mutableStateOf<String?>(null) }
        EndedOrderPage(o, s.timeline, reviewed = false, onBack = onOrders,
            onOrderAgain = { if (vm.reorder()) onOrderAgain() }, onWallet = onWallet, onRefunds = onRefunds,
            onHelp = { onHelp(o.id) }, onIWasHome = { onHelp(o.id) }, onRate = {}, onInvoice = {},
            onPhoto = { photo = it })
        photo?.let { com.neerly.mobile.core.design.MediaPhotoViewer(it) { photo = null } }
        return
    }
    if (s.cancelled && o != null && q != null) {
        CancelledPage(s, o, q, prepaid, toWallet || o.paymentMethod == "WALLET" || o.refundMode == "WALLET", destination,
            onBack = onOrders, onOrderAgain = { if (vm.reorder()) onOrderAgain() }, onWallet = onWallet, onRefunds = onRefunds)
        return
    }
    BoondhPage(
        title = when { s.cancelled -> stringResource(R.string.cust_cx_title_done); q?.late == true -> stringResource(R.string.cust_cx_title_late); else -> stringResource(R.string.cust_cx_title) },
        onBack = onBack, backLabel = stringResource(R.string.cust_cx_back_order),
        subtitle = o?.let { if (q?.late == true) stringResource(R.string.cust_cx_sub_late, it.orderNumber) else stringResource(R.string.cust_cx_sub_early, it.orderNumber) },
        footer = if (s.loading || o == null || q == null) null else ({
            if (s.cancelled) {
                if (prepaid && q.refund.signum() > 0) PrimaryButton(stringResource(R.string.cust_cx_see_refunds), onRefunds)
                SecondaryButton(stringResource(R.string.cust_cx_back_orders), onBack)
            } else if (q.allowed && q.late) {
                // Board CancelOrderLate: the driver is already on the way, so keeping the order
                // is the main button and cancelling is the secondary, red one.
                PrimaryButton(stringResource(R.string.cust_cx_keep), onBack)
                OutlinedButton(onClick = { reasonText?.let(vm::cancel) }, enabled = reason != null && !s.cancelling,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, NeerlyColors.Ink300)) {
                    Text(when { s.cancelling -> stringResource(R.string.cust_cx_cancelling); reason == null -> stringResource(R.string.cust_cx_pick_reason)
                                prepaid -> stringResource(R.string.cust_cx_cancel_anyway, q.refund.rupees()); else -> stringResource(R.string.cust_tr_cancel) },
                        color = if (reason == null) NeerlyColors.Ink500 else NeerlyColors.Err, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            } else if (q.allowed) {
                PrimaryButton(
                    when { s.cancelling -> stringResource(R.string.cust_cx_cancelling); reason == null -> stringResource(R.string.cust_cx_pick_reason)
                           prepaid -> stringResource(R.string.cust_cx_cancel_refund, q.refund.rupees()); else -> stringResource(R.string.cust_tr_cancel) },
                    onClick = { reasonText?.let(vm::cancel) }, enabled = reason != null && !s.cancelling,
                    color = NeerlyColors.Err)
                TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.cust_cx_keep), color = NeerlyColors.CustomerPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            } else SecondaryButton(stringResource(R.string.cust_back), onBack)
        })
    ) {
        if (s.loading || o == null || q == null) { item { LoadState(s.loading, s.error, vm::load) }; return@BoondhPage }
        if (s.cancelled) {
            item {
                Notice(if (prepaid && q.refund.signum() > 0) stringResource(R.string.cust_cx_refund_on_way, q.refund.rupees(), destination)
                       else stringResource(R.string.cust_cx_done_cash), Tone.Ok)
            }
            return@BoondhPage
        }
        if (!q.allowed) { item { Notice(q.reason ?: notAllowed, Tone.Warn) }; return@BoondhPage }
        if (q.late) item {
            Text(stringResource(R.string.cust_cx_late_body),
                fontSize = 15.sp, lineHeight = 22.sp, color = NeerlyColors.Ink700)
        }
        // Late: the money comes first (board CancelOrderLate), then why.
        if (q.late) {
        if (prepaid) item {
                BoondhCard {
                    SectionLabel(stringResource(R.string.cust_cx_your_refund))
                    InfoRow(stringResource(R.string.cust_paid), trailing = o.totalAmount.rupees())
                    InfoRow(if (q.late) stringResource(R.string.cust_cx_trip_fee) else stringResource(R.string.cust_cx_fee),
                        trailing = if (q.fee.signum() > 0) stringResource(R.string.cust_minus_amount, q.fee.rupees()) else stringResource(R.string.cust_cx_zero),
                        trailingColor = if (q.fee.signum() > 0) NeerlyColors.Err else NeerlyColors.Ink900)
                    HorizontalDivider(color = NeerlyColors.Ink200)
                    InfoRow(stringResource(R.string.cust_cx_back_to_you), trailing = q.refund.rupees(), trailingColor = NeerlyColors.Ok)
                    Text(stringResource(R.string.cust_cx_goes_to, destination), fontSize = 13.sp, color = NeerlyColors.Ink600)
                    if (o.paymentMethod != "WALLET") TextButton(onClick = onRefundSetting, contentPadding = PaddingValues(0.dp), modifier = Modifier.widthIn(min = 1.dp)) {
                        Text(stringResource(R.string.cust_cx_change_dest), color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else item { Notice(stringResource(R.string.cust_cx_cash_nothing), Tone.Info) }
        }
        // Board CancelOrder: "**What happened?** — helps the shop" in sentence case, then
        // hairline-separated reason rows (one list item, so rows sit tight like the board).
        item {
            val why = stringResource(R.string.cust_cx_why)
            Column {
                Text(androidx.compose.ui.text.buildAnnotatedString {
                    val cut = why.indexOf(" — ").takeIf { it > 0 } ?: why.length
                    pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)); append(why.substring(0, cut)); pop()
                    append(why.substring(cut))
                }, fontSize = 16.sp, color = NeerlyColors.Ink600, modifier = Modifier.padding(bottom = 4.dp))
                REASONS.forEach { r ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .selectable(selected = reason == r, onClick = { reason = r }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = reason == r, onClick = null,
                            colors = RadioButtonDefaults.colors(selectedColor = NeerlyColors.CustomerPrimary, unselectedColor = NeerlyColors.Ink300))
                        Spacer(Modifier.width(8.dp)); Text(stringResource(r), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = NeerlyColors.Ink900)
                    }
                    HorizontalDivider(color = NeerlyColors.Ink200)
                }
            }
        }
        if (!q.late) {
        if (prepaid) item {
                BoondhCard {
                    SectionLabel(stringResource(R.string.cust_cx_your_refund))
                    InfoRow(stringResource(R.string.cust_paid), trailing = o.totalAmount.rupees())
                    InfoRow(if (q.late) stringResource(R.string.cust_cx_trip_fee) else stringResource(R.string.cust_cx_fee),
                        trailing = if (q.fee.signum() > 0) stringResource(R.string.cust_minus_amount, q.fee.rupees()) else stringResource(R.string.cust_cx_zero),
                        trailingColor = if (q.fee.signum() > 0) NeerlyColors.Err else NeerlyColors.Ink900)
                    HorizontalDivider(color = NeerlyColors.Ink200)
                    InfoRow(stringResource(R.string.cust_cx_back_to_you), trailing = q.refund.rupees(), trailingColor = NeerlyColors.Ok)
                    Text(stringResource(R.string.cust_cx_goes_to, destination), fontSize = 13.sp, color = NeerlyColors.Ink600)
                    if (o.paymentMethod != "WALLET") TextButton(onClick = onRefundSetting, contentPadding = PaddingValues(0.dp), modifier = Modifier.widthIn(min = 1.dp)) {
                        Text(stringResource(R.string.cust_cx_change_dest), color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else item { Notice(stringResource(R.string.cust_cx_cash_nothing), Tone.Info) }
        }
        if (q.late) item { Notice(stringResource(R.string.cust_cx_late_tip), Tone.Warn) }
        s.error?.let { e -> item { Notice(e, Tone.Bad) } }
    }
}

/**
 * After a cancel (user's design, Image "Order cancelled."): ✕ badge with the time, serif
 * headline, why there was / wasn't a fee, a money card, the receipt with dotted leaders and
 * the customer's reason, then Order again + the right money link + Back to orders.
 */
@Composable
private fun CancelledPage(
    s: CancelUiState, o: OrderResponse, q: CancelQuote, prepaid: Boolean, toWallet: Boolean, destination: String,
    onBack: () -> Unit, onOrderAgain: () -> Unit, onWallet: () -> Unit, onRefunds: () -> Unit
) {
    val shop = o.vendorName ?: stringResource(R.string.cust_the_shop)
    val time = s.cancelledAt?.atZone(java.time.ZoneId.of("Asia/Kolkata"))
        ?.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", com.neerly.mobile.core.util.AppLocale.locale)).orEmpty()
    val refund = q.refund
    val moneyBack = prepaid && refund.signum() > 0
    androidx.compose.material3.Scaffold(containerColor = NeerlyColors.Canvas, bottomBar = {
        Column(Modifier.fillMaxWidth().background(NeerlyColors.Canvas).navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(stringResource(R.string.cust_cxd_order_again), onOrderAgain)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (moneyBack) SecondaryButton(if (toWallet) stringResource(R.string.cust_cxd_see_wallet) else stringResource(R.string.cust_cx_see_refunds),
                    if (toWallet) onWallet else onRefunds, modifier = Modifier.weight(1f), color = NeerlyColors.Ink900)
                SecondaryButton(stringResource(R.string.cust_cx_back_orders), onBack, modifier = Modifier.weight(1f), color = NeerlyColors.Ink900)
            }
        }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            androidx.compose.material3.IconButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp).size(48.dp)) {
                Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.core_back), tint = NeerlyColors.Ink900, modifier = Modifier.size(30.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).background(NeerlyColors.Ink100, androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(androidx.compose.material.icons.Icons.Outlined.Close, null, tint = NeerlyColors.Ink900, modifier = Modifier.size(20.dp))
                }
                SectionLabel(if (time.isBlank()) stringResource(R.string.cust_cxd_cancelled) else stringResource(R.string.cust_cxd_cancelled_at, time))
            }
            PageTitle(stringResource(R.string.cust_cxd_title), size = 34)
            Text(androidx.compose.ui.text.buildAnnotatedString {
                if (q.late && q.fee.signum() > 0) {
                    append(stringResource(R.string.cust_cxd_body_late, o.driverName?.substringBefore(' ') ?: stringResource(R.string.cust_cxd_the_driver), q.fee.rupees()))
                } else {
                    val body = stringResource(R.string.cust_cxd_body_free, shop)
                    val bold = stringResource(R.string.cust_cxd_no_fee)
                    val at = body.indexOf(bold)
                    if (at < 0) append(body) else {
                        append(body.substring(0, at))
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)); append(bold); pop()
                        append(body.substring(at + bold.length))
                    }
                }
            }, fontSize = 16.sp, lineHeight = 23.sp, color = NeerlyColors.Ink600)
            // Money card: green when it's already back (wallet), soft when on its way, neutral for cash.
            Row(Modifier.fillMaxWidth().background(if (moneyBack) NeerlyColors.OkSoft else NeerlyColors.Ink100, androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                .padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(28.dp).background(if (moneyBack) NeerlyColors.Ok else NeerlyColors.Ink500, androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(androidx.compose.material.icons.Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(when { !moneyBack -> stringResource(R.string.cust_cxd_nothing_to_pay)
                                toWallet -> stringResource(R.string.cust_cxd_back_in_wallet, refund.rupees())
                                else -> stringResource(R.string.cust_cxd_on_its_way, refund.rupees()) },
                        fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                    Text(when { !moneyBack -> stringResource(R.string.cust_cxd_cash_note)
                                toWallet -> stringResource(R.string.cust_cxd_wallet_note)
                                else -> destination },
                        fontSize = 15.sp, lineHeight = 20.sp, color = NeerlyColors.Ink700)
                }
            }
            // Receipt.
            Column(Modifier.fillMaxWidth().background(NeerlyColors.Paper, androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                .border(1.dp, NeerlyColors.Ink200, androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(stringResource(R.string.cust_cxd_order_no, o.orderNumber))
                LeaderRow(if (prepaid) stringResource(R.string.cust_cxd_you_paid) else stringResource(R.string.cust_cxd_order_total), o.totalAmount.rupees())
                LeaderRow(if (q.late) stringResource(R.string.cust_cx_trip_fee) else stringResource(R.string.cust_cxd_fee),
                    if (q.fee.signum() > 0) stringResource(R.string.cust_minus_amount, q.fee.rupees()) else stringResource(R.string.cust_cx_zero))
                HorizontalDivider(color = NeerlyColors.Ink200, modifier = Modifier.padding(vertical = 4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (prepaid) stringResource(R.string.cust_cx_back_to_you) else stringResource(R.string.cust_cxd_to_pay),
                        Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                    Text(if (prepaid) refund.rupees() else stringResource(R.string.cust_cx_zero), fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                        fontSize = 26.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                }
                s.reason?.let { Text(stringResource(R.string.cust_cxd_your_reason, it), fontSize = 15.sp, color = NeerlyColors.Ink600) }
            }
        }
    }
}

@Composable
private fun LeaderRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(label, fontSize = 16.sp, color = NeerlyColors.Ink900)
        androidx.compose.foundation.Canvas(Modifier.weight(1f).height(10.dp).padding(horizontal = 8.dp)) {
            drawLine(NeerlyColors.Ink300, androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, size.height),
                strokeWidth = 2f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2f, 5f)))
        }
        Text(value, fontSize = 16.sp, color = NeerlyColors.Ink900)
    }
}
