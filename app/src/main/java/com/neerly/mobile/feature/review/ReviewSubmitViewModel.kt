package com.neerly.mobile.feature.review

import com.neerly.mobile.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neerly.mobile.data.repo.TrustRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.neerly.mobile.core.util.userMessage
import javax.inject.Inject

/**
 * Posts the 2-axis review (vendor experience + water quality) via TrustRepository.
 * The screen owns the form state; this VM handles the network call only.
 *
 * `rating` field on the request is the 1-5 average — the backend uses it for
 * single-axis aggregations (vendor leaderboards) while keeping the 2-axis
 * detail for the per-review record.
 */
@HiltViewModel
class ReviewSubmitViewModel @Inject constructor(
    private val repo: TrustRepository,
    private val orderStore: com.neerly.mobile.data.order.OrderLocalStore,
    private val strings: com.neerly.mobile.core.util.Strings,
    private val api: com.neerly.mobile.data.api.NeerlyApi,
    private val gateway: com.neerly.mobile.feature.checkout.GatewayPayments
) : ViewModel() {

    /** Board RateOrder header: who delivered, when, and the order number. */
    val order = MutableStateFlow<com.neerly.mobile.data.dto.OrderTrackingResponse?>(null)
    fun loadOrder(orderId: String) {
        if (order.value?.orderId == orderId) return
        // Back for the tip only ("Add a tip" on the order): the feedback is already in.
        if (orderStore.isReviewed(orderId) && !_state.value.reviewed) _state.value = _state.value.copy(reviewed = true)
        viewModelScope.launch { order.value = runCatching { api.orderTracking(orderId) }.getOrNull() }
        viewModelScope.launch { hasJars.value = runCatching { api.order(orderId).items.any { it.returnable } }.getOrDefault(true) }
    }

    /** Jars came with it: only then the jar chips ("Seal intact", "Swapped quickly"). */
    val hasJars = MutableStateFlow(true)

    private val _state = MutableStateFlow(ReviewSubmitUiState())
    val state: StateFlow<ReviewSubmitUiState> = _state.asStateFlow()

    fun submit(
        orderId: String,
        vendorStars: Int,
        waterStars: Int,
        text: String?,
        tip: java.math.BigDecimal? = null,
        activity: android.app.Activity? = null,
        onDone: () -> Unit
    ) {
        if (_state.value.submitting) return
        // Feedback already in (the tip failed last time): only the tip is retried.
        if (_state.value.reviewed) {
            if (tip == null) { onDone(); return }
            _state.value = _state.value.copy(submitting = true, error = null, notice = null)
            viewModelScope.launch { sendTip(orderId, tip, activity, onDone) }
            return
        }
        if (vendorStars !in 1..5 || waterStars !in 1..5) {
            _state.value = _state.value.copy(error = strings.get(R.string.cust_rv_pick_both))
            return
        }
        _state.value = ReviewSubmitUiState(submitting = true)
        // Average rounds half-up to keep the leaderboard sane (e.g. 4 + 5 → 5).
        val overall = ((vendorStars + waterStars + 1) / 2).coerceIn(1, 5)
        viewModelScope.launch {
            runCatching {
                repo.submitReview(
                    orderId = orderId,
                    rating = overall,
                    text = text?.takeIf { it.isNotBlank() },
                    vendorRating = vendorStars,
                    waterQualityRating = waterStars
                )
            }
                .onSuccess {
                    orderStore.markReviewed(orderId)
                    if (tip != null) { _state.value = ReviewSubmitUiState(submitting = true, reviewed = true); sendTip(orderId, tip, activity, onDone) }
                    else { _state.value = ReviewSubmitUiState(submitting = false); onDone() }
                }
                .onFailure {
                    // Already reviewed (another device, or a retried submit): the review
                    // exists, so this is done — not an error to show.
                    if ((it as? retrofit2.HttpException)?.code() == 409) {
                        orderStore.markReviewed(orderId)
                        if (tip != null) { _state.value = ReviewSubmitUiState(submitting = true, reviewed = true); sendTip(orderId, tip, activity, onDone) }
                        else { _state.value = ReviewSubmitUiState(submitting = false); onDone() }
                        return@onFailure
                    }
                    _state.value = ReviewSubmitUiState(
                        submitting = false,
                        error = it.userMessage(context = "submit review", fallback = strings.get(R.string.cust_rv_failed))
                    )
                }
        }
    }

    /**
     * The tip, after the feedback: from the wallet's real money when it covers it, else UPI/card
     * through Razorpay. A failed tip keeps the screen open with the feedback already sent.
     */
    private suspend fun sendTip(orderId: String, tip: java.math.BigDecimal, activity: android.app.Activity?, onDone: () -> Unit) {
        val fail = { msg: String -> _state.value = ReviewSubmitUiState(submitting = false, reviewed = true,
            error = strings.get(R.string.cust_rv_tip_failed, msg)) }
        val w = runCatching { api.wallet() }.getOrNull()
        val realMoney = w?.let { it.availableAmount - it.promoBalance } ?: java.math.BigDecimal.ZERO
        val method = if (realMoney >= tip) "WALLET" else "UPI"
        val r = runCatching { api.tipOrder(orderId, com.neerly.mobile.data.dto.TipRequest(tip, method)) }
            .getOrElse { fail(it.userMessage(context = "tip", fallback = strings.get(R.string.cust_rv_failed))); return }
        if (r.status == "PAID") { _state.value = ReviewSubmitUiState(reviewed = true); onDone(); return }
        val init = r.payment
        if (init == null || activity == null) { fail(strings.get(R.string.cust_pay_unavailable)); return }
        val driver = order.value?.driverName?.substringBefore(' ') ?: ""
        when (val out = gateway.pay(activity, init, customerName = "", customerContact = null,
            description = strings.get(R.string.cust_rv_tip_pay_desc, driver))) {
            is com.neerly.mobile.feature.checkout.PaymentOutcome.Captured -> { _state.value = ReviewSubmitUiState(reviewed = true); onDone() }
            is com.neerly.mobile.feature.checkout.PaymentOutcome.Unconfirmed ->
                _state.value = ReviewSubmitUiState(reviewed = true, notice = strings.get(R.string.cust_rv_tip_confirming))
            is com.neerly.mobile.feature.checkout.PaymentOutcome.Declined -> fail(out.message)
        }
    }
}

data class ReviewSubmitUiState(
    val submitting: Boolean = false,
    val error: String? = null,
    /** The feedback is saved; only a tip can still be sent. */
    val reviewed: Boolean = false,
    val notice: String? = null
)
