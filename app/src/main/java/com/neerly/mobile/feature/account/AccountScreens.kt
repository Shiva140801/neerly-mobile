package com.neerly.mobile.feature.account

import android.content.Intent
import androidx.compose.ui.res.stringResource
import com.neerly.mobile.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neerly.mobile.core.design.*
import com.neerly.mobile.core.util.userMessage
import com.neerly.mobile.data.api.NeerlyApi
import com.neerly.mobile.data.config.LocalAppConfig
import com.neerly.mobile.data.dto.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException
import javax.inject.Inject

// ============================== Refunds (boards 51–53) ==============================

data class RefundsUiState(val loading: Boolean = true, val refunds: List<RefundResponse> = emptyList(),
                          val me: UserSummary? = null, val error: String? = null)

@HiltViewModel
class RefundsViewModel @Inject constructor(private val api: NeerlyApi, private val strings: com.neerly.mobile.core.util.Strings) : ViewModel() {
    private val _s = MutableStateFlow(RefundsUiState()); val state = _s.asStateFlow()
    init { load() }
    fun load() {
        _s.value = _s.value.copy(loading = true, error = null)
        viewModelScope.launch {
            runCatching { api.myRefunds().content to runCatching { api.me() }.getOrNull() }
                .onSuccess { (r, me) -> _s.value = RefundsUiState(false, r, me) }
                .onFailure { _s.value = RefundsUiState(false, error = it.userMessage("refunds", R.string.acct_refunds_load_failed, strings)) }
        }
    }

    /** Re-read in the background (poll / return / push): keep the list on screen, ignore a blip. */
    fun refresh() {
        viewModelScope.launch {
            runCatching { api.myRefunds().content }.onSuccess { r -> _s.value = _s.value.copy(loading = false, error = null, refunds = r) }
        }
    }
}

/** A refund still moving (requested → approved → processing) — worth re-checking. */
internal fun refundMoving(status: String) = status in setOf("REQUESTED", "APPROVED", "PROCESSING")
/** How often an open refund or thread re-checks while it's on screen. */
internal const val LIVE_RECHECK_MS = 15_000L

private fun refundDone(r: RefundResponse) = r.status == "COMPLETED"
@Composable
private fun refundTitle(r: RefundResponse) = when {
    r.reason.startsWith("Automatic: order cancelled") -> stringResource(R.string.acct_refund_cancelled_order)
    r.reason.startsWith("Automatic") -> stringResource(R.string.acct_refund_undelivered_order)
    else -> r.reason.replaceFirstChar { it.uppercase() }
}
@Composable
private fun refundTo(mode: String) = if (mode == "WALLET") stringResource(R.string.acct_refund_to_wallet) else stringResource(R.string.acct_refund_to_how_paid)

@Composable
fun RefundsScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onSetting: () -> Unit, vm: RefundsViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    // A refund moves on the server (approved, sent): show it without a manual refresh.
    OnReturn(vm::refresh)
    com.neerly.mobile.core.util.OnLiveChange(action = vm::refresh)
    com.neerly.mobile.core.util.LivePoll(s.refunds.any { refundMoving(it.status) }, LIVE_RECHECK_MS, vm::refresh)
    val dest = s.me?.let { if (it.refundDestination == "WALLET") stringResource(R.string.acct_refunds_go_wallet) else stringResource(R.string.acct_refunds_go_source) }
    // Board Refunds: where refunds go as a card with Change; on-the-way framed in indigo;
    // done ones as hairline rows with the amount in green.
    BoondhPage(stringResource(R.string.acct_profile_refunds), onBack = onBack) {
        dest?.let { d -> item {
            Row(Modifier.fillMaxWidth().background(NeerlyColors.Paper, RoundedCornerShape(14.dp))
                .border(1.dp, NeerlyColors.Ink200, RoundedCornerShape(14.dp))
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onSetting)
                .padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(d, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.Ink900)
                Text(stringResource(R.string.cust_cart2_change), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.CustomerPrimary)
            }
        } }
        if (s.loading || s.error != null || s.refunds.isEmpty()) {
            item { LoadState(s.loading, s.error, vm::load, stringResource(R.string.acct_refunds_empty), stringResource(R.string.acct_refunds_empty_body)) }
            return@BoondhPage
        }
        val (onWay, done) = s.refunds.partition { !refundDone(it) }
        if (onWay.isNotEmpty()) { item { SectionLabel(stringResource(R.string.acct_refunds_on_way)) }
            items(onWay, key = { it.id }) { r -> BoondhCard(Modifier.border(2.dp, if (r.status == "FAILED") NeerlyColors.Err else NeerlyColors.CustomerPrimary, RoundedCornerShape(14.dp)),
                onClick = { onOpen(r.id) }) {
                InfoRow(refundTitle(r), stringResource(R.string.acct_refunds_row_asked, refundTo(r.refundMode), shortDay(r.requestedAt)), r.amount.rupees())
                if (r.status == "FAILED") Pill(stringResource(R.string.acct_refunds_attention), Tone.Bad)
            } } }
        if (done.isNotEmpty()) { item { SectionLabel(stringResource(R.string.acct_refunds_done), Modifier.padding(top = 8.dp)) }
            items(done, key = { it.id }) { r -> ListRow(onClick = { onOpen(r.id) }, divider = r != done.last()) {
                Column(Modifier.weight(1f)) {
                    Text(refundTitle(r), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                    Text(stringResource(R.string.acct_refunds_row_done, refundTo(r.refundMode), shortDay(r.completedAt ?: r.requestedAt)),
                        fontSize = 14.sp, color = NeerlyColors.Ink600)
                }
                Text(r.amount.rupees(), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ok)
            } } }
    }
}

