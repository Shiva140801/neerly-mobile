package com.neerly.mobile.feature.review

import com.neerly.mobile.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import com.neerly.mobile.feature.checkout.findActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.neerly.mobile.core.design.*

/** What the customer can tap instead of typing (board 16). Sent as part of the review text. */
internal val RATE_TAGS = listOf(R.string.cust_rv_t_on_time, R.string.cust_rv_t_polite, R.string.cust_rv_t_clean, R.string.cust_rv_t_seal, R.string.cust_rv_t_upstairs, R.string.cust_rv_t_swap)
internal val VERDICTS = listOf(0, R.string.cust_rv_v1, R.string.cust_rv_v2, R.string.cust_rv_v3, R.string.cust_rv_v4, R.string.cust_rv_v5)

/** The review text the backend stores: picked tags first, then whatever was typed. */
internal fun reviewText(tags: Collection<String>, note: String, order: List<String>): String? =
    listOfNotNull(order.filter { it in tags }.joinToString(" · ").ifBlank { null }, note.trim().ifBlank { null })
        .joinToString("\n").ifBlank { null }

/**
 * Board RateOrder — one row of stars for the whole delivery (two rows read as a form; final
 * test 2026-11-12). The backend still keeps the delivery and water scores, so the one rating
 * fills both. "What stood out" chips and an optional note become the review text. No tip:
 * the backend has no tips yet.
 * The VM is the same instance the NavHost submits through (same back-stack entry), so the
 * screen can show its progress and errors.
 */
@Composable
fun ReviewSubmitScreen(
    orderId: String,
    vendorName: String,
    /** [tip] is null when the customer gave none; [activity] opens Razorpay when the wallet can't cover it. */
    onSubmit: (rating: Int, vendorRating: Int, waterQualityRating: Int, text: String?, tip: java.math.BigDecimal?, activity: android.app.Activity?) -> Unit,
    onBack: () -> Unit,
    vm: ReviewSubmitViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsState()
    var stars by remember { mutableIntStateOf(0) }
    var tip by remember { mutableStateOf<java.math.BigDecimal?>(null) }
    val activity = androidx.compose.ui.platform.LocalContext.current.findActivity()
    var note by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(setOf<String>()) }
    val o by vm.order.collectAsState()
    val hasJars by vm.hasJars.collectAsState()
    // Jar chips only when jars came: an ice bag has no seal to keep or empty to swap.
    val jarTags = setOf(R.string.cust_rv_t_clean, R.string.cust_rv_t_seal, R.string.cust_rv_t_swap)
    val tagLabels = RATE_TAGS.filter { hasJars || it !in jarTags }.map { stringResource(it) }
    // The route carries the shop name, or the order number when that's all the caller had.
    val isOrderNumber = Regex("^[A-Z]{3}-\\d").containsMatchIn(vendorName)
    val shop = vendorName.takeUnless { isOrderNumber }

    LaunchedEffect(orderId) { vm.loadOrder(orderId) }
    val driver = o?.driverName?.substringBefore(' ')?.takeIf { it.isNotBlank() }
    // Board RateOrder eyebrow: "Delivered Fri 6 Nov, 7:24 AM · BND-26-04194".
    val eyebrow = o?.let { t -> listOfNotNull(
        com.neerly.mobile.core.design.istTime(t.deliveredAt)?.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", com.neerly.mobile.core.util.AppLocale.locale))
            ?.let { stringResource(R.string.cust_rv_delivered_at, it) }, t.orderNumber).joinToString(" · ") }

    BoondhPage(
        title = if (driver != null) "" else stringResource(R.string.cust_rv_title),
        subtitle = if (driver != null) null else if (isOrderNumber) stringResource(R.string.cust_co_payment_desc, vendorName) else stringResource(R.string.cust_rv_from, vendorName),
        // Board RateOrder: no chevron — the eyebrow and "Skip" share the top row (drawn below).
        onBack = if (driver != null) null else onBack, backLabel = stringResource(R.string.cust_skip),
        topAction = { SkipButton(onBack) },
        footer = {
            state.error?.let { Notice(it, Tone.Bad) }
            state.notice?.let { Notice(it, Tone.Info) }
            PrimaryButton(when {
                state.submitting -> stringResource(R.string.cust_rv_sending)
                tip != null -> stringResource(R.string.cust_rv_send_tip, "₹" + tip!!.toPlainString())
                else -> stringResource(R.string.cust_rv_send)
            }, {
                onSubmit(stars, stars, stars, reviewText(picked, note, tagLabels), tip, activity)
            }, enabled = (stars in 1..5 || state.reviewed) && !state.submitting)
        }
    ) {
        if (driver != null) item {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(eyebrow.orEmpty(), Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.Ink600)
                    SkipButton(onBack)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Round initial tile, amber like the board.
                    Box(Modifier.size(72.dp).background(NeerlyColors.WarnSoft, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                        Text(driver.take(1).uppercase(), fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontWeight = FontWeight.Bold,
                            fontSize = 30.sp, color = NeerlyColors.Warn) }
                    PageTitle(stringResource(R.string.cust_rv_how_was, driver), 30)
                }
            }
        }
        item { StarRow(stringResource(R.string.cust_rv_delivery), stars) { stars = it } }
        item {
            // Board: "What stood out?" in sentence case; selected chips filled ink.
            Text(stringResource(R.string.cust_rv_stood_out).lowercase().replaceFirstChar { it.uppercase() },
                fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900, modifier = Modifier.padding(bottom = 8.dp))
            FlowRowCompat {
                tagLabels.forEach { t ->
                    val on = t in picked
                    FilterChip(selected = on, onClick = { picked = if (on) picked - t else picked + t },
                        label = { Text(t, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeerlyColors.Ink900, selectedLabelColor = NeerlyColors.Paper,
                            containerColor = NeerlyColors.Paper, labelColor = NeerlyColors.Ink900),
                        border = androidx.compose.material3.FilterChipDefaults.filterChipBorder(enabled = true, selected = on,
                            borderColor = NeerlyColors.Ink300, selectedBorderColor = NeerlyColors.Ink900),
                        modifier = Modifier.heightIn(min = 48.dp))
                }
            }
        }
        item {
            val optional = stringResource(R.string.cust_rv_optional)
            val shopLabel = shop
            val label = if (shopLabel != null) stringResource(R.string.cust_rv_anything_for, shopLabel) else stringResource(R.string.cust_rv_anything_else)
            Text(androidx.compose.ui.text.buildAnnotatedString {
                val cut = label.indexOf(optional).takeIf { it >= 0 } ?: label.length
                append(label.substring(0, cut))
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Normal, color = NeerlyColors.Ink600)); append(label.substring(cut)); pop()
            }, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = note, onValueChange = { if (it.length <= 1500) note = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                placeholder = { Text(stringResource(R.string.cust_rv_note_hint), color = NeerlyColors.Ink600) })
        }
        // Board RateOrder: "Say thanks with a tip — all of it goes to Ramesh". Only when a driver brought it.
        if (driver != null) item { TipPicker(driver, tip) { tip = it } }
    }
}

