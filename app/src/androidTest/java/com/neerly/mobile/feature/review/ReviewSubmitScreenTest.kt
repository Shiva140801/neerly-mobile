package com.neerly.mobile.feature.review

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.neerly.mobile.core.design.NeerlyTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test

/**
 * Board RateOrder: one row of stars for the whole delivery. The backend keeps a delivery and a
 * water score, so the one rating fills both — the callback gets the same number three times.
 */
class ReviewSubmitScreenTest {

    @get:Rule val rule = createComposeRule()

    private val vm = mockk<ReviewSubmitViewModel>(relaxed = true) {
        every { state } returns MutableStateFlow(ReviewSubmitUiState())
        every { order } returns MutableStateFlow(null)
        every { hasJars } returns MutableStateFlow(true)
    }

    private fun show(onSubmit: (Int, Int, Int, String?) -> Unit = { _, _, _, _ -> }) = rule.setContent {
        NeerlyTheme {
            ReviewSubmitScreen(orderId = "abc12345", vendorName = "Sri Ganesh Water Supply",
                onSubmit = { r, v, w, text, _, _ -> onSubmit(r, v, w, text) }, onBack = {}, vm = vm)
        }
    }

    @Test
    fun reviewScreen_rendersOneStarRow_sendDisabled() {
        show()
        rule.onNodeWithText("How was your delivery?").assertIsDisplayed()
        rule.onNodeWithText("From Sri Ganesh Water Supply").assertIsDisplayed()
        rule.onAllNodesWithText("☆").assertCountEquals(5)
        rule.onNodeWithText("Send feedback").assertIsNotEnabled()
    }

    @Test
    fun reviewScreen_starEnablesSend() {
        show()
        rule.onAllNodesWithText("☆")[3].performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("★").assertCountEquals(4)
        rule.onNodeWithText("Send feedback").assertIsEnabled()
    }

    @Test
    fun reviewScreen_oneRatingFillsAllScores() {
        var got: List<Any?>? = null
        show { r, v, w, text -> got = listOf(r, v, w, text) }
        rule.onAllNodesWithText("☆")[4].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Send feedback").performClick()
        rule.waitForIdle()
        assert(got == listOf(5, 5, 5, null)) { "expected 5/5/5 with no text, got $got" }
    }
}