data class RefundDetailUiState(val loading: Boolean = true, val refund: RefundResponse? = null, val error: String? = null)

@HiltViewModel
class RefundDetailViewModel @Inject constructor(private val api: NeerlyApi, saved: SavedStateHandle, private val strings: com.neerly.mobile.core.util.Strings) : ViewModel() {
    private val id: String = checkNotNull(saved["refundId"])
    private val _s = MutableStateFlow(RefundDetailUiState()); val state = _s.asStateFlow()
    init { load() }
    fun load() { viewModelScope.launch {
        _s.value = RefundDetailUiState(loading = true)
        runCatching { api.refund(id) }.onSuccess { _s.value = RefundDetailUiState(false, it) }
            .onFailure { _s.value = RefundDetailUiState(false, error = it.userMessage("refund", R.string.acct_refund_load_failed, strings)) }
    } }

    /** Background re-read that keeps the refund on screen (no spinner, no error on a blip). */
    fun refresh() { viewModelScope.launch {
        runCatching { api.refund(id) }.onSuccess { _s.value = RefundDetailUiState(false, it) }
    } }
}

/** "Fri 6 Nov · 6:12 PM" in IST, in the app's language. */
private fun dayClock(iso: String?): String = istTime(iso)?.format(
    java.time.format.DateTimeFormatter.ofPattern("EEE d MMM · h:mm a", com.neerly.mobile.core.util.AppLocale.locale)) ?: ""

/**
 * Board RefundDetail: what it's for and the order, the amount large, where it goes, then
 * three steps (started → sent → shows in your account) with times and the bank ref, the
 * UPI-is-slow tip, and "Not in your account by <date>?" at the foot.
 */
@Composable
fun RefundDetailScreen(onBack: () -> Unit, onSetting: () -> Unit, onHelp: () -> Unit, vm: RefundDetailViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    OnReturn(vm::refresh)
    com.neerly.mobile.core.util.OnLiveChange(action = vm::refresh)
    com.neerly.mobile.core.util.LivePoll(s.refund?.let { refundMoving(it.status) } == true, LIVE_RECHECK_MS, vm::refresh)
    val cfg = LocalAppConfig.current
    val r = s.refund
    val wallet = r?.refundMode == "WALLET"
    // The last day the bank should take: started + the slowest working-day count.
    val byDay = r?.let { istTime(it.approvedAt ?: it.requestedAt)?.toLocalDate()?.let { d ->
        var day = d; var left = cfg.refundDaysMax
        while (left > 0) { day = day.plusDays(1); if (day.dayOfWeek.value < 6) left-- }
        day.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", com.neerly.mobile.core.util.AppLocale.locale)) } }
    BoondhPage(if (r == null) stringResource(R.string.acct_refund) else "", onBack = onBack, backLabel = stringResource(R.string.acct_profile_refunds),
        footer = if (r == null) null else ({
            if (wallet) SecondaryButton(stringResource(R.string.acct_refunds_change_dest), onSetting)
            else SecondaryButton(byDay?.let { stringResource(R.string.acct_refund_not_by, it) } ?: stringResource(R.string.acct_refund_help, cfg.refundDaysMax), onHelp)
        })) {
        if (r == null) { item { LoadState(s.loading, s.error, vm::load) }; return@BoondhPage }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(r.orderNumber?.let { stringResource(R.string.acct_refund_for_order, refundTitle(r).lowercase(com.neerly.mobile.core.util.AppLocale.locale), it) }
                    ?: refundTitle(r), fontSize = 15.sp, color = NeerlyColors.Ink600)
                Text(r.amount.rupees(), fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 56.sp, lineHeight = 62.sp,
                    color = NeerlyColors.Ink900, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.acct_refund_to_dest, refundTo(r.refundMode)), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
            }
        }
        item {
            val done = refundDone(r)
            val sent = r.status in setOf("PROCESSING", "COMPLETED") || r.completedAt != null
            Column {
                RefundStep(refundStartTitle(r), dayClock(r.requestedAt), filled = true, last = false)
                RefundStep(if (wallet) stringResource(R.string.acct_refund_step_wallet) else stringResource(R.string.acct_refund_step_bank),
                    listOfNotNull(dayClock(r.completedAt ?: r.approvedAt).takeIf { sent && it.isNotEmpty() },
                        r.razorpayRefundId?.let { stringResource(R.string.acct_refund_ref, it) }).joinToString(" · ")
                        .ifEmpty { stringResource(R.string.acct_refund_in_progress) }, filled = sent, last = false)
                RefundStep(stringResource(R.string.acct_refund_shows),
                    if (wallet) stringResource(R.string.acct_refund_instantly)
                    else listOfNotNull(stringResource(R.string.acct_working_days, cfg.refundDaysMin, cfg.refundDaysMax),
                        byDay?.let { stringResource(R.string.acct_refund_by, it) }).joinToString(" · "),
                    filled = done && wallet, last = true)
            }
        }
        when {
            r.status == "FAILED" -> item { Notice(stringResource(R.string.acct_refund_failed, r.failureReason ?: stringResource(R.string.acct_refund_bank_declined)), Tone.Bad) }
            !wallet -> item {
                Text(androidx.compose.ui.text.buildAnnotatedString {
                    append(stringResource(R.string.acct_refund_tip)); append(" ")
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.Bold))
                    append(stringResource(R.string.acct_refund_tip_link)); pop(); append(".")
                }, fontSize = 15.sp, lineHeight = 22.sp, color = NeerlyColors.Ink900,
                    modifier = Modifier.fillMaxWidth().background(NeerlyColors.CustomerSofter, RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button, onClick = onSetting).padding(16.dp))
            }
        }
    }
}

