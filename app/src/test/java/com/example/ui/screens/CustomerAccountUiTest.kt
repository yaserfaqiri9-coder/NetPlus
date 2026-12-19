package com.example.ui.screens

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.repository.BackendMode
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
@Config(sdk = [34], qualifiers = "w320dp-h640dp-mdpi")
class CustomerAccountUiTest {
    @get:Rule val compose = createComposeRule()
    private val customer = UserProfile("fixture","مشتری آزمایشی","","",UserRole.CUSTOMER,Currency.AFN,true,createdAtEpochMs=0)
    private val state = ArianaAppUiState(authState = AuthUiState.Authenticated(customer),
        isOnline = true, backendMode = BackendMode.LiveSupabase)

    @Test fun eachSettingOpensOnlyTheRequestedTask() {
        var section by mutableStateOf("support")
        compose.setContent { ArianaTheme { SettingsAndSupportScreen(state,section,{}, {_,_->},{_,_->},{},{}) } }
        compose.onNodeWithText("پشتیبانی").assertExists()
        compose.onNodeWithTag("customer_current_password").assertDoesNotExist()
        compose.onNodeWithTag("profile_name").assertDoesNotExist()
        compose.runOnIdle { section = "account" }
        compose.onNodeWithTag("profile_name").assertExists()
        compose.onNodeWithTag("customer_current_password").assertDoesNotExist()
        compose.runOnIdle { section = "language" }
        compose.onNodeWithText("دریافت پیام‌ها و اعلان‌های سفارش").assertExists()
        compose.onNodeWithText("فعال‌کردن صدای اعلان").assertHasClickAction()
        compose.onNodeWithTag("profile_name").assertDoesNotExist()
        compose.runOnIdle { section = "about" }
        compose.onNodeWithText("حریم خصوصی").assertExists()
        compose.onNodeWithText("دریافت پیام‌ها و اعلان‌های سفارش").assertDoesNotExist()
    }

    @Test fun customerPasswordMustMatchBeforeSubmission() {
        var sent = false
        compose.setContent { ArianaTheme { SettingsAndSupportScreen(state,"security",{}, {_,_->},{_,_->sent=true},{},{}) } }
        val save = compose.onNodeWithTag("customer_save_password")
        save.assertIsNotEnabled()
        compose.onNodeWithTag("customer_current_password").performTextInput("fixture-before")
        compose.onNodeWithTag("customer_next_password").performTextInput("fixture-after")
        compose.onNodeWithTag("customer_confirm_password").performTextInput("mismatch")
        save.assertIsNotEnabled()
        compose.onNodeWithTag("customer_confirm_password").performTextReplacement("fixture-after")
        save.performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertTrue(sent) }
    }

    @Test fun registrationRequiresCompleteDetailsBeforePhotosAndDoesNotUploadOnNext() {
        compose.setContent { ArianaTheme { PhotoCustomerApplication {} } }
        val next = compose.onNodeWithTag("registration_next")
        next.performScrollTo().performClick()
        compose.onNodeWithTag("registration_submit").assertDoesNotExist()
        listOf("name" to "آزمایشی", "phone" to "۰۷۰۰۰۰۰۰۰۱", "password" to "fixture-long", "confirm" to "fixture-long").forEach { (tag, text) ->
            compose.onNodeWithTag("registration_"+tag).performScrollTo().performTextInput(text)
        }
        next.performScrollTo().performClick()
        compose.onNodeWithTag("registration_submit").assertDoesNotExist()
        listOf("pin" to "۰۱۲۳", "repeat_pin" to "0123", "document" to "۱۲۰۰۰۱").forEach { (tag, text) ->
            compose.onNodeWithTag("registration_"+tag).performScrollTo().performTextInput(text)
        }
        next.performScrollTo().performClick()
        compose.onNodeWithTag("registration_submit").assertIsNotEnabled()
        compose.onNodeWithText("تصویر تذکره").assertExists()
        compose.onNodeWithText("عکس سلفی").assertExists()
        compose.onNodeWithTag("back_button").performClick()
        compose.onNodeWithTag("registration_name").assertTextContains("آزمایشی")
    }

    @Test fun currencyRequiresExplicitChoice() {
        var chosen: Currency? = null
        compose.setContent { ArianaTheme { CurrencySelectionScreen(customer,false,null) { chosen = it } } }
        compose.onNodeWithTag("confirm_currency_button").assertIsNotEnabled()
        compose.onNodeWithTag("currency_option_USD").performClick().assertIsSelected()
        compose.onNodeWithTag("confirm_currency_button").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(Currency.USD, chosen) }
    }
}
