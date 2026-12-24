package com.neerly.mobile.feature.order

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.neerly.mobile.core.design.rupees
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neerly.mobile.R
import com.neerly.mobile.core.design.NeerlyColors
import com.neerly.mobile.core.design.NeerlyRadius
import com.neerly.mobile.data.dto.OrderResponse
import com.neerly.mobile.data.dto.OrderTrackingResponse

/** The code card's brown ink on amber (board #5A4310). */
private val CodeInk = androidx.compose.ui.graphics.Color(0xFF5A4310)

/**
 * User design v91 — the order while a driver has it: the map edge to edge with back and
 * Help floating over it, and a sheet saying where the driver is, with the delivery code.
 * ARRIVING turns the sheet into "Ravi is here" with the code large enough to read out.
 */
@Composable
internal fun LiveTrackingPage(
    order: OrderResponse,
    t: OrderTrackingResponse,
    code: String?,
    codeRequesting: Boolean,
    onRequestCode: () -> Unit,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onCancel: () -> Unit
) {
    val atDoor = order.status == "ARRIVING"
    val name = t.driverName?.substringBefore(' ') ?: stringResource(R.string.cust_lt_driver)
    val context = LocalContext.current
    val density = LocalDensity.current
    var sheetHeight by remember { mutableStateOf(0.dp) }

    Box(Modifier.fillMaxSize().background(NeerlyColors.Ink100)) {
        // Wait for the sheet to measure so the first framing already leaves room for it.
        if (com.neerly.mobile.BuildConfig.MAPS_ENABLED && sheetHeight > 0.dp) OrderLiveMap(
            t, Modifier.fillMaxSize(), fullScreen = true,
            // Keep the pins clear of the floating buttons and the sheet.
            contentPadding = PaddingValues(top = 96.dp, bottom = sheetHeight + 8.dp, start = 24.dp, end = 24.dp)
        )
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FloatingPill(onBack, stringResource(R.string.cust_tr_back_orders)) {
                Icon(Icons.Outlined.ChevronLeft, null, tint = NeerlyColors.Ink900, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.weight(1f))
            FloatingPill(onHelp, null) {
                Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.HelpOutline, null, tint = NeerlyColors.Ink900, modifier = Modifier.size(22.dp))
                    Text(stringResource(R.string.cust_lt_help), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                }
            }
        }

        Surface(
            color = NeerlyColors.Canvas,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            shadowElevation = 8.dp,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .onSizeChanged { sheetHeight = with(density) { it.height.toDp() } }
        ) {
            Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 8.dp)) {
                // The handle used to be decoration: it looked draggable and did nothing. A tap or a
                // drag now opens "Your order" — what's coming and what was paid, which the live
                // page didn't show at all.
                var showOrder by rememberSaveable { mutableStateOf(false) }
                val toggleLabel = stringResource(R.string.cust_tr_your_order)
                Box(Modifier.align(Alignment.CenterHorizontally).size(width = 96.dp, height = 24.dp)
                    .clickable(role = Role.Button, onClickLabel = toggleLabel) { showOrder = !showOrder }
                    .draggable(rememberDraggableState { d -> if (d < -6f) showOrder = true else if (d > 6f) showOrder = false },
                        Orientation.Vertical),
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(width = 36.dp, height = 4.dp).background(NeerlyColors.Ink300, RoundedCornerShape(2.dp)))
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(if (atDoor) R.string.cust_lt_label_door else R.string.cust_lt_label_on_way).uppercase(),
                            fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp,
                            color = if (atDoor) NeerlyColors.Ok else NeerlyColors.Warn)
                        Text(headline(atDoor, name, t), fontFamily = FontFamily.Serif, fontSize = 30.sp, lineHeight = 35.sp,
                            color = NeerlyColors.Ink900, modifier = Modifier.semantics { heading() })
                        subline(atDoor, name, t)?.let { Text(it, fontSize = 14.sp, color = NeerlyColors.Ink600) }
                    }
                    (t.driverPhone ?: t.shopPhone)?.let { phone ->
                        val label = if (t.driverPhone != null) stringResource(R.string.cust_lt_call, name) else stringResource(R.string.cust_lt_call_shop)
                        Box(Modifier.padding(start = 12.dp).size(54.dp).background(NeerlyColors.CustomerPrimary, CircleShape)
                            .clickable(role = Role.Button) { dial(context, phone) }.semantics { contentDescription = label },
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Call, null, tint = NeerlyColors.Paper, modifier = Modifier.size(24.dp))
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                CodeCard(atDoor, name, code, codeRequesting, onRequestCode)
                if (showOrder) {
                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(R.string.cust_tr_your_order), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = NeerlyColors.Ink600, modifier = Modifier.padding(bottom = 6.dp))
                    order.items.forEach { line ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text(stringResource(R.string.cust_qty_item, line.quantity, line.productName), Modifier.weight(1f),
                                fontSize = 15.sp, color = NeerlyColors.Ink900)
                            Text((line.unitPrice * java.math.BigDecimal(line.quantity)).rupees(), fontSize = 15.sp, color = NeerlyColors.Ink900)
                        }
                    }
                    Text(orderMoneyLine(order), fontSize = 14.sp, color = NeerlyColors.Ink600, modifier = Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (code != null) {
                        val share = stringResource(R.string.cust_lt_share_text, order.orderNumber, spaced(code), name)
                        Row(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { shareText(context, share) },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Icon(Icons.Outlined.IosShare, null, tint = NeerlyColors.CustomerPrimary, modifier = Modifier.size(20.dp))
                            Text(stringResource(R.string.cust_lt_send_family), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.CustomerPrimary)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    // On the way you can still cancel; at the door the useful fallback is the shop.
                    val (endLabel, endAction) = if (atDoor) stringResource(R.string.cust_lt_call_shop) to t.shopPhone?.let { p -> { dial(context, p) } }
                                                else stringResource(R.string.cust_tr_cancel) to onCancel
                    endAction?.let { act ->
                        Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = act), contentAlignment = Alignment.Center) {
                            Text(endLabel, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.Ink600)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun headline(atDoor: Boolean, name: String, t: OrderTrackingResponse): String {
    if (atDoor) return stringResource(R.string.cust_lt_here, name)
    val eta = t.etaSeconds ?: return stringResource(R.string.cust_tr_driver_on_way, name)
    if (eta < 60 || (t.routeDistanceMeters ?: Int.MAX_VALUE) < 80) return stringResource(R.string.cust_tr_driver_arriving_now, name)
    val m = ((eta + 59) / 60).toInt()
    return pluralStringResource(R.plurals.cust_tr_driver_min_away, m, m, name)
}

/** "3.4 km to go · delivered to you 5 times" — either half alone when the other isn't known. */
@Composable
private fun subline(atDoor: Boolean, name: String, t: OrderTrackingResponse): String? {
    if (atDoor) return stringResource(R.string.cust_lt_door_sub, name)
    val km = t.routeDistanceMeters?.takeIf { it >= 80 }?.let { stringResource(R.string.cust_lt_km_to_go, "%.1f".format(it / 1000.0)) }
    val n = t.deliveriesWithCustomer?.takeIf { it > 0 }
    // After "3.4 km to go · " the short half reads on; alone (the driver is under 80 m away)
    // it needs its subject, or the line is just "delivered to you once".
    val times = n?.let { pluralStringResource(if (km != null) R.plurals.cust_lt_delivered_times else R.plurals.cust_tr_delivered_times, it, it) }
    return listOfNotNull(km, times).joinToString(" · ").ifBlank { null }
}

/** Amber code card: a compact row on the way, the big read-it-out version at the door. */
@Composable
private fun CodeCard(atDoor: Boolean, name: String, code: String?, requesting: Boolean, onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(NeerlyColors.WarnSoft, RoundedCornerShape(NeerlyRadius.lg))
            .padding(horizontal = 20.dp, vertical = if (atDoor) 20.dp else 16.dp),
        horizontalAlignment = if (atDoor) Alignment.CenterHorizontally else Alignment.Start
    ) {
        if (code == null) {
            // This phone lost the code (reinstall, other device): get a fresh one rather than show nothing.
            Text(stringResource(R.string.cust_tr_code_missing), fontSize = 14.sp, color = CodeInk)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(if (requesting) R.string.cust_tr_code_getting else R.string.cust_tr_code_get),
                fontSize = 15.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.CustomerPrimary,
                modifier = Modifier.heightIn(min = 44.dp).clickable(enabled = !requesting, role = Role.Button, onClick = onRequest).padding(vertical = 10.dp))
            return@Column
        }
        if (atDoor) {
            Text(stringResource(R.string.cust_lt_your_code), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = CodeInk)
            Text(spaced(code), fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 56.sp, lineHeight = 62.sp,
                letterSpacing = 2.sp, color = NeerlyColors.Ink900, modifier = Modifier.padding(vertical = 6.dp))
            Text(stringResource(R.string.cust_lt_code_safe), fontSize = 14.sp, color = CodeInk, textAlign = TextAlign.Center)
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.cust_lt_code), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                Text(stringResource(R.string.cust_lt_code_ask, name), fontSize = 14.sp, color = CodeInk)
            }
            Text(spaced(code), fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 28.sp,
                letterSpacing = 1.4.sp, color = NeerlyColors.Ink900, maxLines = 1, softWrap = false)
        }
    }
}

/** White floating control over the map (back circle, Help pill). */
@Composable
private fun FloatingPill(onClick: () -> Unit, label: String?, content: @Composable () -> Unit) = Surface(
    onClick = onClick, color = androidx.compose.ui.graphics.Color.White, shape = RoundedCornerShape(NeerlyRadius.pill),
    shadowElevation = 3.dp,
    modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).let { m -> label?.let { l -> m.semantics { contentDescription = l } } ?: m }
) { Box(contentAlignment = Alignment.Center) { content() } }

/** "249222" → "249 222", as the driver reads it back. */
internal fun spaced(code: String): String = code.chunked(3).joinToString(" ")

private fun dial(context: Context, phone: String) {
    val number = phone.filter { it.isDigit() || it == '+' }.ifBlank { return }
    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .exceptionOrNull()?.takeIf { it !is ActivityNotFoundException }?.let { throw it }
}

private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