@Composable
private fun TipPicker(driver: String, tip: java.math.BigDecimal?, onTip: (java.math.BigDecimal?) -> Unit) {
    val cfg = com.neerly.mobile.data.config.LocalAppConfig.current
    val presets = listOf(10, 20, 30).map { java.math.BigDecimal(it) }
    var other by remember { mutableStateOf(tip != null && tip !in presets) }
    var otherText by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(androidx.compose.ui.text.buildAnnotatedString {
            append(stringResource(R.string.cust_rv_tip_title))
            pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Normal, color = NeerlyColors.Ink600))
            append(stringResource(R.string.cust_rv_tip_goes_to, driver)); pop()
        }, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            presets.forEach { p ->
                // Tap again to take the tip back off.
                TipChip("₹$p", !other && tip == p, Modifier.weight(1f)) { other = false; onTip(if (tip == p) null else p) }
            }
            TipChip(stringResource(R.string.cust_rv_tip_other), other, Modifier.weight(1f)) {
                other = !other; onTip(if (other) otherText.toBigDecimalOrNull()?.takeIf { it in cfg.tipMin..cfg.tipMax } else null)
            }
        }
        if (other) OutlinedTextField(value = otherText,
            onValueChange = { v -> otherText = v.filter(Char::isDigit).take(4)
                onTip(otherText.toBigDecimalOrNull()?.takeIf { it in cfg.tipMin..cfg.tipMax }) },
            singleLine = true, modifier = Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
            prefix = { Text("₹") },
            placeholder = { Text(stringResource(R.string.cust_rv_tip_other_hint, "₹" + cfg.tipMin.toPlainString(), "₹" + cfg.tipMax.toPlainString()), color = NeerlyColors.Ink600) })
    }
}

@Composable
private fun TipChip(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    Box(modifier.heightIn(min = 52.dp)
        .background(if (selected) NeerlyColors.CustomerSoft else NeerlyColors.Paper, shape)
        .border(if (selected) 2.dp else 1.dp, if (selected) NeerlyColors.CustomerPrimary else NeerlyColors.Ink300, shape)
        .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
    }
}

@Composable
private fun SkipButton(onSkip: () -> Unit) =
    androidx.compose.material3.TextButton(onClick = onSkip, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(R.string.cust_skip), color = NeerlyColors.CustomerPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }

@Composable
private fun StarRow(title: String, rating: Int, onRate: (Int) -> Unit) {
    // Board RateOrder: no card and no label — big amber stars under the question, the verdict word under them.
    // [title] only names the stars for TalkBack.
    androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.offset(x = (-8).dp)) {
            for (i in 1..5) {
                val on = i <= rating
                val cd = androidx.compose.ui.res.pluralStringResource(R.plurals.cust_rv_star_cd, i, i, title)
                IconButton(onClick = { onRate(i) }, modifier = Modifier.size(52.dp).semantics {
                    role = Role.RadioButton; selected = i == rating
                    contentDescription = cd
                }) {
                    Text(if (on) "★" else "☆", fontSize = 40.sp, color = if (on) Boondh.Amber else NeerlyColors.Ink400)
                }
            }
        }
        if (rating > 0) Text(stringResource(VERDICTS[rating]), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.Ink600)
    }
}

/** Wrapping chip row without pulling the experimental FlowRow API into callers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowCompat(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}
