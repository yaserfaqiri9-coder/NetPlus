package com.example.ui.screens

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.theme.ArianaTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-mdpi")
class AdminPanelNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun financeTabAnnouncesSelection() {
        var current by mutableIntStateOf(0)
        compose.setContent { ArianaTheme { AdminBottomNavigation(current) { current = it } } }
        compose.onNodeWithText("خانه").assertIsSelected()
        compose.onNodeWithText("مالی").performClick().assertIsSelected()
        compose.onNodeWithText("خانه").assertIsNotSelected()
        compose.runOnIdle { assertEquals(2, current) }
    }

    @Test fun financeAndTreasuryRemainSeparateDestinations() {
        var opened = ""
        compose.setContent {
            ArianaTheme {
                AdminFinanceHub(null, { opened = "back" }, { opened = it.code }, { opened = "deposits" },
                    { opened = "credit" }, { opened = "hawala" }, { opened = "payments" },
                    { opened = "transactions" }, { opened = "reports" })
            }
        }
        compose.onNodeWithText("دالر").performClick()
        compose.onNodeWithText("صندوق اصلی").performClick()
        compose.runOnIdle { assertEquals("USD", opened) }
        compose.onNodeWithText("شارژ دستی").performClick()
        compose.runOnIdle { assertEquals("credit", opened) }
        compose.onNodeWithTag("back_button").performClick()
        compose.runOnIdle { assertEquals("back", opened) }
    }

    @Test fun depositReviewNeedsExplicitConfirmationAndPreservesRequest() {
        val deposit = DepositRequest("test-id", "local", "مشتری آزمایشی", Currency.USD, 125,
            "demo", "", null, DepositStatus.PENDING, null, 0, null)
        val state = ArianaAppUiState(isOnline = true, allDeposits = listOf(deposit))
        val decisions = mutableListOf<Pair<String,Boolean>>()
        compose.setContent {
            ArianaTheme {
                AdminDepositsScreen(state, {}, { error("No remote receipt") },
                    { id, approve, _ -> decisions.add(id to approve) })
            }
        }
        compose.onNodeWithTag("admin_deposit_row").performClick()
        compose.onNodeWithText("رد درخواست").assertIsNotEnabled()
        compose.onNodeWithText("تأیید و شارژ").performClick()
        compose.onNodeWithText("انصراف").performClick()
        compose.runOnIdle { assertTrue(decisions.isEmpty()) }
        compose.onNodeWithText("تأیید و شارژ").performClick()
        compose.onNodeWithText("تأیید").performClick()
        compose.runOnIdle { assertEquals(listOf("test-id" to true), decisions) }
    }

    @Test fun queueIncludesPendingAndProcessingOnlyAndSearchNarrowsAll() {
        val orders = OrderStatus.entries.mapIndexed { index, status ->
            Order("order$index", "NP$index", "local", "item", "Test", "Package",
                ServiceType.GAME_TOPUP, "sample", "", Currency.AFN, 100, status, null,
                "demo-$index", "demo", 0, 0)
        }
        val state = ArianaAppUiState(allOrders = orders)
        compose.setContent { ArianaTheme { AdminOrdersScreen(state, "OPEN", {}, {}) } }
        compose.onNodeWithTag("order_card_order0").assertExists()
        compose.onNodeWithTag("order_card_order1").assertExists()
        compose.onNodeWithTag("order_card_order2").assertDoesNotExist()
        compose.onNodeWithText("مشاهده همه سفارش‌ها").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("NP2")
        compose.onNodeWithTag("order_card_order2").assertExists()
        compose.onNodeWithTag("order_card_order0").assertDoesNotExist()
    }
}