@Composable
private fun refundStartTitle(r: RefundResponse) = when {
    r.reason.startsWith("Automatic: order cancelled") -> stringResource(R.string.acct_refund_step_cancelled)
    r.reason.startsWith("Automatic") -> stringResource(R.string.acct_refund_step_undelivered)
    else -> stringResource(R.string.acct_refund_started)
}

/** One dot on the refund timeline: green when done, a navy ring while waiting. */
@Composable
private fun RefundStep(title: String, sub: String, filled: Boolean, last: Boolean) {
    Row(Modifier.height(IntrinsicSize.Min)) {
        Column(Modifier.width(28.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(22.dp).then(if (filled) Modifier.background(NeerlyColors.Ok, androidx.compose.foundation.shape.CircleShape)
                else Modifier.border(3.dp, NeerlyColors.CustomerPrimary, androidx.compose.foundation.shape.CircleShape)))
            if (!last) Box(Modifier.width(2.dp).weight(1f).background(if (filled) NeerlyColors.Ok else NeerlyColors.Ink200))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.padding(bottom = if (last) 0.dp else 14.dp)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
            if (sub.isNotBlank()) Text(sub, fontSize = 15.sp, color = NeerlyColors.Ink600)
        }
    }
}

@HiltViewModel
class RefundSettingViewModel @Inject constructor(private val api: NeerlyApi, private val strings: com.neerly.mobile.core.util.Strings) : ViewModel() {
    val choice = MutableStateFlow<String?>(null)
    val saving = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    init { viewModelScope.launch { choice.value = runCatching { api.me().refundDestination }.getOrNull() ?: "WALLET" } }
    fun save(onDone: () -> Unit) { val c = choice.value ?: return; viewModelScope.launch {
        saving.value = true
        runCatching { api.setRefundDestination(RefundDestinationRequest(c)) }
            .onSuccess { saving.value = false; onDone() }
            .onFailure { saving.value = false; message.value = it.userMessage("refund setting", R.string.acct_save_failed, strings) }
    } }
}

@Composable
fun RefundSettingScreen(onBack: () -> Unit, vm: RefundSettingViewModel = hiltViewModel()) {
    val choice by vm.choice.collectAsState(); val saving by vm.saving.collectAsState(); val msg by vm.message.collectAsState()
    val cfg = LocalAppConfig.current
    val options = listOf(
        Triple("WALLET", stringResource(R.string.acct_refund_to_wallet), stringResource(R.string.acct_refund_opt_wallet_sub)),
        Triple("ORIGINAL", stringResource(R.string.acct_refund_opt_source), stringResource(R.string.acct_refund_opt_source_sub, cfg.refundDaysMin, cfg.refundDaysMax))
    )
    BoondhPage(stringResource(R.string.acct_refund_setting_title), onBack = onBack, subtitle = stringResource(R.string.acct_refund_setting_sub),
        footer = { PrimaryButton(if (saving) stringResource(R.string.acct_saving) else stringResource(R.string.acct_save), { vm.save(onBack) }, enabled = choice != null && !saving) }) {
        items(options) { (key, title, sub) ->
            BoondhCard(Modifier.selectable(selected = choice == key, onClick = { vm.choice.value = key }, role = Role.RadioButton)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = choice == key, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = NeerlyColors.CustomerPrimary))
                    Spacer(Modifier.width(8.dp)); Column { Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.Ink900)
                        Text(sub, fontSize = 13.sp, color = NeerlyColors.Ink600) }
                }
            }
        }
        item { Text(stringResource(R.string.acct_refund_setting_note),
            fontSize = 13.sp, lineHeight = 19.sp, color = NeerlyColors.Ink600) }
        msg?.let { m -> item { Notice(m, Tone.Bad) } }
    }
}

