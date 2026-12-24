package com.neerly.mobile.feature.driver

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.BatteryManager
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Collects GPS fixes while the driver is on shift so the send loop in
 * [DriverHomeViewModel] can broadcast them. Collection and sending are split
 * on purpose: the OS callback fires on its own schedule, and the loop decides
 * what is fresh enough to put on the wire — a fix older than [FIX_MAX_AGE_MS]
 * must read as "no location", never be restamped as now.
 */
@Singleton
class DriverLocationTicker @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(context) }

    @Volatile
    private var last: Location? = null
    private var callback: LocationCallback? = null

    /** Caller must hold ACCESS_FINE_LOCATION before starting. */
    @SuppressLint("MissingPermission")
    fun start() {
        if (callback != null) return
        val cb = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { last = it }
            }
        }
        callback = cb
        // No distance filter: with one, a driver standing still (at the shop, the gate, in a
        // jam) got no new fixes, the last one aged past FIX_MAX_AGE_MS and the app stopped
        // sending location at all — the customer lost the rider and the road route.
        // The send cadence (10 s moving / 30 s parked) is set by the caller, not here.
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, UPDATE_INTERVAL_MS)
            .setMinUpdateDistanceMeters(0f)
            .setWaitForAccurateLocation(false)
            .build()
        runCatching { fused.requestLocationUpdates(request, cb, Looper.getMainLooper()) }
            .onFailure { Timber.w(it, "Could not start location updates") }
    }

    fun stop() {
        callback?.let { fused.removeLocationUpdates(it) }
        callback = null
        last = null
        lastSent = null
        lastLegM = null
    }

    /** The freshest fix, or null when we have none young enough to trust. */
    fun freshFix(): Location? =
        last?.takeIf { System.currentTimeMillis() - it.time <= FIX_MAX_AGE_MS }

    /** The fix last put on the wire — what "has he moved?" and the fallback heading compare against. */
    @Volatile
    private var lastSent: Location? = null
    /** How far he went between the last two sends — the cadence is decided right after a send. */
    @Volatile
    private var lastLegM: Float? = null

    fun markSent(fix: Location) {
        lastLegM = lastSent?.let { fix.distanceTo(it) }
        lastSent = fix
    }

    /**
     * True when the vehicle reads as stationary. Only slows the cadence, never stops sending.
     * A fix with no speed used to count as parked, so a phone that doesn't report speed sent
     * every 30 s on the move: the customer's marker jumped half a kilometre at a time.
     */
    fun isParked(): Boolean {
        val fix = freshFix() ?: return false
        // Measured over the last leg, not fix-to-itself: right after a send those are the same fix.
        val moved = listOfNotNull(lastLegM, lastSent?.let { fix.distanceTo(it) }).maxOrNull()
        return parked(if (fix.hasSpeed()) fix.speed else null, moved)
    }

    /** The phone's bearing, or — when it gives none — the direction from the last sent fix. */
    fun headingOf(fix: Location): Double? = when {
        fix.hasBearing() -> fix.bearing.toDouble()
        else -> lastSent?.takeIf { fix.distanceTo(it) >= HEADING_MIN_MOVE_M }
            ?.let { ((it.bearingTo(fix) + 360f) % 360f).toDouble() }
    }

    fun batteryPct(): Int? =
        (context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }

    companion object {
        const val UPDATE_INTERVAL_MS = 5_000L
        const val FIX_MAX_AGE_MS = 30_000L
        const val PARKED_SPEED_MPS = 0.42f // ~1.5 km/h
        /** Further than this since the last send means moving, whatever the speed reading says. */
        const val MOVED_M = 15f
        /** Below this, two fixes are GPS jitter, not a direction. */
        const val HEADING_MIN_MOVE_M = 10f

        /** [speed] null when the phone gave none; [movedM] null before the first send. */
        fun parked(speed: Float?, movedM: Float?): Boolean = when {
            movedM != null && movedM > MOVED_M -> false
            speed != null -> speed < PARKED_SPEED_MPS
            else -> movedM != null   // no speed, hasn't moved: parked; nothing to compare yet: not
        }

        /** Send cadences — 10 s on the move (per ARCHITECTURE.md), 30 s when parked. */
        const val ACTIVE_SEND_MS = 10_000L
        const val PARKED_SEND_MS = 30_000L
    }
}
