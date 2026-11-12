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
    private val api: com.neerly.mobile.data.api.NeerlyApi
) : ViewModel() {

    /** Board RateOrder header: who delivered, when, and the order number. */
    val order = MutableStateFlow<com.neerly.mobile.data.dto.OrderTrackingResponse?>(null)
    fun loadOrder(orderId: String) {
        if (order.value?.orderId == orderId) return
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
        onDone: () -> Unit
    ) {
        if (_state.value.submitting) return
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
                    _state.value = ReviewSubmitUiState(submitting = false)
                    onDone()
                }
                .onFailure {
                    // Already reviewed (another device, or a retried submit): the review
                    // exists, so this is done — not an error to show.
                    if ((it as? retrofit2.HttpException)?.code() == 409) {
                        orderStore.markReviewed(orderId)
                        _state.value = ReviewSubmitUiState(submitting = false)
                        onDone()
                        return@onFailure
                    }
                    _state.value = ReviewSubmitUiState(
                        submitting = false,
                        error = it.userMessage(context = "submit review", fallback = strings.get(R.string.cust_rv_failed))
                    )
                }
        }
    }
}

data class ReviewSubmitUiState(
    val submitting: Boolean = false,
    val error: String? = null
)
