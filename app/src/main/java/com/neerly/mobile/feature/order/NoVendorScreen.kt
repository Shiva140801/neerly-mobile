package com.neerly.mobile.feature.order

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.neerly.mobile.core.design.InitialsTile
import com.neerly.mobile.core.design.PageTitle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neerly.mobile.R
import com.neerly.mobile.core.design.BoondhPage
import com.neerly.mobile.core.design.LoadState
import com.neerly.mobile.core.design.NeerlyColors
import com.neerly.mobile.core.design.Notice
import com.neerly.mobile.core.design.SectionLabel
import com.neerly.mobile.core.design.Tone
import com.neerly.mobile.core.util.asRupees
import com.neerly.mobile.core.util.userMessage
import com.neerly.mobile.data.api.DiscoveryApi
import com.neerly.mobile.data.cart.CartItem
import com.neerly.mobile.data.cart.CartStore
import com.neerly.mobile.data.dto.AlternativeShopDto
import com.neerly.mobile.data.dto.OrderAlternativesResponse
import com.neerly.mobile.data.dto.RerouteRequest
import com.neerly.mobile.data.repo.CustomerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Board NoVendor: no shop took the order. Nothing was charged, so the customer can send
 * the same basket to another open shop in one tap, wait for their shop with a later slot,
 * or drop it.
 */
@HiltViewModel
class NoVendorViewModel @Inject constructor(
    private val api: DiscoveryApi,
    private val repo: CustomerRepository,
    private val cart: CartStore,
    private val strings: com.neerly.mobile.core.util.Strings,
    saved: SavedStateHandle
) : ViewModel() {
    private val orderId: String = saved["orderId"] ?: error("orderId required")

    private val _state = MutableStateFlow(NoVendorUiState())
    val state: StateFlow<NoVendorUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            runCatching { api.alternatives(orderId) }
                .onSuccess { _state.value = _state.value.copy(loading = false, data = it) }
            // What happened to the money, so "Nothing was charged" is only said when true.
            runCatching { repo.order(orderId) }.onSuccess { _state.value = _state.value.copy(order = it) }
                .onFailure { _state.value = _state.value.copy(loading = false,
                    error = it.userMessage(context = "no-vendor alternatives", fallback = strings.get(R.string.cust_nv_load_failed))) }
        }
    }

    /** Same basket to [shop]; the new order's id lands in [NoVendorUiState.rerouted]. */
    fun sendTo(shop: AlternativeShopDto) {
        if (_state.value.sending != null) return
        _state.value = _state.value.copy(sending = shop.vendorId, error = null)
        viewModelScope.launch {
            runCatching { api.reroute(orderId, RerouteRequest(shop.vendorId)) }
                .onSuccess { _state.value = _state.value.copy(sending = null, rerouted = it.id) }
                .onFailure { _state.value = _state.value.copy(sending = null,
                    error = it.userMessage(context = "reroute", fallback = strings.get(R.string.cust_nv_failed))) }
        }
    }

    /**
     * "Wait for Sri Balaji · pick a later slot": the same lines back in the cart for the
     * original shop, so the slot picker opens on that shop. True when the cart is ready.
     */
    suspend fun refillCartForOriginalShop(): Boolean {
        val shopId = _state.value.data?.originalShopId ?: return false
        val shopName = _state.value.data?.originalShopName ?: ""
        val order = runCatching { repo.order(orderId) }.getOrNull() ?: return false
        val lines = order.items.mapNotNull { it ->
            runCatching {
                CartItem(it.productId, it.productName, it.unitPrice, it.quantity.coerceIn(1, 10),
                    keepContainer = it.containerMode != "TRANSFER_AND_RETURN")
            }.getOrNull()
        }
        if (lines.isEmpty()) return false
        cart.replaceWithNewVendor(shopId, shopName, lines.first())
        lines.drop(1).forEach { cart.addItem(shopId, shopName, it) }
        return true
    }
}

