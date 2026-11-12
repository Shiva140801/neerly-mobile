package com.neerly.mobile.data.dto

import com.squareup.moshi.JsonClass
import java.math.BigDecimal

/**
 * Mirrors backend `PlaceOrderRequest`. `orderType` is required by the backend;
 * `vendorId`/`promoCode` are extra fields the backend ignores. Slots are ISO
 * instants and only sent for scheduled orders.
 */
@JsonClass(generateAdapter = true)
data class PlaceOrderRequest(
    val vendorId: String,
    val addressId: String,
    val items: List<OrderItemRequest>,
    val orderType: String = "ON_DEMAND",
    val paymentMethod: String = "UPI",          // UPI | CARD | WALLET | COD | UPI_AUTOPAY
    val promoCode: String? = null,
    val requestedSlotStart: String? = null,     // ISO instant, optional
    val requestedSlotEnd: String? = null        // ISO instant, optional
)

@JsonClass(generateAdapter = true)
data class OrderItemRequest(
    val productId: String,
    val quantity: Int,
    val containerMode: String = "KEEP"          // KEEP | TRANSFER_AND_RETURN
)

@JsonClass(generateAdapter = true)
data class OrderResponse(
    val id: String,
    val orderNumber: String,
    val customerId: String,
    val vendorId: String?,
    val driverId: String?,
    val status: String,
    val subtotal: BigDecimal,
    val deliveryFee: BigDecimal,
    // Field names mirror the backend exactly: it serializes `surgeSurcharge`,
    // `taxes` and `depositTotal`. The old aliases (`surgeAmount`/`taxAmount`/
    // `depositAmount`) never matched — taxAmount being non-null made Moshi
    // reject every order payload and blank the whole Orders screen.
    val surgeSurcharge: BigDecimal?,
    val taxes: BigDecimal?,
    val discount: BigDecimal?,
    val depositTotal: BigDecimal?,
    val totalAmount: BigDecimal,
    val placedAt: String,
    val paymentMethod: String? = null,
    val items: List<OrderItemResponse> = emptyList(),
    val vendorName: String? = null,
    val driverName: String? = null,
    /**
     * The delivery code — present only on the place-order response. The server keeps a
     * hash, so this is the one chance to keep it (see OrderLocalStore).
     */
    val otp: String? = null,
    /** Where it was going — the re-delivery address picker marks it "Tried here". */
    val addressId: String? = null,
    /** Set when the driver couldn't hand it over (board DeliveryFailed). */
    val failedDelivery: FailedDeliveryView? = null,
    /** This order re-delivers that failed one. */
    val redeliveryOf: String? = null,
    /** Booked window of a scheduled order (ISO instants); null for right now. */
    val requestedSlotStart: String? = null,
    val requestedSlotEnd: String? = null,
    /** The customer's tip for the driver, once paid — not part of the shop's sale. */
    val tipAmount: java.math.BigDecimal? = null,
    /** Cancelled/failed only: NOT_CHARGED | REFUNDED | REFUND_PENDING | REFUND_FAILED (server truth). */
    val moneyState: String? = null,
    val refundedAmount: java.math.BigDecimal? = null,
    /** WALLET | ORIGINAL. */
    val refundMode: String? = null
)

/** Mirrors backend `FailedDeliveryView`: why a drop failed and what's still possible. */
@JsonClass(generateAdapter = true)
data class FailedDeliveryView(
    /** NOT_HOME | WRONG_ADDRESS | REFUSED | UNSAFE | OTHER */
    val reason: String? = null,
    val note: String? = null,
    val photoKey: String? = null,
    val failedAt: String? = null,
    /** AWAITING | DISPUTED | REDELIVERED | CLOSED */
    val state: String? = null,
    val decideBy: String? = null,
    val keptIfCancelled: BigDecimal = BigDecimal.ZERO,
    val refundIfCancelled: BigDecimal = BigDecimal.ZERO,
    val redeliveredAs: String? = null,
    /** What trying again or sending it elsewhere costs. */
    val newTripFee: BigDecimal? = null
) {
    /** The customer can still pick try-again, somewhere else or cancel. */
    val open: Boolean get() = state == "AWAITING" || state == "DISPUTED"
}

