package com.neerly.mobile.feature.driver

import com.squareup.moshi.JsonClass
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.math.BigDecimal
import javax.inject.Singleton

/** One finished drop (`GET /driver/history`). The customer is a first name + initial and an area only. */
@JsonClass(generateAdapter = true)
data class PastDrop(
    val orderId: String,
    val orderNumber: String,
    /** DELIVERED, NOT_DELIVERED or CANCELLED. */
    val outcome: String,
    val failReason: String? = null,
    val customerName: String = "Customer",
    val area: String? = null,
    val shopName: String? = null,
    val endedAt: String,
    /** yyyy-MM-dd in India time — the day it's grouped under. */
    val day: String,
    /** CASH, PART_PAID, UPI_AT_DOOR, NOT_COLLECTED, ONLINE; null when not delivered. */
    val payment: String? = null,
    val cashCollected: BigDecimal = BigDecimal.ZERO,
    val pay: BigDecimal = BigDecimal.ZERO,
    val bonus: BigDecimal = BigDecimal.ZERO,
    /** Customers can't tip yet — always null today. */
    val tip: BigDecimal? = null,
    val emptiesCollected: Int = 0,
    val emptiesExpected: Int = 0
) {
    val yourPay: BigDecimal get() = pay + bonus
}

@JsonClass(generateAdapter = true)
data class PastDropPage(val items: List<PastDrop> = emptyList(), val page: Int = 0, val size: Int = 20, val hasMore: Boolean = false)

/** `GET /driver/history/days` — same sums as the Money tab's week. */
@JsonClass(generateAdapter = true)
data class PastDay(
    val date: String,
    val drops: Int = 0,
    val notDelivered: Int = 0,
    val earned: BigDecimal = BigDecimal.ZERO,
    val bonus: BigDecimal = BigDecimal.ZERO,
    val cashCollected: BigDecimal = BigDecimal.ZERO
)

@JsonClass(generateAdapter = true)
data class PastDropItem(val name: String, val quantity: Int)

/** `GET /driver/history/{orderId}` — read-only, own drops only. */
@JsonClass(generateAdapter = true)
data class PastDropDetail(
    val row: PastDrop,
    val items: List<PastDropItem> = emptyList(),
    val offeredAt: String? = null,
    val acceptedAt: String? = null,
    val pickedUpAt: String? = null,
    val arrivedAt: String? = null,
    val deliveredAt: String? = null,
    val failedAt: String? = null,
    val cancelledAt: String? = null,
    /** CODE = customer's code checked; SHOP = the shop confirmed instead; null = not delivered. */
    val handOver: String? = null,
    val doorPhotoKey: String? = null,
    val failPhotoKey: String? = null,
    val failNote: String? = null,
    val cashConfirmedByShop: Boolean? = null,
    val emptiesShortReason: String? = null,
    val tripPay: BigDecimal = BigDecimal.ZERO,
    val failedTripPay: BigDecimal = BigDecimal.ZERO,
    val bonusReason: String? = null,
    val totalAmount: BigDecimal = BigDecimal.ZERO
)

/** `GET /driver/orders/{id}/geofence` — is the driver within the delivery radius of the door. */
@JsonClass(generateAdapter = true)
data class DriverGeofence(
    val inside: Boolean = true,
    val distanceM: Int? = null,
    val radiusM: Int = 150,
    /** INSIDE, OUTSIDE, OVERRIDE, NO_FIX, NO_PIN, OFF. */
    val reason: String = "OFF",
    val overrideId: String? = null,
    /** PENDING / APPROVED / REJECTED for the latest "customer is somewhere else" request. */
    val overrideStatus: String? = null,
    val overrideNote: String? = null
)

interface DriverHistoryApi {
    @GET("api/v1/driver/history")
    suspend fun history(@Query("status") status: String? = null, @Query("from") from: String? = null,
                        @Query("to") to: String? = null, @Query("page") page: Int = 0,
                        @Query("size") size: Int = 20): PastDropPage

    @GET("api/v1/driver/history/days")
    suspend fun days(@Query("weeks") weeks: Int = 2): List<PastDay>

    @GET("api/v1/driver/history/{id}")
    suspend fun detail(@Path("id") orderId: String): PastDropDetail

    @GET("api/v1/driver/orders/{id}/geofence")
    suspend fun geofence(@Path("id") orderId: String): DriverGeofence

    @POST("api/v1/driver/orders/{id}/geofence-override")
    suspend fun askShop(@Path("id") orderId: String, @Body body: Map<String, String>): DriverGeofence
}

@Module
@InstallIn(SingletonComponent::class)
object DriverHistoryApiModule {
    @Provides @Singleton
    fun provide(retrofit: Retrofit): DriverHistoryApi = retrofit.create(DriverHistoryApi::class.java)
}
