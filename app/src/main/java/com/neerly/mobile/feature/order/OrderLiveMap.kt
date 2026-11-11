package com.neerly.mobile.feature.order

import com.neerly.mobile.R
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.RoundCap
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState
import com.neerly.mobile.core.design.NeerlyColors
import com.neerly.mobile.core.design.NeerlyRadius
import com.neerly.mobile.data.dto.OrderTrackingResponse
import java.time.Instant

/**
 * The live map while the order is DISPATCHED/ARRIVING, ride-hailing style: the road
 * still to drive (server's Google route, trimmed as the rider moves), a rider marker that
 * glides between GPS fixes and turns to the direction of travel, home and shop pins, and
 * an arrival card ("Arriving in 6 min · 1.2 km") above the map.
 *
 * Camera: frame everything once the map has a size, then follow the rider at most once
 * per [FOLLOW_MS] — and stand down for [PAN_GRACE_MS] after the customer pans.
 */
@Composable
fun OrderLiveMap(tracking: OrderTrackingResponse, modifier: Modifier = Modifier, glideMs: Long = 10_000L) {
    val drop = tracking.dropLat?.let { lat -> tracking.dropLng?.let { LatLng(lat, it) } }
    val pickup = tracking.pickupLat?.let { lat -> tracking.pickupLng?.let { LatLng(lat, it) } }
    val fix = tracking.driverLat?.let { lat -> tracking.driverLng?.let { LatLng(lat, it) } }
    val road = remember(tracking.routePolyline) { tracking.routePolyline?.let(::decodePolyline).orEmpty() }
    // The server snaps the fix onto the road: the route's first point is where the rider is.
    val target = road.firstOrNull() ?: fix
    val points = listOfNotNull(target, drop, pickup)
    if (points.isEmpty()) return

    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(points.first(), 15f)
    }
    var framed by remember { mutableLongStateOf(0L) }
    var mapLoaded by remember { mutableStateOf(false) }
    var lastFollowAt by remember { mutableLongStateOf(0L) }
    var pannedAt by remember { mutableLongStateOf(0L) }

    // Glide: animate from wherever the marker is drawn now to the new fix over one poll
    // interval, so it moves continuously instead of jumping every 5 s.
    val riderState = rememberMarkerState()
    var shown by remember { mutableStateOf<LatLng?>(null) }
    var bearing by remember { mutableFloatStateOf(tracking.driverHeadingDeg?.toFloat() ?: 0f) }
    val glide = remember { Animatable(1f) }
    LaunchedEffect(target?.latitude, target?.longitude) {
        val to = target ?: return@LaunchedEffect
        val from = shown ?: to
        if (metersBetween(from, to) > 3) bearing = bearingDeg(from, to)
        glide.snapTo(0f)
        if (shown == null) { shown = to; riderState.position = to; glide.snapTo(1f); return@LaunchedEffect }
        glide.animateTo(1f, tween(durationMillis = glideMs.toInt().coerceIn(1_000, 15_000), easing = LinearEasing)) {
            val p = lerp(from, to, value)
            shown = p
            riderState.position = p
        }
    }

    LaunchedEffect(Unit) {
        snapshotFlow { cameraPositionState.cameraMoveStartedReason }
            .collect { if (it == CameraMoveStartedReason.GESTURE) pannedAt = System.currentTimeMillis() }
    }
    // Frame all pins once, after the map has laid out — newLatLngBounds on a map with no
    // size throws, so trying before onMapLoaded left the map stuck on the whole world.
    LaunchedEffect(points.size, mapLoaded) {
        if (!mapLoaded || framed != 0L) return@LaunchedEffect
        val ok = runCatching {
            if (points.size == 1) {
                cameraPositionState.move(CameraUpdateFactory.newLatLngZoom(points.first(), 16f))
            } else {
                val bounds = LatLngBounds.builder().apply { (points + road).forEach(::include) }.build()
                cameraPositionState.move(CameraUpdateFactory.newLatLngBounds(bounds, 110))
                if (cameraPositionState.position.zoom > 17f) cameraPositionState.move(CameraUpdateFactory.zoomTo(17f))
            }
        }.isSuccess
        if (ok) framed = System.currentTimeMillis()
    }
    // Follow the rider (keeping the door in view while it's close enough to fit).
    LaunchedEffect(target?.latitude, target?.longitude, mapLoaded) {
        val t = target ?: return@LaunchedEffect
        if (!mapLoaded) return@LaunchedEffect
        val now = System.currentTimeMillis()
        if (now - pannedAt < PAN_GRACE_MS || now - lastFollowAt < FOLLOW_MS || framed == 0L) return@LaunchedEffect
        lastFollowAt = now
        runCatching {
            if (drop != null && metersBetween(t, drop) < 2_500) {
                val b = LatLngBounds.builder().include(t).include(drop).build()
                cameraPositionState.animate(CameraUpdateFactory.newLatLngBounds(b, 140), 800)
                if (cameraPositionState.position.zoom > 17f) cameraPositionState.animate(CameraUpdateFactory.zoomTo(17f), 300)
            } else cameraPositionState.animate(CameraUpdateFactory.newLatLng(t), 800)
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        EtaCard(tracking)
        Box(
            Modifier
                .fillMaxWidth()
                .height(280.dp)
                .clip(RoundedCornerShape(NeerlyRadius.md))
        ) {
            val context = LocalContext.current
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
                onMapLoaded = { mapLoaded = true },
                uiSettings = MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false, myLocationButtonEnabled = false)
            ) {
                val riderIcon = remember { vectorIcon(context, R.drawable.ic_map_rider) }
                val homeIcon = remember { vectorIcon(context, R.drawable.ic_map_home) }
                val shopIcon = remember { vectorIcon(context, R.drawable.ic_map_shop) }
                // The road still to drive, trimmed to the gliding marker.
                val here = shown ?: target
                if (road.size >= 2 && here != null) {
                    Polyline(points = listOf(here) + road.drop(1), color = NeerlyColors.CustomerPrimary, width = 14f,
                        jointType = JointType.ROUND, startCap = RoundCap(), endCap = RoundCap())
                }
                pickup?.let {
                    Marker(state = remember(it) { MarkerState(position = it) }, title = stringResource(R.string.cust_map_pickup),
                        icon = shopIcon, anchor = Offset(0.5f, 0.5f))
                }
                drop?.let {
                    Marker(state = remember(it) { MarkerState(position = it) }, title = stringResource(R.string.cust_map_your_address),
                        icon = homeIcon, anchor = Offset(0.5f, 1f))
                }
                // Rider drawn last so nothing covers it; flat so it turns with the road.
                if (target != null) {
                    Marker(state = riderState, title = tracking.driverName ?: stringResource(R.string.cust_map_driver),
                        snippet = tracking.vehicle, icon = riderIcon, anchor = Offset(0.5f, 0.5f),
                        rotation = bearing, flat = true, zIndex = 2f)
                }
            }
            FreshnessChip(
                recordedAt = tracking.driverLocationAt,
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
            )
        }
    }
}

