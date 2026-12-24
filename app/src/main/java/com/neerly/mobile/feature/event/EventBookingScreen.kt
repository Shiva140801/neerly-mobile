package com.neerly.mobile.feature.event

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.neerly.mobile.R
import com.neerly.mobile.core.design.*
import com.neerly.mobile.data.config.LocalAppConfig
import java.time.format.DateTimeFormatter

/**
 * Board EventBooking — "Water for a function". One page: kind of event, date and arrive-by,
 * guests (with the suggested jars), the venue, then "Ask shops for a price".
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EventBookingScreen(
    onCreated: (String) -> Unit,
    onBack: () -> Unit,
    onTerms: () -> Unit = {},
    vm: EventBookingViewModel = hiltViewModel()
) {
    val s by vm.state.collectAsState()
    val cfg = LocalAppConfig.current
    val ctx = LocalContext.current
    val locale = com.neerly.mobile.core.util.AppLocale.locale
    val dayFmt = remember(locale) { DateTimeFormatter.ofPattern("EEE d MMM", locale) }
    val timeFmt = remember(locale) { DateTimeFormatter.ofPattern("h:mm a", locale) }
    val jars = EventBookingViewModel.suggestedJars(s.guests, cfg.eventGuestsPerJar)
    val askBy = s.date.minusDays(((cfg.eventMinAdvanceHours + 23) / 24).toLong())
    var pickAddress by remember { mutableStateOf(false) }

    BoondhPage(
        title = stringResource(R.string.cust_ev_title),
        subtitle = stringResource(R.string.cust_ev_sub),
        onBack = onBack,
        footer = {
            s.error?.let { Notice(it, Tone.Bad) }
            PrimaryButton(if (s.submitting) stringResource(R.string.cust_ev_sending) else stringResource(R.string.cust_ev_ask),
                { vm.submit(cfg.eventGuestsPerJar, onCreated) }, enabled = !s.submitting && s.address != null)
        }
    ) {
        if (s.loading) { item { LoadState(true, null, {}) }; return@BoondhPage }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                EventKind.entries.forEach { k -> BoondhChip(stringResource(k.label), s.kind == k) { vm.kind(k) } }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PickField(stringResource(R.string.cust_ev_date), s.date.format(dayFmt), Modifier.weight(1f)) {
                    android.app.DatePickerDialog(ctx, { _, y, m, d -> vm.date(java.time.LocalDate.of(y, m + 1, d)) },
                        s.date.year, s.date.monthValue - 1, s.date.dayOfMonth).apply {
                        datePicker.minDate = System.currentTimeMillis() + cfg.eventMinAdvanceHours * 3_600_000L
                    }.show()
                }
                PickField(stringResource(R.string.cust_ev_arrive_by), s.arriveBy.format(timeFmt), Modifier.weight(1f)) {
                    android.app.TimePickerDialog(ctx, { _, h, min -> vm.arriveBy(java.time.LocalTime.of(h, min)) },
                        s.arriveBy.hour, s.arriveBy.minute, false).show()
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().background(NeerlyColors.Paper, RoundedCornerShape(16.dp))
                .border(1.dp, NeerlyColors.Ink200, RoundedCornerShape(16.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.cust_ev_guests), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                        Text(stringResource(R.string.cust_ev_guests_hint, cfg.eventGuestsPerJar), fontSize = 14.sp, lineHeight = 19.sp, color = NeerlyColors.Ink600)
                    }
                    Stepper(s.guests, { vm.guests(s.guests - EventBookingViewModel.GUEST_STEP) }, { vm.guests(s.guests + EventBookingViewModel.GUEST_STEP) })
                }
                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(1.dp)) {
                    drawLine(NeerlyColors.Ink300, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.cust_ev_suggested), Modifier.weight(1f), fontSize = 16.sp, color = NeerlyColors.Ink900)
                    Text(pluralStringResource(R.plurals.cust_ev_jars_dispensers, jars, jars), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.cust_ev_venue), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.Ink600)
                OutlinedTextField(s.venue, vm::venue, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text(stringResource(R.string.cust_ev_venue_hint)) }, shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = NeerlyColors.Paper, focusedContainerColor = NeerlyColors.Paper,
                        unfocusedBorderColor = NeerlyColors.Ink300))
                // Shops are found by the delivery area; the board only shows the venue name.
                s.address?.let { a ->
                    Text(stringResource(R.string.cust_ev_area, com.neerly.mobile.feature.address.addressLabel(a.label), a.street, a.pincode),
                        fontSize = 14.sp, color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(role = Role.Button) { pickAddress = true }.padding(vertical = 6.dp))
                } ?: Notice(stringResource(R.string.cust_ev_no_address), Tone.Warn)
            }
        }
        item {
            Text(buildAnnotatedString {
                append(stringResource(R.string.cust_ev_note_collect)); append(" ")
                val ask = stringResource(R.string.cust_ev_note_ask_by, "\u0001", s.date.format(dayFmt))
                append(ask.substringBefore("\u0001"))
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)) { append(askBy.format(dayFmt)) }
                append(ask.substringAfter("\u0001")); append(" ")
            }, fontSize = 14.sp, lineHeight = 20.sp, color = NeerlyColors.Ink600)
            TextButton(onClick = onTerms, contentPadding = PaddingValues(0.dp), modifier = Modifier.widthIn(min = 1.dp)) {
                Text(stringResource(R.string.cust_ev_terms), color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }

    if (pickAddress) {
        AlertDialog(onDismissRequest = { pickAddress = false },
            title = { Text(stringResource(R.string.cust_ev_area_pick)) },
            text = {
                Column {
                    s.addresses.forEach { a ->
                        ChoiceRow("${com.neerly.mobile.feature.address.addressLabel(a.label)} · ${a.street}", s.address?.id == a.id,
                            onClick = { vm.address(a); pickAddress = false })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickAddress = false }) { Text(stringResource(R.string.cust_ev_close)) } })
    }
}

@Composable
private fun PickField(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.Ink600)
        Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).background(NeerlyColors.Paper, RoundedCornerShape(14.dp))
            .border(1.dp, NeerlyColors.Ink300, RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "$label $value" }, contentAlignment = Alignment.Center) {
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
        }
    }
}

@Composable
private fun Stepper(value: Int, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        OutlinedIconButton(onClick = onMinus, modifier = Modifier.size(48.dp), border = BorderStroke(1.dp, NeerlyColors.Ink300)) {
            Text("−", fontSize = 22.sp, color = NeerlyColors.Ink900) }
        Text("$value", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900, modifier = Modifier.widthIn(min = 44.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        OutlinedIconButton(onClick = onPlus, modifier = Modifier.size(48.dp), border = BorderStroke(1.dp, NeerlyColors.Ink300)) {
            Text("+", fontSize = 22.sp, color = NeerlyColors.Ink900) }
    }
}