data class NoVendorUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val data: OrderAlternativesResponse? = null,
    /** vendorId being sent to, while the request runs. */
    val sending: String? = null,
    /** The new order once rerouted — the screen moves to its tracking. */
    val rerouted: String? = null,
    val order: com.neerly.mobile.data.dto.OrderResponse? = null
)

@Composable
fun NoVendorScreen(
    onBack: () -> Unit,
    onRerouted: (newOrderId: String) -> Unit,
    onPickLaterSlot: () -> Unit,
    onDrop: () -> Unit,
    vm: NoVendorViewModel = hiltViewModel()
) {
    val s by vm.state.collectAsState()
    LaunchedEffect(s.rerouted) { s.rerouted?.let(onRerouted) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val shop = s.data?.originalShopName
    // Board NoVendor: a blank-faced jar, the title and body in the page, then the same basket
    // priced at other open shops. The whole card is the one tap (it used to need a second
    // button inside each card); the first, quickest shop is outlined.
    BoondhPage(
        title = "",
        onBack = onBack,
        footer = {
            // Wraps to two centred lines for a long shop name; it never cuts off.
            if (shop != null) androidx.compose.material3.OutlinedButton(
                onClick = { scope.launch { if (vm.refillCartForOriginalShop()) onPickLaterSlot() } },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, NeerlyColors.CustomerPrimary)
            ) {
                Text(stringResource(R.string.cust_nv_wait, shop), fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    color = NeerlyColors.CustomerPrimary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            TextButton(onClick = onDrop, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.cust_nv_drop), color = NeerlyColors.Ink600, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BlankJar()
                PageTitle(shop?.let { stringResource(R.string.cust_nv_title, it) } ?: stringResource(R.string.cust_nv_title_generic), 30)
                Text(moneyLine(s.order), fontSize = 16.sp, lineHeight = 24.sp, color = NeerlyColors.Ink600)
            }
        }
        if (s.loading) { item { LoadState(true, null, vm::load) }; return@BoondhPage }
        s.error?.let { e -> item { Notice(e, Tone.Bad) } }
        val alts = s.data?.alternatives.orEmpty()
        item { SectionLabel(stringResource(R.string.cust_nv_others)) }
        if (alts.isEmpty() && s.data != null) item { Text(stringResource(R.string.cust_nv_none), fontSize = 14.sp, color = NeerlyColors.Ink600) }
        alts.forEachIndexed { i, a -> item(key = a.vendorId) {
            AlternativeCard(a, shop, first = i == 0, sending = s.sending == a.vendorId, enabled = s.sending == null) { vm.sendTo(a) }
        } }
    }
}

/**
 * "Nothing was charged" only when nothing was: a prepaid order that came back says where
 * the money went — the wallet now, or the UPI/card refund and when (final test 2026-11-12).
 */
@Composable
private fun moneyLine(o: com.neerly.mobile.data.dto.OrderResponse?): String {
    val back = o?.refundedAmount?.takeIf { it.signum() > 0 && o.paymentMethod != "COD" }
        ?: return stringResource(R.string.cust_nv_body)
    if (o.refundMode == "WALLET" || o.paymentMethod == "WALLET") return stringResource(R.string.cust_nv_body_wallet, back.asRupees())
    val cfg = com.neerly.mobile.data.config.LocalAppConfig.current
    return stringResource(R.string.cust_nv_body_refund, back.asRupees(),
        stringResource(if (o.paymentMethod == "CARD") R.string.cust_nv_card else R.string.cust_nv_upi), cfg.refundDaysMin, cfg.refundDaysMax)
}

/** The board's jar with a flat mouth: outline, cap and a straight-line face. Decorative. */
@Composable
private fun BlankJar() {
    val ink = NeerlyColors.Ink900
    val paper = NeerlyColors.Paper
    androidx.compose.foundation.Canvas(Modifier.size(width = 72.dp, height = 96.dp).clearAndSetSemantics { }) {
        val w = size.width; val h = size.height; val st = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.045f)
        val r = androidx.compose.ui.geometry.CornerRadius(w * 0.08f)
        drawRoundRect(paper, Offset(w * 0.31f, 0f), Size(w * 0.38f, h * 0.12f), r)
        drawRoundRect(ink, Offset(w * 0.31f, 0f), Size(w * 0.38f, h * 0.12f), r, style = st)
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.36f, h * 0.12f); lineTo(w * 0.36f, h * 0.22f); lineTo(w * 0.12f, h * 0.36f)
            quadraticTo(0f, h * 0.38f, 0f, h * 0.48f); lineTo(0f, h * 0.88f); quadraticTo(0f, h, w * 0.14f, h)
            lineTo(w * 0.86f, h); quadraticTo(w, h, w, h * 0.88f); lineTo(w, h * 0.48f)
            quadraticTo(w, h * 0.38f, w * 0.88f, h * 0.36f); lineTo(w * 0.64f, h * 0.22f); lineTo(w * 0.64f, h * 0.12f); close()
        }
        drawPath(body, paper); drawPath(body, ink, style = st)
        drawCircle(ink, w * 0.04f, Offset(w * 0.36f, h * 0.58f)); drawCircle(ink, w * 0.04f, Offset(w * 0.64f, h * 0.58f))
        drawLine(ink, Offset(w * 0.3f, h * 0.7f), Offset(w * 0.7f, h * 0.7f), strokeWidth = w * 0.045f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

@Composable
private fun AlternativeCard(a: AlternativeShopDto, originalShop: String?, first: Boolean, sending: Boolean, enabled: Boolean, onSend: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    val sendLabel = stringResource(R.string.cust_nv_send_here, a.businessName, a.totalAmount.asRupees())
    Row(
        Modifier.fillMaxWidth().background(NeerlyColors.Paper, shape)
            .border(if (first) 2.dp else 1.dp, if (first) NeerlyColors.CustomerPrimary else NeerlyColors.Ink200, shape)
            .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClickLabel = sendLabel, onClick = onSend)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val tint = if (first) NeerlyColors.WarnSoft to NeerlyColors.Warn else NeerlyColors.OkSoft to NeerlyColors.Ok
        InitialsTile(initials(a.businessName), bg = tint.first, fg = tint.second, size = 44.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(a.businessName, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
            val lines = a.lines.map {
                stringResource(R.string.cust_qty_item, it.quantity, it.name) + " " + it.lineTotal.asRupees()
            }.joinToString(" + ")
            val extras = listOfNotNull(
                stringResource(R.string.cust_home_eta, a.etaMinutesMin, a.etaMinutesMax),
                // Deposit too, or the total on the right doesn't add up (₹160 + ₹25 next to ₹785).
                lines + (a.deliveryFee.takeIf { it.signum() > 0 }?.let { " " + stringResource(R.string.cust_nv_plus_delivery, it.asRupees()) } ?: "") +
                    (a.depositTotal.takeIf { it.signum() > 0 }?.let { " " + stringResource(R.string.cust_cart_plus_deposit, it.asRupees()) } ?: ""),
                *a.missing.map { stringResource(R.string.cust_nv_missing, it) }.toTypedArray(),
                if (a.promoDropped && originalShop != null) stringResource(R.string.cust_nv_promo_dropped, originalShop) else null,
                if (sending) stringResource(R.string.cust_nv_sending) else if (!first) stringResource(R.string.cust_nv_tap_to_ask) else null
            )
            Text(extras.joinToString(" · "), fontSize = 13.sp, lineHeight = 19.sp, color = NeerlyColors.Ink600)
        }
        Text(a.totalAmount.asRupees(), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
    }
}

private fun initials(name: String): String =
    name.split(' ').filter { it.isNotBlank() && it[0].isLetter() }.take(2).joinToString("") { it.take(1).uppercase() }.ifBlank { "•" }
