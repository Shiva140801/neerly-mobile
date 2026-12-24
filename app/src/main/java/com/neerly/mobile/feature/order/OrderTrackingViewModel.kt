package com.neerly.mobile.feature.order

import com.neerly.mobile.R
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neerly.mobile.core.util.ConnectivityObserver
import com.neerly.mobile.core.util.userMessage
import com.neerly.mobile.data.dto.OrderResponse
import com.neerly.mobile.data.dto.OrderTrackingResponse
import com.neerly.mobile.data.order.OrderLocalStore
import com.neerly.mobile.data.repo.CustomerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/**
 * Polls the order every 15 s while it's not yet terminal. Reads the orderId
 * from the nav savedStateHandle — the screen route declares `{orderId}`.
 *
 * For V1.1 we'll replace the polling loop with a Firestore live-mirror
 * subscription so we don't hit REST 4× per minute per active tracker.
 */
@HiltViewModel
class OrderTrackingViewModel @Inject constructor(
    private val repo: CustomerRepository,
    private val connectivity: ConnectivityObserver,
    private val orderStore: OrderLocalStore,
    savedState: SavedStateHandle,
    private val strings: com.neerly.mobile.core.util.Strings,
    private val cart: com.neerly.mobile.data.cart.CartStore
) : ViewModel() {

    val isOnline: StateFlow<Boolean> = connectivity.isOnline

    private val orderId: String = savedState["orderId"]
        ?: error("OrderTrackingViewModel requires an orderId route arg")

    private val _state = MutableStateFlow(OrderTrackingUiState())
    val state: StateFlow<OrderTrackingUiState> = _state.asStateFlow()

    private var pollJob: Job? = null

    init {
        startPolling()
        // Polling gives up after a few failures in a row (no signal in a lift or a basement).
        // It used to stay given up: the map froze on "last seen" for the rest of the drop
        // unless the customer left and reopened the screen. Signal back → pick it up again.
        viewModelScope.launch {
            connectivity.isOnline.collect { online -> if (online) resumePolling() }
        }
    }

    /** Start the loop again if it stopped early; a no-op while it runs or once the order is over. */
    private fun resumePolling() {
        if (pollJob?.isActive == true) return
        if (_state.value.order?.status in TERMINAL) return
        startPolling()
    }

    /**
     * A new code when this device lost the original (reinstall, another phone). The old
     * one stops working, which is the point if the code leaked.
     */
    fun requestNewDeliveryCode() {
        if (_state.value.codeRequesting) return
        _state.value = _state.value.copy(codeRequesting = true, codeError = null)
        viewModelScope.launch {
            runCatching { repo.regenerateDeliveryCode(orderId) }
                .onSuccess { code ->
                    code?.let { orderStore.saveDeliveryCode(orderId, it) }
                    _state.value = _state.value.copy(codeRequesting = false, deliveryCode = code)
                }
                .onFailure {
                    _state.value = _state.value.copy(
                        codeRequesting = false,
                        codeError = it.userMessage(context = "delivery code", fallback = strings.get(R.string.cust_tr_code_fail))
                    )
                }
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            var consecutiveFailures = 0
            while (true) {
                runCatching { fetchOnce() }
                    .onSuccess { consecutiveFailures = 0 }
                    .onFailure {
                        consecutiveFailures++
                        // Never `it.message`: Retrofit/Moshi failures read like
                        // "Unable to create converter for …", which means
                        // nothing to a customer and leaks internal type names.
                        _state.value = _state.value.copy(
                            error = it.userMessage(
                                context = "order tracking",
                                fallback = strings.get(R.string.cust_tr_refresh_fail)
                            ),
                            loading = false
                        )
                    }
                // Stop polling once the order is terminal OR we've had repeated
                // failures — the latter prevents a runaway tight loop in tests
                // (and on devices with no network) where every fetch throws.
                if (_state.value.order?.status in TERMINAL) break
                if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) break
                // A driver on the road moves a block in 15 s — poll faster only
                // for the stretch where a map marker is actually moving.
                delay(if (_state.value.order?.status in IN_FLIGHT) LIVE_POLL_INTERVAL_MS else POLL_INTERVAL_MS)
            }
        }
    }

    fun refresh() {
        connectivity.refresh()
        if (pollJob?.isActive == true || _state.value.order?.status in TERMINAL) viewModelScope.launch { runCatching { fetchOnce() } }
        else startPolling()   // the loop had stopped: a pull or a return to the screen restarts it
    }

    private suspend fun fetchOnce() {
        val order = repo.order(orderId)
        // Fetched for every open order: before dispatch it carries the shop's phone
        // (the driver fix arrives once in flight). A failure here must not take down
        // the whole screen, so it degrades to timeline-only.
        val tracking = if (order.status !in TERMINAL) {
            runCatching { repo.orderTracking(orderId) }.getOrNull()
        } else null
        // Ended orders show their story (placed → cancelled / not delivered → money back).
        val timeline = if (order.status in TERMINAL) runCatching { repo.orderTimeline(orderId) }.getOrNull() else null
        // No shop has said yes yet: when the current shop was asked, and how many have been.
        val routing = if (order.status in SEARCHING) runCatching { repo.orderRouting(orderId) }.getOrNull() else null
        updateFrom(order, tracking)
        if (timeline != null) _state.value = _state.value.copy(timeline = timeline)
        _state.value = _state.value.copy(routing = routing ?: _state.value.routing.takeIf { order.status in SEARCHING })
        // A booked slot still waiting on its shop: is the shop paused or shut right now?
        if (order.status in SEARCHING && order.requestedSlotStart != null && order.vendorId != null && _state.value.shop == null)
            _state.value = _state.value.copy(shop = runCatching { repo.vendor(order.vendorId) }.getOrNull())
    }

    private fun updateFrom(o: OrderResponse, t: OrderTrackingResponse?) {
        // Poll responses can land out of order; never rewind the marker.
        val prev = _state.value.tracking
        val newAt = t?.let(::fixInstant)
        val prevAt = prev?.let(::fixInstant)
        val next = if (t != null && prev != null && newAt != null && prevAt != null && newAt.isBefore(prevAt)) {
            t.copy(
                driverLat = prev.driverLat, driverLng = prev.driverLng,
                driverHeadingDeg = prev.driverHeadingDeg, driverLocationAt = prev.driverLocationAt
            )
        } else t
        if (o.status in TERMINAL) orderStore.forgetDeliveryCode(o.id)
        _state.value = _state.value.copy(
            order = o,
            tracking = next,
            deliveryCode = if (o.status in TERMINAL) null else orderStore.deliveryCode(o.id),
            reviewed = orderStore.isReviewed(o.id),
            loading = false,
            error = null,
            // Stamped from the clock at the moment the fetch succeeded, so the
            // offline "last updated" line quotes a time that really happened.
            lastUpdatedLabel = runCatching { TIME_FORMAT.format(Instant.now()) }.getOrNull()
        )
    }

    private fun fixInstant(t: OrderTrackingResponse): Instant? =
        t.driverLocationAt?.let { runCatching { Instant.parse(it) }.getOrNull() }

    /** "Order again" on an ended order: the same lines back in the cart. */
    fun reorder(): Boolean {
        val o = _state.value.order ?: return false
        val vendorId = o.vendorId ?: return false
        if (o.items.isEmpty()) return false
        val shop = o.vendorName ?: strings.get(R.string.cust_your_shop)
        o.items.forEachIndexed { i, it ->
            val item = com.neerly.mobile.data.cart.CartItem(productId = it.productId, productName = it.productName,
                unitPrice = it.unitPrice, quantity = it.quantity, keepContainer = it.containerMode != "TRANSFER_AND_RETURN")
            if (i == 0) cart.replaceWithNewVendor(vendorId, shop, item) else cart.addItem(vendorId, shop, item)
        }
        return true
    }

    companion object {
        val TERMINAL = setOf("DELIVERED", "CANCELLED", "FAILED")

        /** No shop has accepted yet — the waiting / finding-a-shop screens. */
        val SEARCHING = setOf("PLACED", "VENDOR_ASSIGNED", "VENDOR_REJECTED")

        /** Statuses during which the driver is on the road and the map is live. */
        val IN_FLIGHT = setOf("DISPATCHED", "ARRIVING")

        const val POLL_INTERVAL_MS = 15_000L
        const val LIVE_POLL_INTERVAL_MS = 5_000L

        /** After this many back-to-back failures we give up polling (test-safe). */
        const val MAX_CONSECUTIVE_FAILURES = 3

        private val TIME_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("h:mm a").withZone(ZoneId.systemDefault())
    }
}

data class OrderTrackingUiState(
    val order: OrderResponse? = null,
    /** Live-map payload — non-null only while the backend says the order is in flight. */
    val tracking: OrderTrackingResponse? = null,
    val loading: Boolean = true,
    val error: String? = null,
    /** Wall-clock time of the last successful fetch, e.g. "9:38 AM". */
    val lastUpdatedLabel: String? = null,
    /** Read out at the door; only this device has it (see OrderLocalStore). */
    val deliveryCode: String? = null,
    val codeRequesting: Boolean = false,
    val codeError: String? = null,
    val reviewed: Boolean = false,
    val timeline: com.neerly.mobile.data.dto.OrderTimelineResponse? = null,
    val routing: com.neerly.mobile.data.dto.OrderRoutingResponse? = null,
    /** The shop of a booked slot still waiting for a yes (paused / closed copy). */
    val shop: com.neerly.mobile.data.dto.VendorCardResponse? = null
)
