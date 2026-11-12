package com.neerly.mobile.feature.complaint

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.neerly.mobile.core.design.NeerlyTheme
import org.junit.Rule
import org.junit.Test

class ComplaintFileScreenTest {

    @get:Rule val rule = createComposeRule()

    /** The category chips are the screen's only lazy list (a LazyRow); later chips start off-screen to the right. */
    private fun scrollChipsTo(label: String) =
        rule.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .performScrollToNode(hasText(label))

    @Test
    fun complaintScreen_showsCategoryChipsAndDisabledSubmit() {
        rule.setContent {
            NeerlyTheme {
                ComplaintFileScreen(
                    orderId = "abc12345",
                    onSubmit = { _, _, _ -> },
                    onBack = {}
                )
            }
        }
        rule.onNodeWithText("Report an issue").assertIsDisplayed()
        rule.onNodeWithText("Order #abc12345").assertIsDisplayed()
        rule.onNodeWithText("What happened?").assertIsDisplayed()
        rule.onNodeWithText("Late delivery").assertIsDisplayed()
        scrollChipsTo("Water quality")
        rule.onNodeWithText("Water quality").assertIsDisplayed()
        rule.onNodeWithText("File complaint").assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun complaintScreen_showsSlaCopy() {
        rule.setContent {
            NeerlyTheme {
                ComplaintFileScreen(orderId = null, onSubmit = { _, _, _ -> }, onBack = {})
            }
        }
        rule.onNodeWithText("We reply within 24 hours", substring = true).assertIsDisplayed()
    }

    @Test
    fun complaintScreen_filledForm_submitsCategoryAndText() {
        var got: Triple<String, String, String>? = null
        rule.setContent {
            NeerlyTheme {
                ComplaintFileScreen(orderId = "abc12345", onSubmit = { c, s, d -> got = Triple(c, s, d) }, onBack = {})
            }
        }
        rule.onNodeWithText("Late delivery").performClick()
        rule.onNodeWithText("Short summary").performTextInput("Two hours late")
        rule.onNodeWithText("Tell us what happened…").performTextInput("Promised by 9, came at 11.")
        rule.waitForIdle()
        rule.onNodeWithText("File complaint").assertIsEnabled().performClick()
        rule.waitForIdle()
        assert(got == Triple("LATE_DELIVERY", "Two hours late", "Promised by 9, came at 11.")) { "unexpected submit $got" }
        rule.onAllNodesWithText("Filing…").fetchSemanticsNodes().let { assert(it.size == 1) { "expected Filing… state" } }
    }
}
