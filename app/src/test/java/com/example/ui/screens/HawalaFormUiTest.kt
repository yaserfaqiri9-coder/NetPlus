package com.example.ui.screens
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.domain.model.*
import com.example.ui.theme.ArianaTheme
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w412dp-h900dp-mdpi")
class HawalaFormUiTest {
 @get:Rule val compose=createComposeRule()
 private val user=UserProfile("synthetic","Synthetic Sender","+93700000001","",UserRole.CUSTOMER,Currency.USD,true,createdAtEpochMs=0)
 @Test fun autofillValidationAndExactDecimalSubmission() {
  var sent:Map<String,JsonElement>?=null
  compose.setContent{ArianaTheme{Column(Modifier.verticalScroll(rememberScrollState())){
   HawalaForm(user,"synthetic.pdf",null,null,true,{},{},{sent=it})
  }}}
  compose.onNodeWithText(user.fullName).assertExists()
  compose.onNodeWithText(user.phone).assertExists()
  compose.onNodeWithText("ارسال درخواست حواله").performScrollTo().performClick()
  assertNull(sent)
  compose.onNodeWithText("نام گیرنده").performScrollTo().performTextInput("Synthetic Receiver")
  compose.onNodeWithText("شماره تماس گیرنده").performScrollTo().performTextInput("0700000002")
  compose.onNodeWithText("کشور مقصد").performScrollTo().performTextInput("Country")
  compose.onNodeWithText("شهر مقصد").performScrollTo().performTextInput("City")
  compose.onNodeWithText("مبلغ حواله").performScrollTo().performTextInput("123.45")
  compose.onNodeWithText("ارسال درخواست حواله").performScrollTo().performClick()
  assertEquals("123.45",sent?.get("amount")?.jsonPrimitive?.content)
  assertEquals("USD",sent?.get("currency")?.jsonPrimitive?.content)
  assertEquals("+93700000002",sent?.get("recipient_phone")?.jsonPrimitive?.content)
  assertFalse(sent.orEmpty().containsKey("status"))
 }
 @Test fun missingReceiptBlocksSubmissionAndDisabledServiceBlocksFileSelection() {
  var sent=false;var chosen=false
  compose.setContent{ArianaTheme{Column(Modifier.verticalScroll(rememberScrollState())){
   HawalaForm(user,null,null,null,false,{chosen=true},{},{sent=true})
  }}}
  compose.onNodeWithText("انتخاب تصویر یا PDF رسید").performScrollTo().assertIsNotEnabled()
  compose.onNodeWithText("ارسال درخواست حواله").performScrollTo().assertIsNotEnabled()
  assertFalse(chosen);assertFalse(sent)
 }
}
