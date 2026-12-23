package com.neerly.mobile.feature.order

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neerly.mobile.R
import com.neerly.mobile.core.design.*
import com.neerly.mobile.data.dto.OrderResponse
import com.neerly.mobile.data.dto.OrderTimelineResponse
import com.neerly.mobile.data.dto.TimelineEntryDto
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val IST: ZoneId = ZoneId.of("Asia/Kolkata")

private fun parseInstant(iso: String?): Instant? = iso?.let { v ->
    runCatching { Instant.parse(v) }.recoverCatching { java.time.OffsetDateTime.parse(v).toInstant() }.getOrNull()
}

@Composable
private fun clock(at: Instant?): String = at?.atZone(IST)
    ?.format(DateTimeFormatter.ofPattern("h:mm a", com.neerly.mobile.core.util.AppLocale.locale)).orEmpty()

private fun initials(name: String?): String = name.orEmpty().split(' ').filter { it.isNotBlank() }.take(2)
    .joinToString("") { it.first().uppercase() }.ifBlank { "B" }

@Composable
private fun BackChevron(onBack: () -> Unit) {
    IconButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp).size(48.dp)) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.core_back),
            tint = NeerlyColors.Ink900, modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun itemsText(o: OrderResponse): String {
    val fmt = stringResource(R.string.cust_qty_item)
    return o.items.joinToString(", ") { String.format(fmt, it.quantity, it.productName) }
}

/**
 * User designs "Waiting for <shop> to accept" (the customer's shop is being asked) and
 * "Finding a shop near you" (no shop asked yet, or the order moved on to other shops). Both:
 * rings, serif title, a line on how long shops take, a live clock pill, four steps with the
 * first in turmeric, the order + delivery-code card, and two buttons. Pay first: an online
 * order is only offered once paid, and moving to another shop never charges twice.
 */
@Composable
fun WaitingForShop(
    o: OrderResponse, code: String?, shopPhone: String?, routing: com.neerly.mobile.data.dto.OrderRoutingResponse?,
    onBack: () -> Unit, onCancel: () -> Unit, onHelp: () -> Unit,
    /** The shop as last read — set only for a booked slot, so a paused shop isn't said to answer in minutes. */
    shopCard: com.neerly.mobile.data.dto.VendorCardResponse? = null
) {
    val cfg = com.neerly.mobile.data.config.LocalAppConfig.current
    val mins = (cfg.vendorAcceptWindowSec + 59) / 60
    // The customer's shop is being asked until routing says it moved on (or nobody's asked yet).
    val askingChosen = o.vendorId != null && routing?.chosenShop != false && routing?.asking != false
    if (askingChosen) {
        val shop = o.vendorName ?: stringResource(R.string.cust_the_shop)
        val since = parseInstant(routing?.offeredAt) ?: parseInstant(o.placedAt) ?: Instant.now()
        WaitLayout(o, code, onBack,
            rings = { ShopRings(initials(o.vendorName)) },
            title = stringResource(R.string.cust_wait_title, shop),
            // The design's two sentences; the "won't be charged twice" line only once the order has been re-routed.
            // A booked slot at a paused or closed shop: they answer once they're back, not in minutes.
            body = com.neerly.mobile.core.design.shopClosedLine(shopCard.takeIf { o.requestedSlotStart != null })
                ?.let { "$it. " + stringResource(R.string.cust_wait_closed_slot, slotPhrase(o)) }
                ?: (androidx.compose.ui.res.pluralStringResource(R.plurals.cust_wait_body, mins, mins) +
                    if ((routing?.shopsAsked ?: 0) > 1) " " + stringResource(R.string.cust_wait_reassure) else ""),
            pill = { secs -> stringResource(R.string.cust_wait_asked, secs) }, since = since,
            firstStep = stringResource(R.string.cust_wait_step_accepts),
            left = { CallShopButton(shopPhone, Modifier.weight(1f)) }, onCancel = onCancel, onHelp = onHelp)
    } else {
        val asked = routing?.shopsAsked ?: 0
        val since = parseInstant(routing?.firstOfferedAt) ?: parseInstant(o.placedAt) ?: Instant.now()
        WaitLayout(o, code, onBack,
            rings = { SearchRings() },
            title = stringResource(R.string.cust_find_title),
            body = if (asked > 0) androidx.compose.ui.res.pluralStringResource(R.plurals.cust_find_body, asked, asked) +
                " " + androidx.compose.ui.res.pluralStringResource(R.plurals.cust_find_body_tail, mins, mins)
                else androidx.compose.ui.res.pluralStringResource(R.plurals.cust_find_body_none, mins, mins),
            pill = { secs -> stringResource(R.string.cust_find_looking, secs) }, since = since,
            firstStep = stringResource(R.string.cust_find_step),
            left = { OutlinedPairButton(stringResource(R.string.cust_wait_help), NeerlyColors.Ink900, onHelp, Modifier.weight(1f)) },
            onCancel = onCancel, onHelp = null)
    }
}

