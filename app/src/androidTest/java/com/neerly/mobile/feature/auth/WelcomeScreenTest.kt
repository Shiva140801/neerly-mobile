package com.neerly.mobile.feature.auth

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.neerly.mobile.core.design.NeerlyTheme
import org.junit.Rule
import org.junit.Test

/** Boondh board 01 — Welcome: language row, headline, phone CTA, seller CTA, terms line. */
class WelcomeScreenTest {

    @get:Rule val rule = createComposeRule()

    @Test
    fun welcomeScreen_rendersHeadlineAndCta() {
        rule.setContent { NeerlyTheme { WelcomeScreen(onGetStarted = {}) } }

        rule.onNodeWithContentDescription("Boondh").assertIsDisplayed()   // the logo image
        rule.onNodeWithText("EN").assertIsDisplayed().assertHasClickAction()
        rule.onNodeWithText("Clean water at your door, from people you trust.").assertIsDisplayed()
        rule.onNodeWithText("Your neighbourhood suppliers, checked by us.", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Continue with phone number").performScrollTo().assertIsDisplayed().assertHasClickAction()
    }

    @Test
    fun welcomeScreen_tapCta_invokesCallback() {
        var clicked = false
        var vendor = false
        rule.setContent { NeerlyTheme { WelcomeScreen(onGetStarted = { clicked = true }, onVendorRegister = { vendor = true }) } }

        rule.onNodeWithText("Continue with phone number").performScrollTo().performClick()
        rule.waitForIdle()

        assert(clicked) { "Expected onGetStarted callback to fire" }
        assert(!vendor) { "Phone CTA must not open vendor registration" }
    }

    @Test
    fun welcomeScreen_showsVendorLinkAndTerms() {
        var vendor = false
        rule.setContent { NeerlyTheme { WelcomeScreen(onGetStarted = {}, onVendorRegister = { vendor = true }) } }

        rule.onNodeWithText("I supply water — sell on Boondh").performScrollTo().assertIsDisplayed().performClick()
        rule.waitForIdle()
        assert(vendor) { "Expected onVendorRegister callback to fire" }

        rule.onNodeWithText("By continuing you agree to our Terms and Privacy Policy.").performScrollTo().assertIsDisplayed()
    }
}
