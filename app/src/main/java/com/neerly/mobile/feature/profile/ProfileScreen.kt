package com.neerly.mobile.feature.profile

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import com.neerly.mobile.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.neerly.mobile.core.design.*
import com.neerly.mobile.data.config.LocalAppConfig

/** Boondh board 26 — Profile: who you are, your numbers, settings, referral banner. */
@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onAddresses: () -> Unit,
    onWallet: () -> Unit,
    onOrders: () -> Unit,
    onSubscriptions: () -> Unit,
    onDeposits: () -> Unit,
    onNotifications: () -> Unit,
    onNotificationPrefs: () -> Unit = {},
    onVendorDashboard: () -> Unit = {},
    onBecomeVendor: () -> Unit = {},
    onDriverMode: () -> Unit = {},
    onEventBooking: () -> Unit = {},
    onSwitchRole: () -> Unit = {},
    onSelectTab: (CustomerTab) -> Unit = {},
    onLogout: () -> Unit,
    onEdit: () -> Unit = {},
    onRefunds: () -> Unit = {},
    onRefundSetting: () -> Unit = {},
    onHelp: () -> Unit = {},
    onComplaints: () -> Unit = {},
    onReferEarn: () -> Unit = {},
    onLanguage: () -> Unit = {},
    onLegal: () -> Unit = {},
    vm: ProfileViewModel = hiltViewModel()
) {
    val s by vm.state.collectAsState()
    com.neerly.mobile.core.design.OnReturn(vm::load)
    val cfg = LocalAppConfig.current
    val u = s.user
    BoondhPage(title = stringResource(R.string.acct_profile_title), bottomBar = { CustomerBottomBar(current = CustomerTab.Profile, onSelect = onSelectTab) }) {
        if (u == null) { item { LoadState(s.loading, s.error, vm::load) }; return@BoondhPage }
        // User design: the identity card holds the three numbers; settings sit in titled cards
        // (Deliveries, Money, App, Help), each row with a chevron.
        item {
            ProfileCard {
                Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(52.dp).background(NeerlyColors.CustomerPrimary, CircleShape), contentAlignment = Alignment.Center) {
                        Text(u.displayName.take(1).uppercase(), color = NeerlyColors.Paper, fontSize = 24.sp, fontFamily = FontFamily.Serif)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(u.displayName, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(u.phoneMask, fontSize = 14.sp, color = NeerlyColors.Ink600)
                    }
                    androidx.compose.material3.OutlinedButton(onClick = onEdit, modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(NeerlyRadius.pill), border = androidx.compose.foundation.BorderStroke(1.dp, NeerlyColors.Ink300)) {
                        Text(stringResource(R.string.acct_profile_edit), color = NeerlyColors.Ink900, fontWeight = FontWeight.Bold) }
                }
                HorizontalDivider(color = NeerlyColors.Ink200)
                Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min).padding(vertical = 10.dp).padding(end = 12.dp)) {
                    val orders = (s.stats?.lifetimeOrders ?: 0).toInt(); val jars = (s.stats?.jarsOut ?: 0).toInt()
                    Stat("$orders", pluralStringResource(R.plurals.acct_profile_stat_orders, orders), Modifier.weight(1f), onOrders, start = 16.dp)
                    androidx.compose.material3.VerticalDivider(color = NeerlyColors.Ink200)
                    Stat((s.wallet ?: java.math.BigDecimal.ZERO).rupees(), stringResource(R.string.acct_profile_stat_wallet), Modifier.weight(1f), onWallet)
                    androidx.compose.material3.VerticalDivider(color = NeerlyColors.Ink200)
                    Stat("$jars", pluralStringResource(R.plurals.acct_profile_stat_jars, jars), Modifier.weight(1f), onDeposits)
                }
            }
        }
        item {
            Section(stringResource(R.string.acct_profile_sec_deliveries)) {
                Row_(stringResource(R.string.acct_profile_addresses), onAddresses,
                    sub = s.addressLabels.map { com.neerly.mobile.feature.address.addressLabel(it) }.joinToString(", ").ifBlank { stringResource(R.string.acct_profile_addresses_sub) })
                Row_(stringResource(R.string.acct_profile_jars), onDeposits,
                    value = stringResource(R.string.acct_profile_jars_value, (s.stats?.jarsOut ?: 0).toInt()))
                Row_(stringResource(R.string.acct_profile_event), onEventBooking, sub = stringResource(R.string.acct_profile_event_sub), divider = false)
            }
        }
        item {
            Section(stringResource(R.string.acct_profile_sec_money)) {
                Row_(stringResource(R.string.acct_profile_refunds), onRefunds, value = s.pendingRefunds?.let {
                    if (it == 0) stringResource(R.string.acct_profile_refunds_none) else pluralStringResource(R.plurals.acct_profile_refunds_pending, it, it) })
                Row_(stringResource(R.string.acct_profile_refund_dest), onRefundSetting, divider = false,
                    value = if (u.refundDestination == "WALLET") stringResource(R.string.acct_refund_to_wallet) else stringResource(R.string.acct_refund_to_source))
            }
        }
        item {
            Section(stringResource(R.string.acct_profile_sec_app)) {
                Row_(stringResource(R.string.acct_profile_language), onLanguage,
                    value = when (u.preferredLanguage) { "te" -> "తెలుగు"; "hi" -> "हिन्दी"; else -> "English" })
                Row_(stringResource(R.string.acct_profile_notifications), onNotificationPrefs, divider = false,
                    value = stringResource(R.string.acct_profile_notifications_sub))
            }
        }
        item {
            Section(stringResource(R.string.acct_profile_sec_help)) {
                Row_(stringResource(R.string.acct_profile_requests), onComplaints, value = s.openRequests?.let {
                    if (it == 0) stringResource(R.string.acct_profile_requests_none) else pluralStringResource(R.plurals.acct_profile_requests_open, it, it) })
                Row_(stringResource(R.string.acct_profile_help), onHelp)
                // Not on the design, but the policy pages must stay one tap from Profile.
                Row_(stringResource(R.string.core_profile_legal), onLegal, divider = false)
            }
        }
        item {
            com.neerly.mobile.core.design.StripCard(
                trailing = {
                    androidx.compose.material3.Button(onClick = onReferEarn, shape = RoundedCornerShape(NeerlyRadius.pill), modifier = Modifier.heightIn(min = 48.dp),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = NeerlyColors.Ink900, contentColor = NeerlyColors.Paper)) {
                        Text(stringResource(R.string.acct_profile_share), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                }) {
                Column {
                    Text(stringResource(R.string.acct_profile_refer_title, cfg.referrerReward.rupees()), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
                    Text(stringResource(R.string.acct_profile_refer_friend, cfg.refereeReward.rupees()),
                        fontSize = 14.sp, color = NeerlyColors.Ink700)
                }
            }
        }
        item {
            // One link for both: owners jump to their shop, everyone else starts selling.
            val owner = "VENDOR_OWNER" in s.grantedRoles
            TextButton(onClick = if (owner) onVendorDashboard else onBecomeVendor, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.acct_profile_supply_switch), color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
        if ("DRIVER" in s.grantedRoles) item { TextButton(onClick = onDriverMode, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.acct_profile_to_driver), color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) } }
        item { com.neerly.mobile.push.PushLabEntry() }
        item {
            var leaving by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            // Design: plain red text, same confirm dialog as everywhere else.
            var asking by remember { mutableStateOf(false) }
            TextButton(onClick = { asking = true }, enabled = !leaving, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (leaving) stringResource(R.string.core_logging_out) else stringResource(R.string.acct_profile_logout),
                    color = NeerlyColors.Err, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
            if (asking) com.neerly.mobile.core.design.ConfirmLogoutDialog(
                onConfirm = { asking = false; leaving = true; vm.logout(onLogout) }, onDismiss = { asking = false })
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier, onClick: () -> Unit, start: androidx.compose.ui.unit.Dp = 14.dp) =
    Column(modifier.clickable(onClick = onClick).padding(vertical = 6.dp).padding(start = start)) {
        Text(value, fontFamily = FontFamily.Serif, fontSize = 24.sp, color = NeerlyColors.Ink900)
        Text(label, fontSize = 14.sp, color = NeerlyColors.Ink600)
    }

@Composable
private fun ProfileCard(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(NeerlyRadius.xl)).background(NeerlyColors.Paper)
        .border(1.dp, NeerlyColors.Ink200, RoundedCornerShape(NeerlyRadius.xl)),
    content = content
)

/** A titled group of rows: small bold label above a rounded card. */
@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink600,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp).semantics { heading() })
    ProfileCard { Column(Modifier.padding(horizontal = 16.dp), content = content) }
}

/** Design row: bold label (optional line under it), optional value on the right, always a chevron. */
@Composable
private fun Row_(label: String, onClick: () -> Unit, sub: String? = null, value: String? = null, divider: Boolean = true) =
    com.neerly.mobile.core.design.ListRow(onClick = onClick, divider = divider) {
        Column(if (value == null) Modifier.weight(1f) else Modifier) {
            Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.Ink900)
            sub?.let { Text(it, fontSize = 14.sp, color = NeerlyColors.Ink600, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
        }
        if (value != null) Text(value, fontSize = 15.sp, color = NeerlyColors.Ink600, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = NeerlyColors.Ink600)
    }