@Composable
private fun WaitLayout(
    o: OrderResponse, code: String?, onBack: () -> Unit, rings: @Composable () -> Unit, title: String, body: String,
    pill: @Composable (String) -> String, since: Instant, firstStep: String,
    left: @Composable RowScope.() -> Unit, onCancel: () -> Unit, onHelp: (() -> Unit)?
) {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { now = Instant.now(); delay(1000) } }
    val secs = (java.time.Duration.between(since, now).seconds).coerceAtLeast(0)
    Scaffold(containerColor = NeerlyColors.Canvas, bottomBar = {
        Column(Modifier.fillMaxWidth().background(NeerlyColors.Canvas).navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                left()
                OutlinedPairButton(stringResource(R.string.cust_wait_cancel_free), NeerlyColors.Err, onCancel, Modifier.weight(1f))
            }
            // Waiting and Finding swap as routing moves on; the same space under the buttons on
            // both keeps Cancel in one spot, so a tap mid-switch isn't lost (final test 2026-11-12).
            if (onHelp != null) TextButton(onClick = onHelp, modifier = Modifier.height(48.dp)) {
                Text(stringResource(R.string.cust_wait_help), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.CustomerPrimary)
            } else Spacer(Modifier.height(48.dp))
        }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth()) { BackChevron(onBack) }
            rings()
            Spacer(Modifier.height(16.dp))
            Text(title, fontFamily = FontFamily.Serif, fontSize = 28.sp, lineHeight = 32.sp,
                textAlign = TextAlign.Center, color = NeerlyColors.Ink900)
            Spacer(Modifier.height(10.dp))
            Text(body, fontSize = 16.sp, lineHeight = 23.sp, textAlign = TextAlign.Center, color = NeerlyColors.Ink600)
            Spacer(Modifier.height(14.dp))
            Text(pill("%d:%02d".format(secs / 60, secs % 60)),
                Modifier.background(NeerlyColors.WarnSoft, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 6.dp),
                fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Warn)
            Spacer(Modifier.height(18.dp))
            // Four steps, the first in turmeric — it's the one happening now.
            val steps = listOf(firstStep, stringResource(R.string.cust_tr_step_packed),
                stringResource(R.string.cust_tr_step_on_way), stringResource(R.string.cust_tr_step_door))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                steps.forEachIndexed { i, label ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.fillMaxWidth().height(4.dp).background(if (i == 0) Boondh.Amber else NeerlyColors.Ink200, RoundedCornerShape(2.dp)))
                        Text(label, fontSize = 13.sp, fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal,
                            color = if (i == 0) NeerlyColors.Ink900 else NeerlyColors.Ink600, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Column(Modifier.fillMaxWidth().background(NeerlyColors.Paper, RoundedCornerShape(16.dp))
                .border(1.dp, NeerlyColors.Ink200, RoundedCornerShape(16.dp)).padding(horizontal = 18.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(itemsText(o), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                        Text(o.orderNumber, fontSize = 14.sp, color = NeerlyColors.Ink600)
                    }
                    Text(o.totalAmount.rupees(), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                }
                if (code != null) {
                    HorizontalDivider(color = NeerlyColors.Ink200, modifier = Modifier.padding(vertical = 12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.cust_wait_code_label), Modifier.weight(1f), fontSize = 15.sp, color = NeerlyColors.Ink600)
                        Text(code.chunked(3).joinToString(" "), fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
                            fontSize = 26.sp, letterSpacing = 3.sp, color = NeerlyColors.Ink900)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun OutlinedPairButton(text: String, color: Color, onClick: () -> Unit, modifier: Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 56.dp),
        shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, NeerlyColors.Ink300)) {
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)
    }
}