/** Mirrors backend `OrderQuoteResponse` — what placement will charge, before it does. */
@JsonClass(generateAdapter = true)
data class OrderQuoteResponse(
    val subtotal: BigDecimal,
    val deliveryFee: BigDecimal,
    val surgeSurcharge: BigDecimal,
    val taxes: BigDecimal,
    val discount: BigDecimal,
    val depositTotal: BigDecimal,
    val totalAmount: BigDecimal,
    val promoMessage: String? = null
)

/** Field names mirror the backend `OrderItemResponse` exactly — see note on [OrderResponse]. */
@JsonClass(generateAdapter = true)
data class OrderItemResponse(
    val productId: String,
    val productName: String,
    val quantity: Int,
    val unitPrice: BigDecimal,
    val subtotal: BigDecimal,
    val containerMode: String? = null,
    val depositAmount: BigDecimal? = null,
    /** A jar that comes back; false for ice bags, sealed cases and one-way packs. */
    val returnable: Boolean = true
)

/** Any returnable jar in the order: the copy says "water" and "jars" only then. */
val OrderResponse.hasJars: Boolean get() = items.any { it.returnable }

@JsonClass(generateAdapter = true)
data class CancelOrderRequest(val reason: String)

/**
 * Mirrors backend `OrderTrackingResponse`. The driver fix and map pins are only
 * present while the order is DISPATCHED/ARRIVING and the backend judged the fix
 * fresh — a null driverLat means "no live location", not "at 0,0".
 */
@JsonClass(generateAdapter = true)
data class OrderTrackingResponse(
    val orderId: String,
    val orderNumber: String,
    val status: String,
    val deliverBy: String,
    val driverName: String? = null,
    val driverPhoneMask: String? = null,
    // Full numbers for the call buttons — null outside the window the backend allows.
    val driverPhone: String? = null,
    val shopPhone: String? = null,
    val vehicle: String? = null,
    val deliveredAt: String? = null,
    val driverLat: Double? = null,
    val driverLng: Double? = null,
    val driverHeadingDeg: Double? = null,
    val driverLocationAt: String? = null,
    val pickupLat: Double? = null,
    val pickupLng: Double? = null,
    val dropLat: Double? = null,
    val dropLng: Double? = null,
    /** Earlier orders this driver delivered to this customer. */
    val deliveriesWithCustomer: Int? = null,
    /** Live road route while on the road: encoded polyline of the road still to drive. */
    val routePolyline: String? = null,
    val routeDistanceMeters: Int? = null,
    val etaSeconds: Long? = null,
    val etaAt: String? = null,
    /** GOOGLE = road route; ESTIMATE = distance/time estimated. */
    val routeSource: String? = null
)


/** GET /customer/orders/{id}/timeline — the order page's story (see backend OrderTimeline). */
data class OrderTimelineResponse(
    val orderId: String,
    val orderNumber: String,
    val status: String,
    val shopName: String? = null,
    val driverName: String? = null,
    /** CUSTOMER | SHOP | BOONDH | SYSTEM when cancelled. */
    val cancelledBy: String? = null,
    val entries: List<TimelineEntryDto> = emptyList()
)

data class TimelineEntryDto(
    val at: String,
    val kind: String,
    val actor: String,
    val shopName: String? = null,
    val driverName: String? = null,
    val reason: String? = null,
    val note: String? = null,
    val photoKey: String? = null,
    val beforeDispatch: Boolean? = null,
    val amount: java.math.BigDecimal? = null,
    val refundMode: String? = null,
    val refundState: String? = null,
    val emptiesCollected: Int? = null,
    val redeliveryOrderNumber: String? = null,
    val redeliveryOrderId: String? = null
)

/** POST /customer/orders/{id}/tip — WALLET settles at once; UPI/CARD comes back PENDING with the payment to open. */
@JsonClass(generateAdapter = true)
data class TipRequest(val amount: BigDecimal, val method: String)

@JsonClass(generateAdapter = true)
data class TipResponse(
    val orderId: String,
    val amount: BigDecimal,
    val method: String,
    /** PAID | PENDING */
    val status: String,
    val payment: InitiatePaymentResult? = null
)