/** "Arriving in 6 min · 1.2 km" — the line people actually look at. */
@Composable
private fun EtaCard(t: OrderTrackingResponse) {
    val eta = t.etaSeconds ?: return
    val meters = t.routeDistanceMeters ?: return
    val minutes = ((eta + 59) / 60).toInt()
    val km = "%.1f".format(meters / 1000.0)
    Surface(color = NeerlyColors.CustomerDark, shape = RoundedCornerShape(NeerlyRadius.md), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (eta < 60 || meters < 80) stringResource(R.string.cust_map_arriving_now)
                     else pluralStringResource(R.plurals.cust_map_arriving_in, minutes, minutes),
                    color = NeerlyColors.Paper, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(if (meters < 80) stringResource(R.string.cust_map_right_outside)
                     else if (t.routeSource == "GOOGLE") stringResource(R.string.cust_map_km_left, km)
                     else stringResource(R.string.cust_map_km_left_about, km),
                    color = NeerlyColors.Paper.copy(alpha = 0.8f), fontSize = 14.sp)
            }
        }
    }
}

/**
 * Freshness is first-class UI state: a marker is only trustworthy with a caption saying
 * how old it is. <60 s reads as live, up to 5 min as ageing, beyond that (or with no fix)
 * the wording flips so nobody waits at the gate for a marker from twenty minutes ago.
 */
