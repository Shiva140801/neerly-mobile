package com.neerly.mobile.feature.notification

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.neerly.mobile.core.design.NeerlyTheme
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import java.time.Instant

/** Board 25 — Updates: rows come in through `items`; the ViewModel only owns error / mark-all. */
class NotificationFeedScreenTest {

    @get:Rule val rule = createComposeRule()

    private val now = Instant.now().toString()
    private val sample = listOf(
        FeedItem("n1", "ORDER_PLACED", "Order confirmed", "₹299 from Sri Ganesh", false, now),
        FeedItem("n2", "COMPLAINT_UPDATE", null, "Admin replied on your complaint", true, now)
    )

    private val vm = mockk<NotificationFeedViewModel>(relaxed = true) {
        every { state } returns MutableStateFlow(NotificationFeedUiState(loading = false))
    }

    @Test
    fun feed_showsEmptyStateWhenListIsEmpty() {
        rule.setContent {
            NeerlyTheme {
                NotificationFeedScreen(items = emptyList(), loading = false, onOpenItem = {}, onBack = {}, vm = vm)
            }
        }
        rule.onNodeWithText("Updates").assertIsDisplayed()
        rule.onNodeWithText("All caught up").assertIsDisplayed()
        // Nothing unread, so no "Mark all read".
        rule.onNodeWithText("Mark all read").assertDoesNotExist()
    }

    @Test
    fun feed_rendersRowsAndInvokesOpenCallback() {
        var opened: String? = null
        rule.setContent {
            NeerlyTheme {
                NotificationFeedScreen(
                    items = sample,
                    loading = false,
                    onOpenItem = { opened = it },
                    onBack = {},
                    vm = vm
                )
            }
        }
        // Day heading (SectionLabel upper-cases it).
        rule.onNodeWithText("TODAY").assertIsDisplayed()
        rule.onNodeWithText("Order confirmed").assertIsDisplayed()
        rule.onNodeWithText("Admin replied on your complaint").assertIsDisplayed()
        rule.onNodeWithText("₹299 from Sri Ganesh").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assert(opened == "n1") { "expected onOpenItem('n1'), got $opened" }
    }

    @Test
    fun feed_markAllRead_callsViewModel() {
        rule.setContent {
            NeerlyTheme {
                NotificationFeedScreen(items = sample, loading = false, onOpenItem = {}, onBack = {}, vm = vm)
            }
        }
        rule.onNodeWithText("Mark all read").assertIsDisplayed().performClick()
        rule.waitForIdle()
        verify { vm.markAllRead() }
    }
}