// ============================== Edit profile, change number (58, 76) ==============================

@HiltViewModel
class EditProfileViewModel @Inject constructor(private val api: NeerlyApi, private val strings: com.neerly.mobile.core.util.Strings) : ViewModel() {
    val me = MutableStateFlow<UserSummary?>(null)
    val saving = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    /** Board SavedToast: after a save the page stays, with "Saved… Undo". */
    val saved = MutableStateFlow(false)
    private var before: UserSummary? = null
    init { viewModelScope.launch { me.value = runCatching { api.me() }.getOrNull() } }
    fun save(name: String, email: String) { viewModelScope.launch {
        saving.value = true; message.value = null
        val prev = me.value
        runCatching { api.updateProfile(UpdateProfileRequest(displayName = name.trim(), email = email.trim().ifBlank { null })) }
            .onSuccess { before = prev; me.value = it; saving.value = false; saved.value = true }
            .onFailure { saving.value = false; message.value = it.userMessage("profile", R.string.acct_details_save_failed, strings) }
    } }
    /** Puts back what was there before the last save. */
    fun undo() { val prev = before ?: return; viewModelScope.launch {
        saving.value = true; message.value = null
        runCatching { api.updateProfile(UpdateProfileRequest(displayName = prev.displayName, email = prev.email)) }
            .onSuccess { me.value = it; before = null; saving.value = false; saved.value = false }
            .onFailure { saving.value = false; message.value = it.userMessage("profile", R.string.acct_details_save_failed, strings) }
    } }
    fun dismissSaved() { saved.value = false; before = null }
}

/** What drivers see: first name and the initial of the last word ("Shiva Sai" → "Shiva S."). */
internal fun driverFacingName(full: String): String {
    val parts = full.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> ""
        parts.size == 1 -> parts[0]
        else -> "${parts.first()} ${parts.last().first().uppercaseChar()}."
    }
}

