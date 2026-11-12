package com.neerly.mobile.feature.customer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.neerly.mobile.core.design.NeerlyTheme
import com.neerly.mobile.data.dto.AddressResponse
import com.neerly.mobile.data.dto.VendorCardResponse
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/** Board Home with a stand-in ViewModel: a signed-in customer with an address and two open shops. */
class CustomerHomeScreenTest {

    @get:Rule val rule = createComposeRule()

    private fun shop(id: String, name: String, price: String) = VendorCardResponse(
        id = id, businessName = name, tier = "TIER_1", status = "ACTIVE", businessCity = "Hyderabad",
        businessPincode = "500081", avgRating = BigDecimal("4.6"), totalOrders = 120, fssaiNumber = null,
        reviewCount = 30, etaMinutesMin = 20, etaMinutesMax = 30, openState = "OPEN", jarFromPrice = BigDecimal(price)
    )

    private val home = AddressResponse(
        id = "a1", label = "home", flatNumber = "302", buildingName = "Lake View", street = "Road No. 12",
        city = "Hyderabad", pincode = "500081", latitude = 17.44, longitude = 78.38, isPrimary = true
    )

    private val vm = mockk<CustomerHomeViewModel>(relaxed = true) {
        every { state } returns MutableStateFlow(HomeUiState(
            loading = false,
            name = "Priya Sharma",
            primaryAddress = home,
            vendors = listOf(shop("1", "Sri Ganesh Water Supply", "40"), shop("2", "Pure Drops Madhapur", "35"))
        ))
        every { isOnline } returns MutableStateFlow(true)
    }

    private fun scrollTo(text: String) = // The page is a vertical LazyColumn; the filter chips inside it are a horizontal LazyRow.
        rule.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        .performScrollToNode(hasText(text))

    @Test
    fun customerHome_rendersGreetingAndVendorList() {
        rule.setContent { NeerlyTheme { CustomerHomeScreen(onVendorClick = {}, vm = vm) } }

        // "Good morning, Priya." / "Good evening, Priya." … depends on the hour; the first name is constant.
        rule.onNodeWithText("Priya.", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Road No. 12", substring = true).assertIsDisplayed()
        scrollTo("Suppliers near you")
        rule.onNodeWithText("Suppliers near you").assertIsDisplayed()
        rule.onNodeWithText("2 open now").assertIsDisplayed()
        scrollTo("Sri Ganesh Water Supply")
        rule.onNodeWithText("Sri Ganesh Water Supply").assertIsDisplayed()
        scrollTo("Pure Drops Madhapur")
        rule.onNodeWithText("Pure Drops Madhapur").assertIsDisplayed()
    }

    @Test
    fun customerHome_tapVendorCard_invokesCallbackWithId() {
        var picked: String? = null
        rule.setContent { NeerlyTheme { CustomerHomeScreen(onVendorClick = { picked = it }, vm = vm) } }

        scrollTo("Sri Ganesh Water Supply")
        rule.onNodeWithText("Sri Ganesh Water Supply").performClick()
        rule.waitForIdle()

        assert(picked == "1") { "Expected vendorId '1', got $picked" }
    }
}
