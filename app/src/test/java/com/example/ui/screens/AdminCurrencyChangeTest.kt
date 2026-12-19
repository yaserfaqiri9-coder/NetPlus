package com.example.ui.screens

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.domain.model.*
import com.example.ui.theme.ArianaTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-mdpi")
class AdminCurrencyChangeTest {
    @get:Rule val compose = createComposeRule()
    private val customer = UserProfile("fixture","مشتری آزمایشی","","",UserRole.CUSTOMER,Currency.AFN,true,createdAtEpochMs=0)
    private val wallet = Wallet("wallet",customer.id,Currency.AFN,0,0)

    @Test fun refusesNonzeroOrMismatchedWallet() {
        assertNull(currencyChangeBlock(customer,wallet))
        assertNotNull(currencyChangeBlock(customer,wallet.copy(balanceMinor=1)))
        assertNotNull(currencyChangeBlock(customer,wallet.copy(userId="other")))
        assertNotNull(currencyChangeBlock(customer,wallet.copy(currency=Currency.USD)))
        assertNotNull(currencyChangeBlock(customer.copy(role=UserRole.ADMIN),wallet))
    }

    @Test fun reviewAndCancelWithoutSubmission() {
        compose.setContent { ArianaTheme { AdminCurrencyChange(customer,wallet) { error("unexpected write") } } }
        compose.onNodeWithTag("admin_change_currency").performClick()
        compose.onNodeWithTag("currency_AFN").assertDoesNotExist()
        compose.onNodeWithTag("admin_currency_continue").assertIsNotEnabled()
        compose.onNodeWithTag("currency_USD").performClick()
        compose.onNodeWithTag("admin_currency_continue").performClick()
        compose.onNodeWithText("ارز جدید",substring=true).assertExists()
        compose.onNodeWithText("بازگشت").performClick()
        compose.onNodeWithTag("currency_TOMAN").performClick()
        compose.onNodeWithText("انصراف").performClick()
        compose.onNodeWithTag("admin_currency_continue").assertDoesNotExist()
    }
}