@Composable
private fun FreshnessChip(recordedAt: String?, modifier: Modifier = Modifier) {
    val ageSec = recordedAt
        ?.let { runCatching { Instant.parse(it) }.getOrNull() }
        ?.let { (System.currentTimeMillis() - it.toEpochMilli()) / 1000 }
    val (label, fg, bg) = when {
        ageSec == null -> Triple(stringResource(R.string.cust_map_locating), NeerlyColors.Ink500, NeerlyColors.Ink100)
        ageSec < 60 -> Triple(stringResource(R.string.cust_map_live), NeerlyColors.Ok, NeerlyColors.OkSoft)
        ageSec < 300 -> Triple(pluralStringResource(R.plurals.cust_map_updated, (ageSec / 60).toInt(), (ageSec / 60).toInt()), NeerlyColors.Warn, NeerlyColors.WarnSoft)
        else -> Triple(pluralStringResource(R.plurals.cust_map_last_seen, (ageSec / 60).toInt(), (ageSec / 60).toInt()), NeerlyColors.Ink500, NeerlyColors.Ink100)
    }
    Surface(color = bg, shape = RoundedCornerShape(NeerlyRadius.pill), modifier = modifier) {
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

private fun vectorIcon(context: android.content.Context, res: Int): BitmapDescriptor {
    val d = androidx.core.content.ContextCompat.getDrawable(context, res)!!
    val bmp = android.graphics.Bitmap.createBitmap(d.intrinsicWidth, d.intrinsicHeight, android.graphics.Bitmap.Config.ARGB_8888)
    d.setBounds(0, 0, bmp.width, bmp.height); d.draw(android.graphics.Canvas(bmp))
    return BitmapDescriptorFactory.fromBitmap(bmp)
}

internal fun lerp(a: LatLng, b: LatLng, t: Float): LatLng =
    LatLng(a.latitude + (b.latitude - a.latitude) * t, a.longitude + (b.longitude - a.longitude) * t)

internal fun metersBetween(a: LatLng, b: LatLng): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(b.latitude - a.latitude); val dLng = Math.toRadians(b.longitude - a.longitude)
    val h = Math.sin(dLat / 2).let { it * it } +
        Math.cos(Math.toRadians(a.latitude)) * Math.cos(Math.toRadians(b.latitude)) * Math.sin(dLng / 2).let { it * it }
    return 2 * r * Math.asin(Math.sqrt(h))
}

/** Compass bearing from a to b, 0° = north, clockwise — the marker's rotation. */
internal fun bearingDeg(a: LatLng, b: LatLng): Float {
    val la = Math.toRadians(a.latitude); val lb = Math.toRadians(b.latitude)
    val dl = Math.toRadians(b.longitude - a.longitude)
    val y = Math.sin(dl) * Math.cos(lb)
    val x = Math.cos(la) * Math.sin(lb) - Math.sin(la) * Math.cos(lb) * Math.cos(dl)
    return ((Math.toDegrees(Math.atan2(y, x)) + 360) % 360).toFloat()
}

/** Google's encoded-polyline format (the server's routePolyline). */
internal fun decodePolyline(encoded: String): List<LatLng> {
    val out = ArrayList<LatLng>()
    var i = 0; var lat = 0; var lng = 0
    while (i < encoded.length) {
        var shift = 0; var result = 0; var b: Int
        do { b = encoded[i++].code - 63; result = result or ((b and 0x1f) shl shift); shift += 5 } while (b >= 0x20 && i < encoded.length)
        lat += if (result and 1 != 0) (result shr 1).inv() else result shr 1
        shift = 0; result = 0
        if (i >= encoded.length) break
        do { b = encoded[i++].code - 63; result = result or ((b and 0x1f) shl shift); shift += 5 } while (b >= 0x20 && i < encoded.length)
        lng += if (result and 1 != 0) (result shr 1).inv() else result shr 1
        out += LatLng(lat / 1e5, lng / 1e5)
    }
    return out
}

private const val FOLLOW_MS = 5_000L
private const val PAN_GRACE_MS = 12_000L
