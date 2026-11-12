package com.neerly.mobile.feature.auth

import com.neerly.mobile.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neerly.mobile.core.design.AuthPageScaffold
import com.neerly.mobile.core.design.NeerlyColors
import com.neerly.mobile.core.design.PrimaryButton
import com.neerly.mobile.core.design.SecondaryButton
import com.neerly.mobile.core.util.AppLocale

/** Boondh board 01 — Welcome. The language row switches the app before anything else. */
@Composable
fun WelcomeScreen(
    onGetStarted: () -> Unit,
    onVendorRegister: () -> Unit = {},
    onTerms: () -> Unit = {},
    onPrivacy: () -> Unit = {},
    /** True right after the server ended the session — say why we're back here, once. */
    signedOutNotice: Boolean = false
) {
    val context = LocalContext.current
    AuthPageScaffold {
        if (signedOutNotice) {
            com.neerly.mobile.core.design.Notice(stringResource(R.string.core_session_expired), com.neerly.mobile.core.design.Tone.Info)
            Spacer(Modifier.height(12.dp))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.boondh_logo), stringResource(R.string.app_name),
                    modifier = Modifier.height(28.dp))
            }
            listOf("en" to "EN", "te" to "తె", "hi" to "हि").forEach { (tag, label) ->
                TextButton(onClick = { AppLocale.set(context, tag) }, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.Ink700)
                }
            }
        }
        Spacer(Modifier.height(40.dp))
        Box(Modifier.size(72.dp).background(com.neerly.mobile.core.design.Boondh.BrandNavy, RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.boondh_mark_reverse), null, modifier = Modifier.height(42.dp))
        }
        Spacer(Modifier.height(28.dp))
        Text(stringResource(R.string.cust_welcome_title), fontFamily = FontFamily.Serif,
            fontSize = 34.sp, lineHeight = 40.sp, color = NeerlyColors.Ink900)
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.cust_welcome_body),
            fontSize = 16.sp, lineHeight = 24.sp, color = NeerlyColors.Ink600)
        Spacer(Modifier.weight(1f))
        PrimaryButton(stringResource(R.string.cust_welcome_continue_phone), onGetStarted)
        Spacer(Modifier.height(10.dp))
        SecondaryButton(stringResource(R.string.cust_welcome_sell), onVendorRegister)
        Spacer(Modifier.height(14.dp))
        AgreeLine(onTerms, onPrivacy, Modifier.align(Alignment.CenterHorizontally))
    }
}

/** "By continuing you agree to our Terms and Privacy Policy." — both words open their page. */
@Composable
private fun AgreeLine(onTerms: () -> Unit, onPrivacy: () -> Unit, modifier: Modifier = Modifier) {
    val terms = stringResource(R.string.core_legal_link_terms)
    val privacy = stringResource(R.string.core_legal_link_privacy)
    val full = stringResource(R.string.core_welcome_agree, terms, privacy)
    val link = SpanStyle(color = NeerlyColors.CustomerPrimary, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline)
    val text = buildAnnotatedString {
        append(full)
        listOf(terms to onTerms, privacy to onPrivacy).forEach { (word, open) ->
            val at = full.indexOf(word)
            if (at >= 0) addLink(LinkAnnotation.Clickable(word, TextLinkStyles(link)) { open() }, at, at + word.length)
        }
    }
    Text(text, fontSize = 13.sp, lineHeight = 22.sp, color = NeerlyColors.Ink600, textAlign = TextAlign.Center,
        modifier = modifier.heightIn(min = 48.dp))
}