@Composable
private fun CallShopButton(shopPhone: String?, modifier: Modifier) {
    val context = LocalContext.current
    val number = shopPhone?.filter { it.isDigit() || it == '+' }?.ifBlank { null }
    OutlinedButton(onClick = {
        number?.let { runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL,
            android.net.Uri.parse("tel:$it"))) } }
    }, enabled = number != null, modifier = modifier.heightIn(min = 56.dp),
        shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, NeerlyColors.Ink300)) {
        Icon(Icons.Outlined.Call, null, tint = NeerlyColors.Ink900, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.cust_call_shop), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.Ink900)
    }
}

/** Pulsing rings around the shop's initials, with the turmeric clock badge. */
@Composable
private fun ShopRings(initials: String) {
    val pulse = rememberInfiniteTransition(label = "pulse")
    val ring by pulse.animateFloat(0.94f, 1.04f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "ring")
    Box(Modifier.size(200.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(196.dp).scale(ring).border(1.5.dp, NeerlyColors.Ink200, CircleShape))
        Box(Modifier.size(148.dp).scale(ring).background(Color(0xFFF3E7CB), CircleShape))
        Box(Modifier.size(98.dp).background(Color(0xFFFBEFD2), CircleShape))
        Box(Modifier.size(70.dp).background(NeerlyColors.CustomerPrimary, CircleShape), contentAlignment = Alignment.Center) {
            Text(initials, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = Color.White)
        }
        Box(Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 30.dp).size(24.dp)
            .background(Boondh.Amber, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Schedule, null, tint = NeerlyColors.Ink900, modifier = Modifier.size(16.dp))
        }
    }
}

/**
 * "Finding a shop": a water drop in the middle, shops (house badges) on the ring, and a
 * dashed turmeric line to the one being asked.
 */
@Composable
private fun SearchRings() {
    val pulse = rememberInfiniteTransition(label = "search")
    val ring by pulse.animateFloat(0.96f, 1.03f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "ring")
    Box(Modifier.size(210.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(206.dp).border(1.5.dp, NeerlyColors.Ink200, CircleShape))
        Box(Modifier.size(150.dp).scale(ring).background(Color(0xFFEDE5D6), CircleShape))
        Box(Modifier.size(86.dp).background(NeerlyColors.Water100, CircleShape), contentAlignment = Alignment.Center) {
            Icon(androidx.compose.material.icons.Icons.Filled.WaterDrop, null, tint = NeerlyColors.CustomerPrimary, modifier = Modifier.size(46.dp))
        }
        // Dashed line from the drop to the shop being asked (right badge).
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val c = androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2)
            val end = androidx.compose.ui.geometry.Offset(size.width * 0.89f, size.height * 0.42f)
            val start = c + (end - c) * 0.42f
            drawLine(Boondh.Amber, start, end, strokeWidth = 4f,
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        }
        HouseBadge(Modifier.align(Alignment.TopStart).padding(start = 24.dp, top = 40.dp), asked = false)
        HouseBadge(Modifier.align(Alignment.BottomStart).padding(start = 46.dp, bottom = 14.dp), asked = false)
        HouseBadge(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp, bottom = 34.dp), asked = true)
    }
}

@Composable
private fun HouseBadge(modifier: Modifier, asked: Boolean) {
    Box(modifier.size(if (asked) 32.dp else 28.dp)
        .background(if (asked) Color(0xFFFBEFD2) else NeerlyColors.Paper, CircleShape)
        .border(1.5.dp, if (asked) Boondh.Amber else NeerlyColors.Ink300, CircleShape), contentAlignment = Alignment.Center) {
        Icon(androidx.compose.material.icons.Icons.Outlined.Home, null,
            tint = if (asked) NeerlyColors.CustomerPrimary else NeerlyColors.Ink600, modifier = Modifier.size(if (asked) 18.dp else 16.dp))
    }
}

/**
 * User design for an ended order (cancelled / not delivered / delivered): status pill, serif
 * title, "<shop> · <order no.>", money card, a timeline of what happened, the bill, then
 * Order again + one help link.
 */
