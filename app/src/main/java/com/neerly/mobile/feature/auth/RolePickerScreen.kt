package com.neerly.mobile.feature.auth

import com.neerly.mobile.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import com.neerly.mobile.core.design.NeerlyColors
import com.neerly.mobile.core.design.NeerlyRadius
import com.neerly.mobile.core.design.NeerlySpacing

/** S-AUTH-ROL-01 — Role picker for multi-role users (user design: illustrated cards, "Remember my choice"). */
@Composable
fun RolePickerScreen(
    grantedRoles: List<String>,
    onRoleSelected: (role: String, remember: Boolean) -> Unit,
    currentRole: String? = null,
    onBack: (() -> Unit)? = null,
    vm: RolePickerViewModel = androidx.hilt.navigation.compose.hiltViewModel()
) {
    LaunchedEffect(Unit) { vm.load(grantedRoles.contains(PortalRole.VENDOR)) }
    val shop by vm.shop.collectAsState()
    // Ticked by default, as drawn: most people use one face of the app day to day.
    var rememberChoice by remember { mutableStateOf(true) }
    onBack?.let { androidx.activity.compose.BackHandler(onBack = it) }
    val current = PortalRole.of(listOfNotNull(currentRole)).firstOrNull()
    fun pick(role: String) { if (onBack != null && current == role) onBack() else onRoleSelected(role, rememberChoice) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NeerlyColors.Canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = NeerlySpacing.x5)
    ) {
        onBack?.let { back ->
            TextButton(onClick = back, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("‹ " + stringResource(R.string.core_role_back), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    color = NeerlyColors.CustomerPrimary)
            }
        }
        Spacer(Modifier.height(if (onBack == null) 56.dp else 8.dp))
        Text(
            stringResource(R.string.cust_role_title),
            fontSize = 32.sp, lineHeight = 38.sp,
            fontFamily = FontFamily.Serif,
            color = NeerlyColors.Ink900,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(NeerlySpacing.x3))
        val can = listOfNotNull(
            "c".takeIf { grantedRoles.contains(PortalRole.CUSTOMER) },
            "v".takeIf { grantedRoles.contains(PortalRole.VENDOR) },
            "d".takeIf { grantedRoles.contains(PortalRole.DRIVER) }).joinToString("")
        // Whole sentences per combination — translations can't be stitched from fragments.
        val canText = when (can) {
            "cvd" -> R.string.cust_role_can_all; "cv" -> R.string.cust_role_can_cust_shop
            "cd" -> R.string.cust_role_can_cust_drive; "vd" -> R.string.cust_role_can_shop_drive
            else -> R.string.cust_role_can_one
        }
        Text(stringResource(canText), fontSize = 15.sp, lineHeight = 22.sp, color = NeerlyColors.Ink600)

        Spacer(Modifier.height(24.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (grantedRoles.contains(PortalRole.CUSTOMER)) RoleCard(
                stringResource(R.string.cust_role_order), stringResource(R.string.cust_role_order_sub),
                stringResource(R.string.cust_role_order_go), { pick(PortalRole.CUSTOMER) }) { JarArt() }
            if (grantedRoles.contains(PortalRole.VENDOR)) RoleCard(
                stringResource(R.string.cust_role_shop), shop?.shopName ?: stringResource(R.string.cust_role_shop_sub),
                stringResource(R.string.cust_role_shop_go), { pick(PortalRole.VENDOR) },
                badge = shop?.ordersWaiting?.takeIf { it > 0 }?.toInt()?.let {
                    androidx.compose.ui.res.pluralStringResource(R.plurals.cust_role_orders_waiting, it, it) }) { ShopArt() }
            if (grantedRoles.contains(PortalRole.DRIVER)) RoleCard(
                stringResource(R.string.cust_role_drive), stringResource(R.string.cust_role_drive_sub),
                stringResource(R.string.cust_role_drive_go), { pick(PortalRole.DRIVER) }) { VanArt() }
        }

        Spacer(Modifier.height(24.dp))

        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth()
                .toggleable(value = rememberChoice, role = androidx.compose.ui.semantics.Role.Checkbox) { rememberChoice = it }
                .padding(vertical = 4.dp)
        ) {
            Box(
                Modifier.padding(top = 2.dp).size(24.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (rememberChoice) NeerlyColors.Ink900 else NeerlyColors.Paper)
                    .border(if (rememberChoice) 0.dp else 1.5.dp, NeerlyColors.Ink300, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (rememberChoice) Icon(Icons.Filled.Check, null, tint = NeerlyColors.Paper, modifier = Modifier.size(16.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.cust_role_remember), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                Text(stringResource(R.string.cust_role_remember_sub), fontSize = 15.sp, lineHeight = 21.sp, color = NeerlyColors.Ink600)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** Card from the design: serif title, one line about it, an arrow link, the drawing bottom-right. */
@Composable
private fun RoleCard(title: String, subtitle: String, action: String, onClick: () -> Unit, badge: String? = null, art: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(NeerlyRadius.lg),
        color = NeerlyColors.Paper,
        border = androidx.compose.foundation.BorderStroke(1.dp, NeerlyColors.Ink300),
        modifier = Modifier.fillMaxWidth().heightIn(min = 190.dp)
    ) {
        Row(Modifier.padding(start = 20.dp, end = 16.dp, top = 20.dp, bottom = 18.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f).heightIn(min = 152.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(title, fontFamily = FontFamily.Serif, fontSize = 26.sp, lineHeight = 31.sp, color = NeerlyColors.Ink900)
                    Spacer(Modifier.height(8.dp))
                    Text(subtitle, fontSize = 15.sp, lineHeight = 21.sp, color = NeerlyColors.Ink600)
                    // "● 2 orders waiting" — amber, like the shop's new-order cues.
                    badge?.let {
                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.background(NeerlyColors.WarnSoft, RoundedCornerShape(NeerlyRadius.pill)).padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Box(Modifier.size(7.dp).background(com.neerly.mobile.core.design.Boondh.Amber, androidx.compose.foundation.shape.CircleShape))
                            Text(it, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Warn)
                        }
                    }
                }
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(action, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.CustomerPrimary)
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = NeerlyColors.CustomerPrimary, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            art()
        }
    }
}

private val ArtInk = Color(0xFF1B2133)

/** 20L jar: navy cap, outlined neck and body, two hoop lines, a drop in the middle. */
@Composable
private fun JarArt() = Canvas(Modifier.size(width = 64.dp, height = 96.dp).clearAndSetSemantics { }) {
    val w = size.width; val h = size.height; val sw = 2.5.dp.toPx(); val stroke = Stroke(sw)
    drawRoundRect(NeerlyColors.CustomerPrimary, Offset(w * 0.30f, 0f), Size(w * 0.40f, h * 0.10f), CornerRadius(sw))
    drawRect(ArtInk, Offset(w * 0.38f, h * 0.10f), Size(w * 0.24f, h * 0.08f), style = stroke)
    val body = Offset(sw / 2, h * 0.18f); val bodySize = Size(w - sw, h * 0.82f - sw / 2)
    drawRoundRect(NeerlyColors.CustomerSofter, body, bodySize, CornerRadius(w * 0.26f))
    drawRoundRect(ArtInk, body, bodySize, CornerRadius(w * 0.26f), style = stroke)
    listOf(0.40f, 0.86f).forEach { y -> drawLine(NeerlyColors.Ink400, Offset(sw, h * y), Offset(w - sw, h * y), 1.5.dp.toPx()) }
    val cx = w / 2; val top = h * 0.50f; val r = w * 0.17f; val cy = h * 0.68f
    drawPath(Path().apply {
        moveTo(cx, top); cubicTo(cx + r * 0.3f, top + r * 0.6f, cx + r, cy - r * 0.6f, cx + r, cy)
        arcTo(androidx.compose.ui.geometry.Rect(cx - r, cy - r, cx + r, cy + r), 0f, 180f, false)
        cubicTo(cx - r, cy - r * 0.6f, cx - r * 0.3f, top + r * 0.6f, cx, top); close()
    }, NeerlyColors.CustomerPrimary)
}

/** Corner shop: dark sign board, amber-and-white awning, navy door, window with two jars. */
@Composable
private fun ShopArt() = Canvas(Modifier.size(width = 100.dp, height = 90.dp).clearAndSetSemantics { }) {
    val w = size.width; val h = size.height; val sw = 2.5.dp.toPx(); val stroke = Stroke(sw)
    drawRoundRect(ArtInk, Offset(w * 0.27f, 0f), Size(w * 0.46f, h * 0.13f), CornerRadius(sw))
    drawLine(Color(0xFFF5E6C4), Offset(w * 0.34f, h * 0.065f), Offset(w * 0.66f, h * 0.065f), 1.5.dp.toPx())
    val aTop = h * 0.20f; val aBot = h * 0.38f
    val awning = Path().apply { moveTo(w * 0.07f, aTop); lineTo(w * 0.93f, aTop); lineTo(w * 0.98f, aBot); lineTo(w * 0.02f, aBot); close() }
    drawPath(awning, Color.White)
    // Five equal slices along the slanted awning; amber on 1st, 3rd and 5th.
    val top = { i: Int -> w * (0.07f + 0.86f * i / 5f) }
    val bot = { i: Int -> w * (0.02f + 0.96f * i / 5f) }
    for (i in 0 until 5 step 2) drawPath(Path().apply {
        moveTo(top(i), aTop); lineTo(top(i + 1), aTop); lineTo(bot(i + 1), aBot); lineTo(bot(i), aBot); close()
    }, com.neerly.mobile.core.design.Boondh.Amber)
    drawPath(awning, ArtInk, style = stroke)
    drawRect(Color.White, Offset(w * 0.10f, aBot), Size(w * 0.80f, h * 0.62f - aBot + h * 0.35f))
    drawLine(ArtInk, Offset(w * 0.10f, aBot), Offset(w * 0.10f, h * 0.97f), sw)
    drawLine(ArtInk, Offset(w * 0.90f, aBot), Offset(w * 0.90f, h * 0.97f), sw)
    drawRect(NeerlyColors.CustomerPrimary, Offset(w * 0.18f, h * 0.53f), Size(w * 0.20f, h * 0.44f))
    drawCircle(Color.White, 1.6.dp.toPx(), Offset(w * 0.34f, h * 0.76f))
    drawRect(ArtInk, Offset(w * 0.47f, h * 0.53f), Size(w * 0.34f, h * 0.24f), style = stroke)
    drawRect(NeerlyColors.CustomerPrimary, Offset(w * 0.55f, h * 0.61f), Size(w * 0.06f, h * 0.13f))
    drawRect(NeerlyColors.CustomerPrimary, Offset(w * 0.65f, h * 0.61f), Size(w * 0.06f, h * 0.13f))
    drawLine(ArtInk, Offset(0f, h * 0.97f), Offset(w, h * 0.97f), sw)
}

/** Delivery van for the driver card, drawn in the same line style. */
@Composable
private fun VanArt() = Canvas(Modifier.size(width = 100.dp, height = 72.dp).clearAndSetSemantics { }) {
    val w = size.width; val h = size.height; val sw = 2.5.dp.toPx(); val stroke = Stroke(sw)
    val van = Path().apply {
        moveTo(w * 0.04f, h * 0.10f); lineTo(w * 0.64f, h * 0.10f); lineTo(w * 0.64f, h * 0.28f)
        lineTo(w * 0.82f, h * 0.28f); lineTo(w * 0.96f, h * 0.52f); lineTo(w * 0.96f, h * 0.80f); lineTo(w * 0.04f, h * 0.80f); close()
    }
    drawPath(van, Color.White); drawPath(van, ArtInk, style = stroke)
    drawRect(com.neerly.mobile.core.design.Boondh.Amber, Offset(w * 0.04f + sw / 2, h * 0.50f), Size(w * 0.60f - sw / 2, h * 0.10f))
    drawPath(Path().apply { moveTo(w * 0.70f, h * 0.36f); lineTo(w * 0.80f, h * 0.36f); lineTo(w * 0.88f, h * 0.52f); lineTo(w * 0.70f, h * 0.52f); close() },
        NeerlyColors.CustomerSofter)
    listOf(0.24f, 0.78f).forEach { x ->
        drawCircle(NeerlyColors.CustomerPrimary, h * 0.13f, Offset(w * x, h * 0.82f))
        drawCircle(Color.White, h * 0.05f, Offset(w * x, h * 0.82f))
    }
}
