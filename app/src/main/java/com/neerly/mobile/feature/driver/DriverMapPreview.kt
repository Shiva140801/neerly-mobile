package com.neerly.mobile.feature.driver

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.RoundCap
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.neerly.mobile.BuildConfig
import com.neerly.mobile.R
import com.neerly.mobile.core.design.NeerlyColors
import com.neerly.mobile.feature.order.decodePolyline
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * DNavigate / DNavigateShop: a look at where the driver is going before handing over to
 * Google Maps for turns — the rider, the pin, the road still to ride and "1.9 km · 7 min".
 * Tap opens it full screen with a recenter button. Without a Maps key this draws nothing
 * and the screen's own distance line stays the guide.
 */
@Composable
fun DriverMapCard(
    here: Pair<Double, Double>?,
    dest: Pair<Double, Double>?,
    route: DriverRoute?,
    toShop: Boolean,
    destLabel: String,
    modifier: Modifier = Modifier
) {
    if (!BuildConfig.MAPS_ENABLED || dest == null) return
    var full by remember { mutableStateOf(false) }
    val desc = stringResource(R.string.drv_map_open_full)
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(14.dp))
            .semantics { contentDescription = desc }) {
            DriverLegMap(here, dest, route, toShop, destLabel, interactive = false, Modifier.fillMaxSize())
            // The map itself eats taps; this transparent layer makes the whole card open full screen.
            Box(Modifier.fillMaxSize().clickable(role = Role.Button) { full = true })
            routeLine(route, here, dest)?.let { line ->
                Text(line, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Paper,
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                        .background(NeerlyColors.CustomerDark, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }
    }
    if (full) Dialog(onDismissRequest = { full = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(NeerlyColors.Canvas)) {
            val camera = rememberCameraPositionState()
            DriverLegMap(here, dest, route, toShop, destLabel, interactive = true, Modifier.fillMaxSize(), camera)
            val scope = rememberCoroutineScope()
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                routeLine(route, here, dest)?.let {
                    Text(it, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Paper,
                        modifier = Modifier.background(NeerlyColors.CustomerDark, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 8.dp))
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { full = false }, modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeerlyColors.Paper, contentColor = NeerlyColors.Ink900)) {
                    Text(stringResource(R.string.drv_map_close), fontWeight = FontWeight.SemiBold)
                }
            }
            Button(onClick = { scope.launch { frame(camera, here, dest, route, animate = true) } },
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp).heightIn(min = 52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeerlyColors.CustomerDark, contentColor = NeerlyColors.Paper)) {
                Text(stringResource(R.string.drv_map_recenter), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}

/** "1.9 km · 7 min" on a road route, "About 1.9 km away" otherwise (straight line × nothing — just honest). */
@Composable
private fun routeLine(route: DriverRoute?, here: Pair<Double, Double>?, dest: Pair<Double, Double>): String? = when {
    route != null && route.source == "GOOGLE" -> stringResource(R.string.drv_map_route,
        "%.1f".format(java.util.Locale.ENGLISH, route.distanceMeters / 1000.0), maxOf(1, ((route.etaSeconds + 59) / 60).toInt()))
    route != null -> stringResource(R.string.drv_km_from_you, "%.1f".format(java.util.Locale.ENGLISH, route.distanceMeters / 1000.0))
    here != null -> stringResource(R.string.drv_km_from_you, "%.1f".format(java.util.Locale.ENGLISH, kmBetween(here, dest)))
    else -> null
}

@Composable
private fun DriverLegMap(
    here: Pair<Double, Double>?, dest: Pair<Double, Double>, route: DriverRoute?, toShop: Boolean, destLabel: String,
    interactive: Boolean, modifier: Modifier, camera: CameraPositionState = rememberCameraPositionState()
) {
    val context = LocalContext.current
    val target = LatLng(dest.first, dest.second)
    val road = remember(route?.routePolyline) { route?.routePolyline?.let(::decodePolyline).orEmpty() }
    // The server snaps the rider onto the road: the route's first point is where they are.
    val rider = road.firstOrNull() ?: here?.let { LatLng(it.first, it.second) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (camera.position.target.latitude == 0.0) camera.position = CameraPosition.fromLatLngZoom(target, 15f) }
    LaunchedEffect(loaded, rider == null, road.size) { if (loaded) frame(camera, here, dest, route, animate = false) }
    GoogleMap(
        modifier = modifier, cameraPositionState = camera, onMapLoaded = { loaded = true },
        uiSettings = MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false, myLocationButtonEnabled = false,
            scrollGesturesEnabled = interactive, zoomGesturesEnabled = interactive, rotationGesturesEnabled = interactive,
            tiltGesturesEnabled = interactive)
    ) {
        val riderIcon = remember { mapIcon(context, R.drawable.ic_map_rider) }
        val destIcon = remember(toShop) { mapIcon(context, if (toShop) R.drawable.ic_map_shop else R.drawable.ic_map_home) }
        if (road.size >= 2) Polyline(points = road, color = NeerlyColors.CustomerPrimary, width = 14f,
            jointType = JointType.ROUND, startCap = RoundCap(), endCap = RoundCap())
        Marker(state = remember(target) { MarkerState(position = target) }, title = destLabel, icon = destIcon,
            anchor = if (toShop) Offset(0.5f, 0.5f) else Offset(0.5f, 1f))
        rider?.let { Marker(state = MarkerState(position = it), title = stringResource(R.string.drv_map_you), icon = riderIcon,
            anchor = Offset(0.5f, 0.5f), zIndex = 2f) }
    }
}

/** Fit the rider, the pin and the road; a single pin zooms to street level. */
private suspend fun frame(camera: CameraPositionState, here: Pair<Double, Double>?, dest: Pair<Double, Double>, route: DriverRoute?, animate: Boolean) {
    val pts = buildList {
        add(LatLng(dest.first, dest.second))
        here?.let { add(LatLng(it.first, it.second)) }
        route?.routePolyline?.let { addAll(decodePolyline(it)) }
    }
    runCatching {
        val update = if (pts.size == 1) CameraUpdateFactory.newLatLngZoom(pts[0], 16f)
            else CameraUpdateFactory.newLatLngBounds(LatLngBounds.builder().apply { pts.forEach(::include) }.build(), 90)
        if (animate) camera.animate(update, 600) else camera.move(update)
        if (camera.position.zoom > 17f) camera.move(CameraUpdateFactory.zoomTo(17f))
    }
}

private fun mapIcon(context: android.content.Context, res: Int): BitmapDescriptor {
    val d = androidx.core.content.ContextCompat.getDrawable(context, res)!!
    val bmp = android.graphics.Bitmap.createBitmap(d.intrinsicWidth, d.intrinsicHeight, android.graphics.Bitmap.Config.ARGB_8888)
    d.setBounds(0, 0, bmp.width, bmp.height); d.draw(android.graphics.Canvas(bmp))
    return BitmapDescriptorFactory.fromBitmap(bmp)
}

/** Driver → shop road route for the pickup and take-the-jars-back screens (the drop leg is polled by the home VM). */
@HiltViewModel
class DriverShopLegViewModel @Inject constructor(
    private val ops: DriverOpsApi,
    private val ticker: DriverLocationTicker
) : ViewModel() {
    private val _route = MutableStateFlow<DriverRoute?>(null)
    val route = _route.asStateFlow()
    private var watching: String? = null

    fun watch(orderId: String) {
        if (watching == orderId) return
        watching = orderId
        _route.value = null
        viewModelScope.launch {
            while (isActive && watching == orderId) {
                ticker.freshFix()?.let { fix ->
                    runCatching { ops.route(orderId, fix.latitude, fix.longitude, leg = "SHOP") }.onSuccess { _route.value = it }
                }
                delay(20_000)
            }
        }
    }
}
