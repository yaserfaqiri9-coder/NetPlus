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
 @Test fun initialSetupNeedsMatchingPersonalPassword(){
 compose.setContent{MaterialTheme{OwnerFirstLogin{}}}
 val button=compose.onNodeWithText("راه‌اندازی رمزساز روی گوشی")
 button.assertIsNotEnabled()
 compose.onNodeWithText("رمز اولیه").performTextInput("initial-fixture-password")
 compose.onNodeWithText("رمز شخصی جدید (حداقل ۱۲ نویسه)").performTextInput("new-personal-fixture")
 compose.onNodeWithText("تأیید رمز جدید").performTextInput("new-personal-fixture")
 button.assertIsEnabled()
 }
 @Test fun settingsNeedsPasswordAndSixDigits(){
 compose.setContent{MaterialTheme{androidx.compose.foundation.layout.Column{ManagerPasswordSettings()}}}
 compose.onNodeWithText("تغییر رمز عبور مدیریت").performClick()
 val save=compose.onNodeWithText("ثبت رمز شخصی")
 save.assertIsNotEnabled()
 compose.onNodeWithText("رمز فعلی").performTextInput("old-password-fixture")
 compose.onNodeWithText("رمز شخصی جدید (حداقل ۱۲ نویسه)").performTextInput("new-personal-fixture")
 compose.onNodeWithText("تأیید رمز جدید").performTextInput("new-personal-fixture")
 save.assertIsNotEnabled()
 compose.onNodeWithText("کد تازهٔ شش‌رقمی رمزساز").performTextInput("123456")
 save.assertIsEnabled()
 }
}
