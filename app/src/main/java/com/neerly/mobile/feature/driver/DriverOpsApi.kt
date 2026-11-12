package com.neerly.mobile.feature.driver

import com.squareup.moshi.JsonClass
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import java.math.BigDecimal
import javax.inject.Singleton

/** `GET /driver/earnings/today` — verified against :8081. */
@JsonClass(generateAdapter = true)
data class DriverToday(
    val earned: BigDecimal = BigDecimal.ZERO,
    val drops: Int = 0,
    val cashInHand: BigDecimal = BigDecimal.ZERO,
    /** DOff: "Yesterday · 15 drops · ₹610". */
    val yesterdayEarned: BigDecimal = BigDecimal.ZERO,
    val yesterdayDrops: Int = 0,
    /** The shop's own count of today's hand-over, once it has confirmed (DCashMismatch). */
    val lastHandover: HandoverCount? = null
)

@JsonClass(generateAdapter = true)
data class HandoverCount(
    val shopName: String? = null,
    val expected: BigDecimal = BigDecimal.ZERO,
    val counted: BigDecimal = BigDecimal.ZERO,
    val short: BigDecimal = BigDecimal.ZERO,
    val confirmedAt: String? = null
)

/** `GET /driver/earnings/order/{id}` (backend DriverDropEarningResponse). 404 until the drop is recorded. */
@JsonClass(generateAdapter = true)
data class DriverDropEarning(
    val orderId: String,
    val deliveryFee: BigDecimal = BigDecimal.ZERO,
    val bonus: BigDecimal = BigDecimal.ZERO,
    val bonusReason: String? = null,
    val codCollected: BigDecimal = BigDecimal.ZERO,
    val onTime: Boolean = true,
    val earnedAt: String? = null,
    val todayEarned: BigDecimal = BigDecimal.ZERO,
    val todayDrops: Int = 0
) {
    val total: BigDecimal get() = deliveryFee + bonus
}

/** A shop this driver drives for (`GET /driver/vendors`, also inside `GET /driver/me`). */
@JsonClass(generateAdapter = true)
data class DriverShop(
    val id: String,
    val name: String = "Your shop",
    val address: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val todayOpens: String? = null,
    val todayCloses: String? = null
) {
    val shopId: String get() = id
    val shopName: String get() = name
}

/** Driver calls the shared [com.neerly.mobile.data.api.NeerlyApi] doesn't carry. */
interface DriverOpsApi {
    @GET("api/v1/driver/vendors")
    suspend fun vendors(): List<DriverShop>

    @POST("api/v1/driver/shifts/start/{vendorId}")
    suspend fun startShiftFor(@Path("vendorId") vendorId: String, @Body body: Map<String, String> = emptyMap()):
        com.neerly.mobile.data.dto.DriverShiftResponse

    @GET("api/v1/driver/earnings/today")
    suspend fun today(): DriverToday

    @GET("api/v1/driver/earnings/order/{id}")
    suspend fun dropEarning(@Path("id") orderId: String): DriverDropEarning

    /** Road distance and time from the phone to this drop (shares the customer map's route). */
    @GET("api/v1/driver/orders/{id}/route")
    suspend fun route(@Path("id") orderId: String, @retrofit2.http.Query("lat") lat: Double,
                      @retrofit2.http.Query("lng") lng: Double,
                      /** DROP = to the door; SHOP = to the shop (pickup, or taking jars back). */
                      @retrofit2.http.Query("leg") leg: String = "DROP"): DriverRoute
}

/**
 * GOOGLE = road route; ESTIMATE = no route available (distance estimated).
 * [routePolyline] is the road still to ride (encoded); [toLat]/[toLng] is where the leg ends.
 */
data class DriverRoute(val distanceMeters: Int, val etaSeconds: Long, val source: String, val routePolyline: String? = null,
                       val toLat: Double? = null, val toLng: Double? = null)

@Module
@InstallIn(SingletonComponent::class)
object DriverOpsApiModule {
    @Provides @Singleton
    fun provide(retrofit: Retrofit): DriverOpsApi = retrofit.create(DriverOpsApi::class.java)
}
