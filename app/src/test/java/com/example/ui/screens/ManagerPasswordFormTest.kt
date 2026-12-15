package com.example.ui.screens
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w320dp-h740dp-mdpi")
class ManagerPasswordFormTest {
 @get:Rule val compose=createComposeRule()
 @Test fun firstPasskeySetupRejectsMissingOrMismatchedPersonalPasswordBeforeNetwork(){
   compose.setContent{MaterialTheme{ManagerPasskeyScreen(firstLogin=true,onExit={})}}
   compose.onNodeWithText("تأیید با دستگاه").performClick()
   compose.onNodeWithText("رمز شخصی باید تازه، حداقل ۱۲ نویسه و با تکرار آن یکسان باشد.").assertExists()
   compose.onNodeWithText("رمز موقت").performTextInput("initial-fixture-password")
   compose.onNodeWithText("رمز شخصی جدید").performTextInput("new-personal-fixture")
   compose.onNodeWithText("تکرار رمز شخصی").performTextInput("different-fixture")
   compose.onNodeWithText("تأیید با دستگاه").performClick()
   compose.onNodeWithText("رمز شخصی باید تازه، حداقل ۱۲ نویسه و با تکرار آن یکسان باشد.").assertExists()
 }
 @Test fun passwordChangeRequiresBothIndependentPasswordsAndMatchingConfirmation(){
   compose.setContent{MaterialTheme{androidx.compose.foundation.layout.Column{ManagerPasswordSettings()}}}
   compose.onNodeWithText("تغییر رمز اصلی").performClick()
   val save=compose.onNodeWithText("تأیید تغییر رمز")
   save.assertIsNotEnabled()
   compose.onNodeWithText("رمز اصلی فعلی").performTextInput("old-password-fixture")
   compose.onNodeWithText("رمز اصلی جدید").performTextInput("new-personal-fixture")
   compose.onNodeWithText("تکرار رمز جدید").performTextInput("new-personal-fixture")
   save.assertIsNotEnabled()
   compose.onNodeWithText("رمز امنیتی دوم فعلی").performTextInput("independent-second-fixture")
   save.assertIsEnabled()
   compose.onNodeWithText("کد تازهٔ رمزساز").assertDoesNotExist()
   compose.onNodeWithText("رمز اصلی جدید").performTextReplacement("independent-second-fixture")
   compose.onNodeWithText("تکرار رمز جدید").performTextReplacement("independent-second-fixture")
   save.assertIsNotEnabled()
 }
}
