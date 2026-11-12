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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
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
        // User design (rev 2): navy name card, then icon rows straight on the page under
        // small caps headings; every row says its current state on the second line.
        item { IdentityCard(u.displayName, u.phoneMask, onEdit) }
        item {
            Section(stringResource(R.string.acct_profile_sec_deliveries)) {
                IconRow(Icons.Outlined.LocationOn, stringResource(R.string.acct_profile_addresses),
                    s.addressLabels.map { com.neerly.mobile.feature.address.addressLabel(it) }.joinToString(", ").ifBlank { stringResource(R.string.acct_profile_addresses_sub) },
                    onAddresses)
                val jars = (s.stats?.jarsOut ?: 0).toInt()
                IconRow(null, stringResource(R.string.acct_profile_jars),
                    if (jars == 0) stringResource(R.string.acct_profile_jars_none) else stringResource(R.string.acct_profile_jars_value, jars), onDeposits,
                    glyph = { com.neerly.mobile.core.design.JarGlyph(Modifier.scale(0.62f), body = Color.Transparent, water = Color.Transparent,
                        cap = NeerlyColors.CustomerPrimary, outline = NeerlyColors.CustomerPrimary) })
                IconRow(Icons.Outlined.CalendarMonth, stringResource(R.string.acct_profile_event), stringResource(R.string.acct_profile_event_sub), onEventBooking, divider = false)
            }
        }
        item {
            Section(stringResource(R.string.acct_profile_sec_money)) {
                IconRow(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.acct_profile_refunds),
                    s.pendingRefunds?.let { if (it == 0) stringResource(R.string.acct_profile_refunds_none) else pluralStringResource(R.plurals.acct_profile_refunds_pending, it, it) },
                    onRefunds, tint = NeerlyColors.Ok, bg = NeerlyColors.OkSoft)
                IconRow(Icons.Outlined.AccountBalanceWallet, stringResource(R.string.acct_profile_refund_dest),
                    if (u.refundDestination == "WALLET") stringResource(R.string.acct_refund_to_wallet) else stringResource(R.string.acct_refund_to_source),
                    onRefundSetting, divider = false)
            }
        }
        item {
            Section(stringResource(R.string.acct_profile_sec_app)) {
                IconRow(Icons.Outlined.Language, stringResource(R.string.acct_profile_language),
                    when (u.preferredLanguage) { "te" -> "తెలుగు"; "hi" -> "हिन्दी"; else -> "English" }, onLanguage)
                IconRow(Icons.Outlined.Notifications, stringResource(R.string.acct_profile_notifications), stringResource(R.string.acct_profile_notifications_sub),
                    onNotificationPrefs, divider = false)
            }
        }
        item {
            Section(stringResource(R.string.acct_profile_sec_help)) {
                IconRow(Icons.Outlined.ChatBubbleOutline, stringResource(R.string.acct_profile_requests),
                    s.openRequests?.let { if (it == 0) stringResource(R.string.acct_profile_requests_none) else pluralStringResource(R.plurals.acct_profile_requests_open, it, it) },
                    onComplaints)
                IconRow(Icons.AutoMirrored.Outlined.HelpOutline, stringResource(R.string.acct_profile_help), stringResource(R.string.acct_profile_help_line), onHelp, divider = false)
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
                    Text(stringResource(R.string.acct_profile_refer_friend, cfg.refereeReward.rupees()), fontSize = 14.sp, color = NeerlyColors.Ink700)
                }
            }
        }
        item {
            val owner = "VENDOR_OWNER" in s.grantedRoles
            Column {
                // Owners jump to their shop; everyone else starts selling.
                IconRow(Icons.Outlined.Storefront, stringResource(R.string.acct_profile_supply),
                    if (owner) stringResource(R.string.acct_profile_supply_open) else stringResource(R.string.acct_profile_supply_start),
                    if (owner) onVendorDashboard else onBecomeVendor, tint = NeerlyColors.Ink700, bg = NeerlyColors.Ink200.copy(alpha = 0.6f))
                if ("DRIVER" in s.grantedRoles) IconRow(Icons.Outlined.LocalShipping, stringResource(R.string.acct_profile_to_driver), null, onDriverMode,
                    tint = NeerlyColors.Ink700, bg = NeerlyColors.Ink200.copy(alpha = 0.6f))
                var leaving by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                var asking by remember { mutableStateOf(false) }
                IconRow(Icons.AutoMirrored.Outlined.Logout,
                    if (leaving) stringResource(R.string.core_logging_out) else stringResource(R.string.acct_profile_logout), null,
                    { if (!leaving) asking = true }, tint = NeerlyColors.Err, bg = NeerlyColors.ErrSoft, titleColor = NeerlyColors.Err, chevron = false, divider = false)
                if (asking) com.neerly.mobile.core.design.ConfirmLogoutDialog(
                    onConfirm = { asking = false; leaving = true; vm.logout(onLogout) }, onDismiss = { asking = false })
            }
        }
        // Not on the design, but the policy pages must stay reachable from Profile.
        item {
            TextButton(onClick = onLegal, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.core_profile_legal), fontSize = 14.sp, color = NeerlyColors.Ink600)
            }
        }
        item { com.neerly.mobile.push.PushLabEntry() }
    }
}

/** Navy card with the amber initial, serif name, masked phone and an outlined Edit. */
@Composable
private fun IdentityCard(name: String, phone: String, onEdit: () -> Unit) = Row(
    Modifier.fillMaxWidth().background(NeerlyColors.CustomerPrimary, RoundedCornerShape(NeerlyRadius.xl)).padding(horizontal = 18.dp, vertical = 18.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
) {
    Box(Modifier.size(54.dp).background(com.neerly.mobile.core.design.Boondh.Amber, CircleShape), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), color = NeerlyColors.Ink900, fontSize = 24.sp, fontFamily = FontFamily.Serif)
    }
    Column(Modifier.weight(1f)) {
        Text(name, fontFamily = FontFamily.Serif, fontSize = 24.sp, lineHeight = 28.sp, color = NeerlyColors.Paper, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(phone, fontSize = 15.sp, color = com.neerly.mobile.core.design.Boondh.MutedOnNavy)
    }
    androidx.compose.material3.OutlinedButton(onClick = onEdit, modifier = Modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(NeerlyRadius.pill), border = androidx.compose.foundation.BorderStroke(1.dp, com.neerly.mobile.core.design.Boondh.MutedOnNavy)) {
        Text(stringResource(R.string.acct_profile_edit), color = NeerlyColors.Paper, fontWeight = FontWeight.Bold)
    }
}

/** Small-caps heading over a group of rows. */
@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Column {
    Text(title.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = NeerlyColors.Ink600,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp).semantics { heading() })
    content()
}

/** Round tinted icon, title, state line, chevron; hairline under all but the last. */
@Composable
private fun IconRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector?, title: String, sub: String?, onClick: () -> Unit,
    divider: Boolean = true, tint: Color = NeerlyColors.CustomerPrimary, bg: Color = NeerlyColors.CustomerSoft,
    titleColor: Color = NeerlyColors.Ink900, chevron: Boolean = true, glyph: (@Composable () -> Unit)? = null
) = com.neerly.mobile.core.design.ListRow(onClick = onClick, divider = divider) {
    Box(Modifier.size(44.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) {
        if (glyph != null) glyph() else if (icon != null) androidx.compose.material3.Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
    }
    Column(Modifier.weight(1f)) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = titleColor)
        sub?.let { Text(it, fontSize = 15.sp, color = NeerlyColors.Ink600, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
    }
    if (chevron) androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = NeerlyColors.Ink600)
}
