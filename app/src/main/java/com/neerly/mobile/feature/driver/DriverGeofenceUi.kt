package com.neerly.mobile.feature.driver

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.neerly.mobile.R
import com.neerly.mobile.core.design.*

/** Watches this drop's delivery-radius status while the screen is up. */
@Composable
fun rememberGeofence(orderId: String, vm: DriverGeofenceViewModel = hiltViewModel()): Pair<GeofenceState, DriverGeofenceViewModel> {
    LaunchedEffect(orderId) { vm.watch(orderId) }
    val s by vm.state.collectAsState()
    return s to vm
}

/**
 * "You're 1.2 km from the door — get within 150 m to hand over", and the way out when the
 * customer really is elsewhere: ask the shop. Nothing shows while the driver is at the door.
 */
@Composable
fun GeofenceCard(orderId: String, g: GeofenceState, vm: DriverGeofenceViewModel, handOver: Boolean) {
    val st = g.status ?: return
    if (!g.blocked) {
        if (st.reason == "OVERRIDE") Notice(stringResource(R.string.drv_geo_approved), Tone.Ok)
        return
    }
    var asking by remember(orderId) { mutableStateOf(false) }
    var reason by remember(orderId) { mutableStateOf("") }
    BoondhCard {
        Text(when (st.reason) {
                "NO_FIX" -> stringResource(R.string.drv_geo_no_fix)
                "NO_PIN" -> stringResource(R.string.drv_geo_no_pin)
                else -> stringResource(if (handOver) R.string.drv_geo_far_hand_over else R.string.drv_geo_far_arrive,
                    distanceText(st.distanceM ?: 0), st.radiusM)
            }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.Warn)
        when (st.overrideStatus) {
            "PENDING" -> Text(stringResource(R.string.drv_geo_pending), fontSize = 14.sp, color = NeerlyColors.Ink700)
            "REJECTED" -> Text(st.overrideNote?.let { stringResource(R.string.drv_geo_rejected_note, it) } ?: stringResource(R.string.drv_geo_rejected),
                fontSize = 14.sp, color = NeerlyColors.Err)
        }
        g.error?.let { Notice(it, Tone.Bad) }
        if (st.overrideStatus != "PENDING") {
            if (!asking) TextButton(onClick = { asking = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.drv_geo_elsewhere), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            } else {
                OutlinedTextField(value = reason, onValueChange = { reason = it.take(300) }, minLines = 2,
                    placeholder = { Text(stringResource(R.string.drv_geo_ask_hint)) }, shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton(stringResource(R.string.drv_geo_cancel), { asking = false }, modifier = Modifier.weight(1f))
                    PrimaryButton(stringResource(R.string.drv_geo_ask_send), { vm.askShop(orderId, reason); asking = false },
                        enabled = reason.trim().length >= 3 && !g.asking, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