@Composable
fun EditProfileScreen(onBack: () -> Unit, onChangePhone: () -> Unit, onDelete: () -> Unit, vm: EditProfileViewModel = hiltViewModel()) {
    val me by vm.me.collectAsState(); val saving by vm.saving.collectAsState(); val msg by vm.message.collectAsState()
    val saved by vm.saved.collectAsState()
    var name by remember(me) { mutableStateOf(me?.displayName.orEmpty()) }
    var email by remember(me) { mutableStateOf(me?.email.orEmpty()) }
    BoondhPage(stringResource(R.string.acct_details_title), onBack = onBack, backLabel = stringResource(R.string.acct_profile_title),
        footer = {
            if (saved) {
                Notice(stringResource(R.string.acct_details_saved), Tone.Ok)
                SecondaryButton(stringResource(R.string.acct_details_undo), vm::undo, enabled = !saving)
                PrimaryButton(stringResource(R.string.acct_details_back_profile), onBack)
            } else PrimaryButton(if (saving) stringResource(R.string.acct_saving) else stringResource(R.string.acct_save), { vm.save(name, email) },
                enabled = name.trim().length >= 2 && !saving && (name.trim() != me?.displayName.orEmpty() || email.trim() != me?.email.orEmpty()))
        }) {
        if (me == null) { item { LoadState(true, null, {}) }; return@BoondhPage }
        item { OutlinedTextField(name, { name = it; vm.dismissSaved() }, label = { Text(stringResource(R.string.acct_details_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        driverFacingName(name).takeIf { it.isNotEmpty() }?.let { shown -> item {
            InfoRow(stringResource(R.string.acct_details_shown_as), shown)
        } }
        item { BoondhCard {
            InfoRow(stringResource(R.string.acct_details_mobile), me!!.phoneMask)
            TextButton(onClick = onChangePhone, contentPadding = PaddingValues(0.dp), modifier = Modifier.heightIn(min = 44.dp)) {
                Text(stringResource(R.string.acct_details_change_number), color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.SemiBold) }
            Text(stringResource(R.string.acct_details_change_note), fontSize = 13.sp, color = NeerlyColors.Ink600)
        } }
        item { OutlinedTextField(email, { email = it; vm.dismissSaved() }, label = { Text(stringResource(R.string.acct_details_email)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth()) }
        item { InfoRow(stringResource(R.string.acct_details_invoices),
            me!!.email?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.acct_details_invoices_email, it) }
                ?: stringResource(R.string.acct_details_invoices_app)) }
        msg?.let { m -> item { Notice(m, Tone.Bad) } }
        item { TextButton(onClick = onDelete, modifier = Modifier.heightIn(min = 44.dp)) {
            Text(stringResource(R.string.acct_delete_cta), color = NeerlyColors.Err, fontWeight = FontWeight.SemiBold) } }
    }
}

@HiltViewModel
class ChangePhoneViewModel @Inject constructor(private val api: NeerlyApi, private val strings: com.neerly.mobile.core.util.Strings) : ViewModel() {
    val step = MutableStateFlow(1)
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val done = MutableStateFlow<String?>(null)
    fun sendCode(phone: String) { message.value = null; step.value = 2 }   // dev: the OTP is the dev code
    fun verify(phone: String, code: String) { viewModelScope.launch {
        busy.value = true; message.value = null
        runCatching { api.changePhoneDev(DevChangePhoneRequest(phone, code)) }
            .onSuccess { busy.value = false; done.value = it.phoneNumber; step.value = 3 }
            .onFailure { e -> busy.value = false
                message.value = if ((e as? HttpException)?.code() == 409) strings.get(R.string.acct_phone_taken)
                                else e.userMessage("change number", R.string.acct_phone_verify_failed, strings) }
    } }
}

/** Board 76. Production verifies the new number with Firebase; debug builds use the dev OTP. */
@Composable
fun ChangePhoneScreen(onBack: () -> Unit, vm: ChangePhoneViewModel = hiltViewModel()) {
    val step by vm.step.collectAsState(); val busy by vm.busy.collectAsState()
    val msg by vm.message.collectAsState(); val done by vm.done.collectAsState()
    var phone by remember { mutableStateOf("") }; var code by remember { mutableStateOf("") }
    BoondhPage(when (step) { 1 -> stringResource(R.string.acct_phone_step1); 2 -> stringResource(R.string.acct_phone_step2); else -> stringResource(R.string.acct_phone_step3) },
        onBack = onBack, subtitle = stringResource(R.string.acct_step_of, step, 3),
        footer = { when (step) {
            1 -> PrimaryButton(stringResource(R.string.acct_phone_send), { vm.sendCode(phone) }, enabled = phone.length == 10)
            2 -> PrimaryButton(if (busy) stringResource(R.string.acct_phone_verifying) else stringResource(R.string.acct_phone_verify), { vm.verify(phone, code) }, enabled = code.length == 6 && !busy)
            else -> PrimaryButton(stringResource(R.string.acct_phone_back), onBack)
        } }) {
        when (step) {
            1 -> {
                item { OutlinedTextField(phone, { phone = it.filter(Char::isDigit).take(10) }, label = { Text(stringResource(R.string.acct_phone_new)) },
                    prefix = { Text("+91 ") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()) }
                item { Text(stringResource(R.string.acct_phone_note),
                    fontSize = 14.sp, lineHeight = 20.sp, color = NeerlyColors.Ink600) }
            }
            2 -> {
                item { Text(stringResource(R.string.acct_phone_sent, "+91 $phone"), fontSize = 15.sp, color = NeerlyColors.Ink700) }
                item { OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6) }, label = { Text(stringResource(R.string.acct_phone_code)) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth()) }
            }
            else -> item { Notice(stringResource(R.string.acct_phone_done, done ?: ""), Tone.Ok) }
        }
        msg?.let { m -> item { Notice(m, Tone.Bad) } }
    }
}

// ============================== Delete account (60) ==============================

enum class DeleteStep { Summary, Code, Scheduled }

/**
 * Board DeleteAccount: the customer's real figures first (jars to return, wallet money to
 * withdraw — both must be settled; refunds still on the way and subscriptions that will end
 * just happen), the 30-day cooling-off, then a code to the customer's own number before the
 * account is scheduled for deletion, with Undo.
 */
@HiltViewModel
class DeleteAccountViewModel @Inject constructor(
    private val api: NeerlyApi,
    private val strings: com.neerly.mobile.core.util.Strings,
    private val mode: com.neerly.mobile.feature.auth.AuthMode,
    private val phoneAuth: com.neerly.mobile.feature.auth.PhoneAuthGateway,
    private val tokens: com.neerly.mobile.data.auth.TokenStore
) : ViewModel() {
    val summary = MutableStateFlow<com.neerly.mobile.data.dto.DeletionSummaryDto?>(null)
    val step = MutableStateFlow(DeleteStep.Summary)
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val phone = MutableStateFlow<String?>(null)
    init { load() }
    fun load() { viewModelScope.launch {
        runCatching { api.deletionSummary() }
            .onSuccess { summary.value = it; if (it.status == "DELETION_PENDING") step.value = DeleteStep.Scheduled }
            .onFailure { message.value = it.userMessage("deletion summary", R.string.acct_delete_failed, strings) }
        phone.value = runCatching { api.me().phoneNumber }.getOrNull()
    } }

    /** "Delete account · send me an OTP". */
    fun sendCode(resend: Boolean = false) {
        val p = phone.value ?: run { message.value = strings.get(R.string.acct_del_no_phone); return }
        busy.value = true; message.value = null
        viewModelScope.launch {
            runCatching {
                if (mode == com.neerly.mobile.feature.auth.AuthMode.FIREBASE) {
                    when (val o = phoneAuth.sendCode(p, resend)) {
                        is com.neerly.mobile.feature.auth.SendOutcome.Failed -> error(o.error.name)
                        else -> Unit
                    }
                } else api.devSendOtp(com.neerly.mobile.data.dto.DevSendOtpRequest(p.removePrefix("+91"), "CUSTOMER"))
            }.onSuccess { busy.value = false; step.value = DeleteStep.Code }
             .onFailure { busy.value = false; message.value = it.userMessage("deletion code", R.string.acct_del_code_failed, strings) }
        }
    }

    /** "Verify and delete my account": the code proves it's them, then the server schedules it. */
    fun verifyAndDelete(code: String) {
        val p = phone.value ?: return
        busy.value = true; message.value = null
        viewModelScope.launch {
            runCatching {
                if (mode == com.neerly.mobile.feature.auth.AuthMode.FIREBASE) phoneAuth.verifyCode(code).getOrThrow()
                else api.devVerifyOtp(com.neerly.mobile.data.dto.DevVerifyOtpRequest(p.removePrefix("+91"), code, "CUSTOMER", tokens.deviceId()))
                api.deleteAccount()
                api.deletionSummary()
            }.onSuccess { summary.value = it; busy.value = false; step.value = DeleteStep.Scheduled }
             .onFailure { busy.value = false; message.value = it.userMessage("delete account", R.string.acct_del_verify_failed, strings) }
        }
    }

    /** "Undo · keep my account". */
    fun undo(onDone: () -> Unit) { viewModelScope.launch {
        busy.value = true
        runCatching { api.reactivateAccount() }
            .onSuccess { busy.value = false; onDone() }
            .onFailure { busy.value = false; message.value = it.userMessage("reactivate", R.string.acct_delete_failed, strings) }
    } }
}

private fun Map<String, Any?>.num(k: String): java.math.BigDecimal? = (this[k] as? Number)?.toString()?.toBigDecimalOrNull()

@Composable
fun DeleteAccountScreen(
    onBack: () -> Unit, onDeleted: () -> Unit,
    onJars: () -> Unit = {}, onWallet: () -> Unit = {}, onRefunds: () -> Unit = {}, onSubscriptions: () -> Unit = {}, onOrders: () -> Unit = {},
    vm: DeleteAccountViewModel = hiltViewModel()
) {
    val sum by vm.summary.collectAsState(); val step by vm.step.collectAsState()
    val busy by vm.busy.collectAsState(); val msg by vm.message.collectAsState(); val phone by vm.phone.collectAsState()
    var code by remember { mutableStateOf("") }
    com.neerly.mobile.core.design.OnReturn(vm::load)
    val dayFmt = remember { java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", com.neerly.mobile.core.util.AppLocale.locale) }
    val blocked = sum?.blocks?.isNotEmpty() == true
    BoondhPage(
        title = when (step) { DeleteStep.Scheduled -> stringResource(R.string.acct_del_scheduled_title,
                sum?.scheduledFor?.let { runCatching { java.time.Instant.parse(it).atZone(java.time.ZoneId.of("Asia/Kolkata")).format(dayFmt) }.getOrNull() } ?: "")
            else -> stringResource(R.string.acct_del_title) },
        onBack = onBack,
        footer = {
            msg?.let { Notice(it, Tone.Bad) }
            when (step) {
                DeleteStep.Summary -> {
                    if (blocked) Text(stringResource(R.string.acct_del_settle_first), fontSize = 13.sp, color = NeerlyColors.Ink600)
                    PrimaryButton(if (busy) stringResource(R.string.acct_checking) else stringResource(R.string.acct_del_send_otp),
                        { vm.sendCode() }, enabled = !busy && !blocked && sum != null, color = NeerlyColors.Err)
                    TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.acct_delete_keep), color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                }
                DeleteStep.Code -> {
                    PrimaryButton(if (busy) stringResource(R.string.acct_checking) else stringResource(R.string.acct_del_verify),
                        { vm.verifyAndDelete(code) }, enabled = !busy && code.length == 6, color = NeerlyColors.Err)
                    TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.acct_delete_keep), color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                }
                DeleteStep.Scheduled -> {
                    PrimaryButton(stringResource(R.string.acct_del_undo), { vm.undo(onBack) }, enabled = !busy)
                    TextButton(onClick = onDeleted, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.acct_del_done), color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                }
            }
        }
    ) {
        val s = sum ?: run { item { LoadState(msg == null, msg, vm::load) }; return@BoondhPage }
        if (step == DeleteStep.Scheduled) {
            item { Text(stringResource(R.string.acct_del_scheduled_body), fontSize = 16.sp, lineHeight = 23.sp, color = NeerlyColors.Ink700) }
            return@BoondhPage
        }
        s.blocks.forEach { b -> item { SettleCard(b, settle = b.code == "JARS_OUT", onClick = when (b.code) {
            "JARS_OUT" -> onJars; "WALLET_BALANCE" -> onWallet; "ACTIVE_ORDERS" -> onOrders; else -> null }) } }
        s.notices.forEach { n -> item { SettleCard(n, settle = false, onClick = when (n.code) {
            "REFUNDS_ON_THE_WAY" -> onRefunds; "SUBSCRIPTIONS_END" -> onSubscriptions; else -> null }) } }
        if (s.blocks.isEmpty() && s.notices.isEmpty()) item { Notice(stringResource(R.string.acct_del_nothing), Tone.Ok) }
        item {
            val body = stringResource(R.string.acct_del_cooling, s.coolingOffDays)
            val bold = stringResource(R.string.acct_del_days, s.coolingOffDays)
            Text(androidx.compose.ui.text.buildAnnotatedString {
                val at = body.indexOf(bold)
                if (at < 0) append(body) else { append(body.substring(0, at))
                    pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)); append(bold); pop()
                    append(body.substring(at + bold.length)) }
            }, fontSize = 15.sp, lineHeight = 22.sp, color = NeerlyColors.Ink600)
        }
        if (step == DeleteStep.Code) item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.acct_del_code_sent, phone ?: ""), fontSize = 15.sp, color = NeerlyColors.Ink700)
                OutlinedTextField(code, { v -> code = v.filter(Char::isDigit).take(6) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    placeholder = { Text(stringResource(R.string.acct_del_code_ph)) }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { vm.sendCode(resend = true) }, enabled = !busy, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(R.string.acct_del_resend), color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

/** One settle-first (amber) or will-happen (paper) card with a chevron, per board DeleteAccount. */
@Composable
private fun SettleCard(item: com.neerly.mobile.data.dto.DeletionItemDto, settle: Boolean, onClick: (() -> Unit)?) {
    val d = item.details
    val (title, sub) = when (item.code) {
        "JARS_OUT" -> { val n = d.num("jars")?.toInt() ?: 0; val dep = d.num("deposit")
            pluralStringResource(R.plurals.acct_del_jars, n, n) to (if (dep != null && dep.signum() > 0)
                stringResource(R.string.acct_del_jars_deposit, dep.rupees()) else stringResource(R.string.acct_del_jars_sub)) }
        "WALLET_BALANCE" -> { val w = d.num("withdrawable") ?: java.math.BigDecimal.ZERO; val promo = d.num("promoForfeited") ?: java.math.BigDecimal.ZERO
            stringResource(R.string.acct_del_wallet, w.rupees()) to (if (promo.signum() > 0) stringResource(R.string.acct_del_wallet_promo, promo.rupees(), (w + promo).rupees())
                else stringResource(R.string.acct_del_wallet_sub)) }
        "ACTIVE_ORDERS" -> { val n = d.num("count")?.toInt() ?: 1
            pluralStringResource(R.plurals.acct_del_orders, n, n) to stringResource(R.string.acct_del_orders_sub) }
        "REFUNDS_ON_THE_WAY" -> stringResource(R.string.acct_del_refund, (d.num("amount") ?: java.math.BigDecimal.ZERO).rupees()) to stringResource(R.string.acct_del_refund_sub)
        "SUBSCRIPTIONS_END" -> { val n = d.num("count")?.toInt() ?: 1
            val shops = (d["shops"] as? List<*>)?.joinToString(stringResource(R.string.acct_del_and)) { it.toString() }.orEmpty()
            pluralStringResource(R.plurals.acct_del_subs, n, n) to stringResource(R.string.acct_del_subs_told, shops) }
        else -> item.message to ""
    }
    Row(Modifier.fillMaxWidth()
        .background(if (settle) NeerlyColors.WarnSoft else NeerlyColors.Paper, RoundedCornerShape(16.dp))
        .then(if (settle) Modifier else Modifier.border(1.dp, NeerlyColors.Ink200, RoundedCornerShape(16.dp)))
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
            if (sub.isNotBlank()) Text(sub, fontSize = 15.sp, lineHeight = 21.sp, color = if (settle) NeerlyColors.Warn else NeerlyColors.Ink600)
        }
        if (onClick != null) Text("›", fontSize = 24.sp, color = NeerlyColors.Ink600)
    }
}

// ============================== Refer & earn (55) ==============================

@HiltViewModel
class ReferEarnViewModel @Inject constructor(private val api: NeerlyApi) : ViewModel() {
    val me = MutableStateFlow<UserSummary?>(null)
    val rows = MutableStateFlow<List<ReferralRow>>(emptyList())
    init { viewModelScope.launch {
        me.value = runCatching { api.me() }.getOrNull()
        rows.value = runCatching { api.myReferrals() }.getOrDefault(emptyList())
    } }
}

@Composable
fun ReferEarnScreen(onBack: () -> Unit, vm: ReferEarnViewModel = hiltViewModel()) {
    val me by vm.me.collectAsState(); val rows by vm.rows.collectAsState()
    val cfg = LocalAppConfig.current; val context = LocalContext.current
    val code = me?.referralCode
    val earned = rows.filter { it.status == "REWARDED" }.mapNotNull { it.referrerReward }.fold(java.math.BigDecimal.ZERO, java.math.BigDecimal::add)
        val shareText = stringResource(R.string.acct_refer_share_text, code ?: "", cfg.refereeReward.rupees())
    val shareTitle = stringResource(R.string.acct_profile_share)
    BoondhPage(stringResource(R.string.acct_refer_title), onBack = onBack, backLabel = stringResource(R.string.acct_profile_title),
        subtitle = stringResource(R.string.acct_refer_sub, cfg.refereeReward.rupees(), cfg.referrerReward.rupees()),
        footer = { PrimaryButton(stringResource(R.string.acct_refer_share), {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText), shareTitle))
        }, enabled = code != null) }) {
        item { BoondhCard {
            SectionLabel(stringResource(R.string.acct_refer_code))
            Text(code ?: "…", fontFamily = FontFamily.Serif, fontSize = 34.sp, color = NeerlyColors.Ink900)
        } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("${rows.size}", stringResource(R.string.acct_refer_joined), Modifier.weight(1f))
            Stat("${rows.count { it.status == "REWARDED" }}", stringResource(R.string.acct_refer_ordered), Modifier.weight(1f))
            Stat(earned.rupees(), stringResource(R.string.acct_refer_earned), Modifier.weight(1f))
        } }
        if (rows.isNotEmpty()) { item { SectionLabel(stringResource(R.string.acct_refer_friends)) }
            items(rows, key = { it.id }) { r -> InfoRow(if (r.status == "REWARDED") stringResource(R.string.acct_refer_row_ordered) else stringResource(R.string.acct_refer_row_signed),
                stringResource(R.string.acct_refer_row_joined, shortDay(r.createdAt)), r.referrerReward?.takeIf { r.status == "REWARDED" }?.let { "+${it.rupees()}" }, NeerlyColors.Ok) } }
        item { Text(stringResource(R.string.acct_refer_note), fontSize = 13.sp, color = NeerlyColors.Ink600) }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) = BoondhCard(modifier) {
    Text(value, fontFamily = FontFamily.Serif, fontSize = 24.sp, color = NeerlyColors.Ink900)
    Text(label, fontSize = 13.sp, color = NeerlyColors.Ink600)
}

