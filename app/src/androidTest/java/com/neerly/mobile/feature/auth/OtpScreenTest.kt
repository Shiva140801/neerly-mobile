package com.neerly.mobile.feature.auth

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import com.neerly.mobile.core.design.NeerlyTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test

/** OTP step with a stand-in ViewModel: a code was just sent, so resend is counting down. */
class OtpScreenTest {

    @get:Rule val rule = createComposeRule()

    private fun vm(gate: ResendPolicy.Gate = ResendPolicy.Gate.Cooldown(42)) = mockk<AuthViewModel>(relaxed = true) {
        every { state } returns MutableStateFlow(AuthUiState(codeSentAt = System.currentTimeMillis()))
        every { resendGate() } returns gate
    }

    private fun show(vm: AuthViewModel = vm()) = rule.setContent {
        NeerlyTheme { OtpScreen(phone = "+91 98765 43210", onVerified = { _, _ -> }, vm = vm) }
    }

    @Test
    fun otpScreen_rendersTitleAndPhone() {
        show()
        rule.onNodeWithText("Enter the code we sent").assertIsDisplayed()
        rule.onNodeWithText("+91 98765 43210", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Edit number").assertIsDisplayed()
    }

    @Test
    fun otpScreen_verifyDisabledUntilSixDigits() {
        show()
        rule.onNodeWithText("Verify").assertIsNotEnabled()
    }

    @Test
    fun otpScreen_sixDigitsEnableVerify() {
        show()
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextReplacement("123456")
        rule.waitForIdle()
        rule.onNodeWithText("Verify").assertIsEnabled()
    }

    @Test
    fun otpScreen_showsResendCountdown() {
        show()
        // The countdown sits after "Didn't get it?" with a leading space: " Resend in 0:42".
        rule.onNodeWithText(" Resend in 0:42").assertIsDisplayed()
    }

    @Test
    fun otpScreen_resendOpensAfterCooldown() {
        show(vm(ResendPolicy.Gate.Open))
        rule.onNodeWithText("Resend", substring = true).assertIsDisplayed().assertIsEnabled()
    }
}
