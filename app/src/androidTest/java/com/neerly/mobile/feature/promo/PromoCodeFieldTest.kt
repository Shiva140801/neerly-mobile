package com.neerly.mobile.feature.promo

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.neerly.mobile.core.design.NeerlyTheme
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

class PromoCodeFieldTest {

    @get:Rule val rule = createComposeRule()

    @Test
    fun field_rendersApplyWhenNoDiscount() {
        rule.setContent {
            NeerlyTheme {
                PromoCodeField(
                    orderSubtotal = BigDecimal("200.00"),
                    isFirstOrder = true,
                    currentDiscount = BigDecimal.ZERO,
                    currentReason = null,
                    onQuote = {},
                    onRemove = {}
                )
            }
        }
        rule.onNodeWithText("Apply").assertIsDisplayed()
        rule.onNodeWithText("first-order", substring = true).assertIsDisplayed()
    }

    @Test
    fun field_showsRejectionReason() {
        rule.setContent {
            NeerlyTheme {
                PromoCodeField(
                    orderSubtotal = BigDecimal("50.00"),
                    isFirstOrder = false,
                    currentDiscount = BigDecimal.ZERO,
                    currentReason = "Min order value is 100.00",
                    onQuote = {},
                    onRemove = {}
                )
            }
        }
        rule.onNodeWithText("Min order value is 100.00").assertIsDisplayed()
    }

    /** Whole-rupee amounts drop the paise (asRupees): "₹100 off", applied to "₹500". */
    @Test
    fun field_showsAppliedDiscount() {
        var removed = false
        rule.setContent {
            NeerlyTheme {
                PromoCodeField(
                    orderSubtotal = BigDecimal("500.00"),
                    isFirstOrder = false,
                    currentDiscount = BigDecimal("100.00"),
                    currentReason = null,
                    onQuote = {},
                    onRemove = { removed = true }
                )
            }
        }
        rule.onNodeWithText("₹100 off").assertIsDisplayed()
        rule.onNodeWithText("Applied to order subtotal of ₹500").assertIsDisplayed()
        rule.onNodeWithText("Remove").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assert(removed) { "expected onRemove to fire" }
    }
}
