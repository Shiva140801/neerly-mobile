package com.neerly.mobile.data.dto

import com.squareup.moshi.JsonClass
import java.math.BigDecimal

@JsonClass(generateAdapter = true)
data class VendorCardResponse(
    val id: String,
    val businessName: String,
    val tier: String,                 // TIER_1 / TIER_2 / TIER_3_REJECTED
    val status: String,               // ACTIVE / SUSPENDED / etc.
    val businessCity: String,
    val businessPincode: String,
    val avgRating: BigDecimal?,
    val totalOrders: Long,
    val fssaiNumber: String?,
    /** YYYY-MM-DD; past it the licence has lapsed and the shop is no longer "FSSAI verified". */
    val fssaiExpiresAt: String? = null,
    val reviewCount: Int? = null,
    /** Straight-line km from the delivery point, when the app sent one. */
    val distanceKm: Double? = null,
    val etaMinutesMin: Int? = null,
    val etaMinutesMax: Int? = null,
    val isOpenNow: Boolean? = null,
    /** OPEN | AFTER_HOURS | CLOSED_TODAY | HOLIDAY | PAUSED | BLOCKED (boards Home, VendorClosed). BLOCKED: Boondh stopped new orders (lapsed licence), no back-on time. */
    val openState: String? = null,
    /** The shop's own words for a holiday or pause ("Diwali"). */
    val closedLabel: String? = null,
    /** ISO instant the shop next takes orders. */
    val backOn: String? = null,
    /** "20L from ₹60". */
    val jarFromPrice: BigDecimal? = null,
    /** CHILLED, TANKER — what the Home filter chips match. */
    val tags: List<String> = emptyList()
) {
    /** Taking orders right now; an older server without openState falls back to isOpenNow. */
    val takingOrders: Boolean get() = openState?.let { it == "OPEN" } ?: (isOpenNow ?: true)
    /** Shut for the day or longer — listed under the open shops with when it's back. */
    val closedForNow: Boolean get() = openState in setOf("HOLIDAY", "PAUSED", "CLOSED_TODAY", "BLOCKED")
    /**
     * A licence number on file that hasn't lapsed — the only time the app says "FSSAI verified".
     * Lapsed from the expiry day itself, the day the server stops the shop's orders (PRD v2 §6.4).
     */
    fun fssaiVerified(today: java.time.LocalDate = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"))): Boolean =
        fssaiNumber != null && (fssaiExpiresAt?.let { runCatching { today.isBefore(java.time.LocalDate.parse(it)) }.getOrDefault(true) } ?: true)
}

/** The product-template block `ProductResponse` nests, per the backend JSON. */
@JsonClass(generateAdapter = true)
data class ProductTemplate(
    val id: String,
    val categoryCode: String,
    val displayName: String,
    val sizeLabel: String? = null,
    val containerType: String? = null,
    val waterType: String? = null,
    val allowsDeposit: Boolean = false,
    val sortOrder: Int = 0
)

/**
 * `GET /customer/vendors/{id}/products` nests the name and category under a
 * `template` object, and sends neither `lateFeePercentPerDay` nor
 * `gracePeriodHours`. Declaring those flat and required made Moshi throw
 * "Required value 'templateId' missing", which crashed the app the moment a
 * customer opened a vendor.
 *
 * `templateId` / `name` / `categoryCode` stay available as derived properties so
 * call sites read the same as before.
 */
@JsonClass(generateAdapter = true)
data class ProductResponse(
    val id: String,
    val vendorId: String,
    val template: ProductTemplate,
    val brand: String?,
    val price: BigDecimal,
    val photoUrl: String? = null,
    val description: String? = null,
    val dailyCapacity: Int? = null,
    val status: String,
    val allowKeepContainer: Boolean = false,
    val allowTransferAndReturn: Boolean = false,
    val depositAmount: BigDecimal? = null,
    val retentionHours: Int? = null,
    val lateFeePercentPerDay: BigDecimal = BigDecimal.ZERO,
    val gracePeriodHours: Int = 0,
    val returnModes: List<String> = emptyList()
) {
    val templateId: String get() = template.id
    val name: String get() = template.displayName
    val categoryCode: String get() = template.categoryCode
}

/**
 * Grouped search (`GET /customer/search/grouped`) — the results screen splits hits
 * into "Products · 4" and "Vendors · 2", and a product row is one template across
 * however many vendors stock it, priced "from ₹90".
 */
@JsonClass(generateAdapter = true)
data class GroupedSearchResponse(
    val products: List<SearchProductGroup> = emptyList(),
    val vendors: List<SearchVendorHit> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SearchProductGroup(
    val categoryCode: String,
    val displayName: String,
    val sizeLabel: String?,
    val vendorCount: Int,
    val fromPrice: BigDecimal,
    /** Each live shop's cheapest matching listing, cheapest first (max 5). */
    val offers: List<SearchOffer> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SearchOffer(
    val vendorId: String,
    val vendorName: String,
    val productId: String? = null,
    val price: BigDecimal,
    val rating: BigDecimal? = null,
    val distanceKm: BigDecimal? = null       // straight line; only when the app sent lat/lng
)

@JsonClass(generateAdapter = true)
data class SearchVendorHit(
    val id: String,
    val businessName: String,
    val status: String,
    val rating: BigDecimal? = null,
    val distanceKm: BigDecimal? = null,
    val etaMinutesMin: Int? = null,
    val etaMinutesMax: Int? = null
)
