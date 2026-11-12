package com.neerly.mobile.feature.order

import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.neerly.mobile.core.design.NeerlyTheme
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Board OrderPlaced with a stand-in ViewModel whose order hasn't loaded yet (the first frame). */
class OrderPlacedScreenTest {

    @get:Rule val rule = createComposeRule()

    private val vm = mockk<OrderPlacedViewModel>(relaxed = true) {
        every { order } returns MutableStateFlow(null)
        every { eta } returns MutableStateFlow(null)
        every { cancelling } returns MutableStateFlow(false)
        every { cancelled } returns MutableStateFlow(false)
        every { cancelError } returns MutableStateFlow(null)
    }

    /** The screen asks for notification permission once; grant it so no system dialog covers the page. */
    @Before
    fun grantNotifications() {
        if (Build.VERSION.SDK_INT >= 33) {
            val inst = InstrumentationRegistry.getInstrumentation()
            inst.uiAutomation.grantRuntimePermission(inst.targetContext.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun show(onTrack: () -> Unit = {}, onHome: () -> Unit = {}) = rule.setContent {
        NeerlyTheme {
            OrderPlacedScreen(orderId = "abc12345", orderNumber = "NEE-26115-0001", onTrack = onTrack, onHome = onHome, vm = vm)
        }
    }

    @Test
    fun screen_rendersOrderNumberAndCtas() {
        show()
        rule.onNodeWithText("Done. Your water's on its way.").assertIsDisplayed()
        rule.onNodeWithText("The shop has your order.", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Arriving").assertIsDisplayed()
        rule.onNodeWithText("Order").assertIsDisplayed()
        rule.onNodeWithText("NEE-26115-0001").assertIsDisplayed()
        rule.onNodeWithText("Track order").assertIsDisplayed()
        rule.onNodeWithText("Back to home").assertIsDisplayed()
        // Nothing known about payment yet, so no cash-cancel offer.
        rule.onNodeWithText("Cancel order").assertDoesNotExist()
        verify { vm.load("abc12345") }
    }

    @Test
    fun trackButton_invokesCallback() {
        var tracked = false
        show(onTrack = { tracked = true })
        rule.onNodeWithText("Track order").performClick()
        rule.waitForIdle()
        assert(tracked) { "expected onTrack to fire" }
    }

    @Test
    fun homeButton_invokesCallback() {
        var home = false
        show(onHome = { home = true })
        rule.onNodeWithText("Back to home").performClick()
        rule.waitForIdle()
        assert(home) { "expected onHome to fire" }
    }
}
