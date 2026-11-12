package com.neerly.mobile.data.dto

/**
 * GET /customer/orders/{id}/routing — mirrors backend `OrderRoutingView`. [offeredAt] is when
 * the shop being asked got the order; [chosenShop] is false once it moved on to other shops.
 */
data class OrderRoutingResponse(
    val orderId: String,
    val shopsAsked: Int = 0,
    val offeredAt: String? = null,
    val expiresAt: String? = null,
    val firstOfferedAt: String? = null,
    val chosenShop: Boolean = true,
    val asking: Boolean = false
)