@Composable
fun EndedOrderPage(
    o: OrderResponse, t: OrderTimelineResponse?, reviewed: Boolean,
    onBack: () -> Unit, onOrderAgain: () -> Unit, onWallet: () -> Unit, onRefunds: () -> Unit,
    onHelp: () -> Unit, onIWasHome: () -> Unit, onRate: () -> Unit, onInvoice: () -> Unit, onPhoto: (String) -> Unit
) {
    val shop = o.vendorName ?: t?.shopName ?: stringResource(R.string.cust_the_shop)
    // The design's story skips "at your door" (the next line says what happened there).
    val entries = t?.entries.orEmpty().filter { it.kind != "ARRIVING" }
    val failed = o.status == "FAILED"
    val delivered = o.status == "DELIVERED"
    val noShop = failed && entries.none { it.kind == "NOT_DELIVERED" } && o.driverId == null
    val refund = entries.lastOrNull { it.kind == "REFUNDED" }
    val refunded = o.refundedAmount ?: refund?.amount
    val toWallet = (o.refundMode ?: refund?.refundMode) == "WALLET"
    val tripFee = (o.totalAmount - (refunded ?: o.totalAmount)).takeIf { it.signum() > 0 } ?: BigDecimal.ZERO

    val (pill, pillFg, pillBg) = when {
        delivered -> Triple(stringResource(R.string.cust_end_pill_delivered), NeerlyColors.Ok, NeerlyColors.OkSoft)
        failed && refunded != null -> Triple(stringResource(R.string.cust_end_pill_not_delivered_refunded), NeerlyColors.Warn, NeerlyColors.WarnSoft)
        failed -> Triple(stringResource(R.string.cust_end_pill_not_delivered), NeerlyColors.Warn, NeerlyColors.WarnSoft)
        else -> Triple(stringResource(R.string.cust_end_pill_cancelled), NeerlyColors.Err, NeerlyColors.ErrSoft)
    }
    val title = when {
        delivered -> stringResource(R.string.cust_end_title_delivered)
        noShop -> stringResource(R.string.cust_end_title_no_shop)
        failed -> stringResource(R.string.cust_end_title_failed)
        t?.cancelledBy == "CUSTOMER" -> stringResource(R.string.cust_end_title_you_cancelled)
        t?.cancelledBy == "SHOP" -> stringResource(R.string.cust_end_title_shop_cancelled, shop)
        else -> stringResource(R.string.cust_end_title_cancelled)
    }

    Scaffold(containerColor = NeerlyColors.Canvas, bottomBar = {
        Column(Modifier.fillMaxWidth().background(NeerlyColors.Canvas).navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (delivered) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!reviewed) SecondaryButton(stringResource(R.string.cust_oh_rate), onRate, modifier = Modifier.weight(1f), color = NeerlyColors.Ink900)
                // Feedback in but the tip didn't go through (or wasn't given): the review screen
                // retries only the tip, so send them back there rather than leaving no way to tip.
                else if (o.driverId != null && (o.tipAmount?.signum() ?: 0) == 0)
                    SecondaryButton(stringResource(R.string.cust_oh_add_tip), onRate, modifier = Modifier.weight(1f), color = NeerlyColors.Ink900)
                SecondaryButton(stringResource(R.string.cust_oh_invoice), onInvoice, modifier = Modifier.weight(1f), color = NeerlyColors.Ink900)
            }
            PrimaryButton(stringResource(R.string.cust_cxd_order_again), onOrderAgain)
            TextButton(onClick = if (failed && !noShop) onIWasHome else onHelp, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (failed && !noShop) stringResource(R.string.cust_fd_i_was_home) else stringResource(R.string.cust_tr_need_help),
                    fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.CustomerPrimary)
            }
        }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            BackChevron(onBack)
            Text(pill, Modifier.background(pillBg, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 4.dp),
                fontSize = 14.sp, fontWeight = FontWeight.Bold, color = pillFg)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PageTitle(title, size = 26)
                Text(stringResource(R.string.cust_end_sub, shop, o.orderNumber), fontSize = 15.sp, color = NeerlyColors.Ink600)
            }
            if (!delivered) MoneyCard(o, refund, refunded, toWallet, tripFee, onWallet, onRefunds)
            if (entries.isNotEmpty()) Timeline(o, entries, shop, onPhoto)
            BillCard(o, delivered, failed, refunded, tripFee)
            // Breathing room so the receipt's last line clears the sticky bar when scrolled to the end.
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MoneyCard(o: OrderResponse, refund: TimelineEntryDto?, refunded: BigDecimal?, toWallet: Boolean,
                      tripFee: BigDecimal, onWallet: () -> Unit, onRefunds: () -> Unit) {
    val back = o.moneyState == "REFUNDED" || refund?.refundState == "DONE"
    val pending = o.moneyState == "REFUND_PENDING" || refund?.refundState == "PENDING"
    val nothing = refunded == null && !pending
    Row(Modifier.fillMaxWidth().background(if (nothing) NeerlyColors.Ink100 else NeerlyColors.OkSoft, RoundedCornerShape(16.dp))
        .padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(34.dp).background(if (nothing) NeerlyColors.Ink500 else NeerlyColors.Ok, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.Undo, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(when {
                nothing -> stringResource(R.string.cust_end_nothing_charged)
                back && toWallet -> stringResource(R.string.cust_end_back_wallet, (refunded ?: BigDecimal.ZERO).rupees())
                back -> stringResource(R.string.cust_end_back_source, (refunded ?: BigDecimal.ZERO).rupees())
                else -> stringResource(R.string.cust_end_on_way, (refunded ?: o.totalAmount).rupees())
            }, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
            val at = parseInstant(refund?.at)
            val day = at?.atZone(IST)?.format(DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", com.neerly.mobile.core.util.AppLocale.locale))
            val fee = if (tripFee.signum() > 0) stringResource(R.string.cust_end_fee_kept, tripFee.rupees()) else stringResource(R.string.cust_end_no_fee)
            Text(if (nothing) (if (o.paymentMethod == "COD") stringResource(R.string.cust_end_cash_note) else stringResource(R.string.cust_end_not_taken))
                 else listOfNotNull(day, fee).joinToString(" · "),
                fontSize = 14.sp, lineHeight = 19.sp, color = NeerlyColors.Ink600)
        }
        if (!nothing) Text(if (toWallet) stringResource(R.string.cust_end_link_wallet) else stringResource(R.string.cust_end_link_refunds),
            Modifier.clickable(onClick = if (toWallet) onWallet else onRefunds).padding(6.dp),
            fontSize = 15.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.CustomerPrimary)
    }
}

@Composable
private fun Timeline(o: OrderResponse, entries: List<TimelineEntryDto>, shop: String, onPhoto: (String) -> Unit) {
    Column {
        entries.forEachIndexed { i, e ->
            val (dot, title, sub) = describe(o, e, shop)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(Modifier.width(22.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.padding(top = 4.dp).size(12.dp).background(dot, CircleShape))
                    if (i < entries.lastIndex) Box(Modifier.width(1.5.dp).weight(1f).background(NeerlyColors.Ink200))
                }
                Column(Modifier.weight(1f).padding(start = 8.dp, bottom = 12.dp)) {
                    Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                    if (sub != null || e.photoKey != null) Text(buildAnnotatedString {
                        sub?.let { append(it) }
                        if (e.photoKey != null) {
                            if (sub != null) append(" · ")
                            pushStyle(SpanStyle(color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.SemiBold))
                            append(stringResource(R.string.cust_end_photo)); pop()
                        }
                    }, fontSize = 13.sp, lineHeight = 18.sp, color = NeerlyColors.Ink600,
                        modifier = if (e.photoKey != null) Modifier.clickable { onPhoto(e.photoKey) } else Modifier)
                }
                Text(clock(parseInstant(e.at)), fontSize = 13.sp, color = NeerlyColors.Ink600, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun describe(o: OrderResponse, e: TimelineEntryDto, shop: String): Triple<Color, String, String?> {
    val first = { n: String? -> n?.substringBefore(' ') }
    return when (e.kind) {
        "PLACED" -> Triple(NeerlyColors.Ok, stringResource(R.string.cust_end_tl_placed), itemsText(o))
        "ACCEPTED" -> Triple(NeerlyColors.Ok, stringResource(R.string.cust_end_tl_accepted, e.shopName ?: shop), null)
        "DISPATCHED" -> Triple(NeerlyColors.Ok, stringResource(R.string.cust_end_tl_out), e.driverName)
        "ARRIVING" -> Triple(NeerlyColors.Ok, stringResource(R.string.cust_end_tl_at_door), first(e.driverName))
        "DELIVERED" -> Triple(NeerlyColors.Ok, stringResource(R.string.cust_end_tl_delivered),
            e.emptiesCollected?.takeIf { it > 0 }?.let { n -> androidx.compose.ui.res.pluralStringResource(R.plurals.cust_end_empties, n, n) })
        "CANCELLED" -> Triple(NeerlyColors.Err,
            when (e.actor) { "CUSTOMER" -> stringResource(R.string.cust_end_tl_you_cancelled)
                             "SHOP" -> stringResource(R.string.cust_end_tl_shop_cancelled, e.shopName ?: shop)
                             else -> stringResource(R.string.cust_end_tl_cancelled) },
            listOfNotNull(e.reason?.let { "“$it”" },
                if (e.beforeDispatch == true) stringResource(R.string.cust_end_tl_before_left) else null).joinToString(" · ").ifBlank { null })
        "NOT_DELIVERED" -> Triple(Color(0xFF9A6A0B), stringResource(R.string.cust_end_tl_not_delivered),
            // A code like NOT_HOME must never reach the customer; show the same words as the failed card.
            (e.note ?: e.reason?.let { stringResource(com.neerly.mobile.feature.order.redeliver.failedReasonRes(it)) })?.let { "“$it”" })
        "NO_SHOP" -> Triple(NeerlyColors.Err, stringResource(R.string.cust_end_tl_no_shop), null)
        "REFUNDED" -> {
            val amt = (e.amount ?: BigDecimal.ZERO).rupees()
            val where = if (e.refundMode == "WALLET") stringResource(R.string.cust_end_tl_to_wallet, amt) else stringResource(R.string.cust_end_tl_to_source, amt)
            val pendingNote = if (e.refundState == "PENDING") stringResource(R.string.cust_end_tl_on_way) else null
            if (e.actor == "CUSTOMER") Triple(NeerlyColors.Ok, stringResource(R.string.cust_end_tl_chose_refund), listOfNotNull(where, pendingNote).joinToString(" · "))
            else Triple(NeerlyColors.Ok, where, pendingNote)
        }
        "REDELIVERY_BOOKED" -> Triple(NeerlyColors.Ok, stringResource(R.string.cust_end_tl_redelivery), e.redeliveryOrderNumber)
        else -> Triple(NeerlyColors.Ink400, e.kind, null)
    }
}

@Composable
private fun BillCard(o: OrderResponse, delivered: Boolean, failed: Boolean, refunded: BigDecimal?, tripFee: BigDecimal) {
    Column(Modifier.fillMaxWidth().background(NeerlyColors.Paper, RoundedCornerShape(16.dp))
        .border(1.dp, NeerlyColors.Ink200, RoundedCornerShape(16.dp)).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        o.items.forEach { Leader(stringResource(R.string.cust_qty_item, it.quantity, it.productName), (it.unitPrice * BigDecimal(it.quantity)).rupees()) }
        if (o.deliveryFee.signum() > 0) Leader(stringResource(R.string.cust_delivery), o.deliveryFee.rupees())
        if (!delivered) {
            if (failed) Leader(stringResource(R.string.cust_end_trip_fee_kept), if (tripFee.signum() > 0) stringResource(R.string.cust_minus_amount, tripFee.rupees()) else stringResource(R.string.cust_cx_zero))
            else Leader(stringResource(R.string.cust_cxd_fee), if (tripFee.signum() > 0) stringResource(R.string.cust_minus_amount, tripFee.rupees()) else stringResource(R.string.cust_cx_zero))
        }
        HorizontalDivider(color = NeerlyColors.Ink200, modifier = Modifier.padding(vertical = 2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when { delivered -> stringResource(R.string.cust_end_paid); refunded != null -> stringResource(R.string.cust_end_refunded); else -> stringResource(R.string.cust_end_charged) },
                Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
            Text(when { delivered -> o.totalAmount.rupees(); refunded != null -> refunded.rupees(); else -> stringResource(R.string.cust_cx_zero) },
                fontFamily = FontFamily.Serif, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
        }
        // The driver's tip is outside the shop's bill: shown under it, never added to it.
        o.tipAmount?.takeIf { it.signum() > 0 }?.let {
            Text(stringResource(R.string.cust_tip_line, it.rupees()), fontSize = 14.sp, color = NeerlyColors.Ink600)
        }
    }
}

@Composable
private fun Leader(label: String, value: String) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(label, fontSize = 15.sp, color = NeerlyColors.Ink900)
        androidx.compose.foundation.Canvas(Modifier.weight(1f).height(10.dp).padding(horizontal = 8.dp)) {
            drawLine(NeerlyColors.Ink300, androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, size.height),
                strokeWidth = 2f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2f, 5f)))
        }
        Text(value, fontSize = 15.sp, color = NeerlyColors.Ink900)
    }
}