// ============================== Invoice (57) ==============================

@HiltViewModel
class InvoiceViewModel @Inject constructor(private val api: NeerlyApi, saved: SavedStateHandle, private val strings: com.neerly.mobile.core.util.Strings) : ViewModel() {
    private val orderId: String = checkNotNull(saved["orderId"])
    val html = MutableStateFlow<String?>(null)
    val error = MutableStateFlow<String?>(null)
    init { load() }
    fun load() { viewModelScope.launch {
        error.value = null
        runCatching { api.invoiceHtml(orderId).string() }.onSuccess { html.value = it }
            .onFailure { error.value = it.userMessage("invoice", R.string.acct_invoice_not_ready, strings) }
    } }
}

/** Board 57 — the backend renders the GST tax invoice; the app shows it as-is. */
@Composable
fun InvoiceScreen(onBack: () -> Unit, vm: InvoiceViewModel = hiltViewModel()) {
    val html by vm.html.collectAsState(); val error by vm.error.collectAsState()
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = onBack, modifier = Modifier.padding(horizontal = 12.dp).heightIn(min = 44.dp)) {
            Text("‹ " + stringResource(R.string.acct_order), color = NeerlyColors.CustomerPrimary, fontSize = 15.sp) }
        when {
            html != null -> AndroidView(factory = { ctx -> android.webkit.WebView(ctx).apply { settings.javaScriptEnabled = false } },
                update = { it.loadDataWithBaseURL(null, html!!, "text/html", "utf-8", null) }, modifier = Modifier.fillMaxSize())
            error != null -> Box(Modifier.padding(20.dp)) { LoadState(false, error, vm::load) }
            else -> LoadState(true, null, {})
        }
    }
}
