package com.neerly.mobile.feature.auth

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import com.neerly.mobile.core.design.NeerlyTheme
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test

/** Phone step with a stand-in ViewModel; the screen owns the 10-digit validation and the CTA. */
class PhoneScreenTest {

    @get:Rule val rule = createComposeRule()

    private val sent = slot<(String, String) -> Unit>()

    private fun vm(state: AuthUiState = AuthUiState()) = mockk<AuthViewModel>(relaxed = true) {
        every { this@mockk.state } returns MutableStateFlow(state)
        every { isDevMode } returns false
        every { sendOtp(any(), any(), capture(sent)) } returns Unit
    }

    private fun show(vm: AuthViewModel = vm(), onOtpSent: (String) -> Unit = {}) = rule.setContent {
        NeerlyTheme { PhoneScreen(onOtpSent = onOtpSent, vm = vm) }
    }

    private fun field() = rule.onNode(hasSetTextAction())

    @Test
    fun phoneScreen_initialState_sendOtpDisabled() {
        show()

        rule.onNodeWithText("What's your phone number?").assertIsDisplayed()
        rule.onNodeWithText("We'll text you a 6-digit code. No passwords to remember.").assertIsDisplayed()
        rule.onNodeWithText("+91").assertIsDisplayed()
        rule.onNodeWithText("Send code").assertIsNotEnabled()
    }

    @Test
    fun phoneScreen_validPhone_enablesSendOtp() {
        show()

        field().performTextReplacement("9876543210")
        rule.waitForIdle()

        rule.onNodeWithText("Send code").assertIsEnabled()
    }

    @Test
    fun phoneScreen_invalidPrefix_keepsSendOtpDisabled() {
        show()

        // Starts with 1 — not valid per Indian mobile rules (must be 6/7/8/9)
        field().performTextReplacement("1234567890")
        rule.waitForIdle()

        rule.onNodeWithText("Send code").assertIsNotEnabled()
    }

    /**
     * Send code hands the ViewModel the bare 10 digits for the chosen role; once it reports the
     * code went out, the screen forwards the E.164 number the ViewModel built to onOtpSent.
     */
    @Test
    fun phoneScreen_tapSendOtp_invokesCallbackWithE164() {
        val vm = vm()
        var captured: String? = null
        show(vm) { captured = it }

        field().performTextReplacement("9876543210")
        rule.waitForIdle()
        rule.onNodeWithText("Send code").performClick()
        rule.waitForIdle()

        verify(exactly = 1) { vm.sendOtp("9876543210", "CUSTOMER", any()) }
        assert(captured == null) { "onOtpSent must wait for the ViewModel, got $captured" }
        rule.runOnIdle { sent.captured("+919876543210", "") }
        assert(captured == "+919876543210") { "Expected E.164 +919876543210, got $captured" }
    }

    @Test
    fun phoneScreen_onlyDigitsAllowed() {
        show()

        field().performTextInput("abc123!@#456def")
        rule.waitForIdle()

        // Input containing non-digits is rejected outright; the field stays empty.
        field().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        rule.onNodeWithText("abc", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Send code").assertIsNotEnabled()
    }

    @Test
    fun phoneScreen_whileSending_showsProgressAndDisablesCta() {
        show(vm(AuthUiState(sending = true)))

        field().performTextReplacement("9876543210")
        rule.waitForIdle()

        rule.onNodeWithText("Sending…").assertIsDisplayed().assertIsNotEnabled()
    }
}
