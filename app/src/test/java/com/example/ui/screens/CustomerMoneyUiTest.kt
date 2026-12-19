package com.example.ui.screens

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import com.example.ui.theme.ArianaTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h720dp-mdpi")
class CustomerMoneyUiTest {
    @get:Rule val compose = createComposeRule()
    private val user = UserProfile("client","مشتری آزمایشی","","",UserRole.CUSTOMER,Currency.AFN,true,createdAtEpochMs=0)
    private val request = DepositRequest("request", user.id, user.fullName, Currency.AFN, 80,
        "DEMO-103", "", null, DepositStatus.PENDING, null, 0, null)
    private val state = ArianaAppUiState(authState = AuthUiState.Authenticated(user), isOnline = false,
        wallet = Wallet("w",user.id,Currency.AFN,80,0), userDeposits = listOf(request))

    @Test fun offlineWalletDisablesChargeButPreservesReviewAndHistory() {
        var opened = false
        compose.setContent { ArianaTheme { LiveWallet(state,user,{},{fail("offline charge")},{opened=true}) } }
        compose.onNodeWithTag("wallet_add_balance_button").assertIsNotEnabled()
        compose.onNodeWithText("درخواست‌های شارژ").assertExists()
        compose.onNodeWithText("در حال بررسی", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("DEMO-103").assertExists()
        compose.onAllNodesWithText("بستن").onFirst().performClick()
        compose.onNodeWithText("همه تراکنش‌ها").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test fun historyFiltersCanBeResetFromEmptyResults() {
        compose.setContent { ArianaTheme { HistoryPage(state,{},null) } }
        compose.onNodeWithText("جستجو و فیلتر").performClick()
        compose.onNodeWithTag("ledger_search").performTextInput("missing")
        compose.onNodeWithText("نمایش نتیجه").performScrollTo().performClick()
        compose.onNodeWithText("نتیجه‌ای پیدا نشد").assertExists()
        compose.onNodeWithText("پاک کردن فیلترها").performClick()
        compose.onNodeWithText("تراکنشی ثبت نشده است").assertExists()
    }

    @Test fun transferReferencesRequireMeaningfulCharacters() {
        assertTrue(validCustomerPaymentReference("۱۲-۳"))
        assertFalse(validCustomerPaymentReference(" - - - "))
        assertFalse(validCustomerPaymentReference("A-Dmin"))
        assertFalse(validCustomerPaymentReference(" ۱۲ "))
        assertFalse(validCustomerPaymentReference("a".repeat(121)))
    }
}
