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
 val button=compose.onNodeWithText("ثبت رمز شخصی")
 button.assertIsNotEnabled()
 compose.onNodeWithTag("current_secret").performTextInput("initial-fixture-password")
 compose.onNodeWithTag("new_secret").performTextInput("new-personal-fixture")
 compose.onNodeWithTag("repeat_secret").performTextInput("new-personal-fixture")
 button.assertIsEnabled()
 }
 @Test fun settingsNeedsCurrentAndMatchingSixCharacterPassword(){
 compose.setContent{MaterialTheme{androidx.compose.foundation.layout.Column{ManagerPasswordSettings()}}}
 compose.onNodeWithText("تغییر رمز عبور مدیریت").performClick()
 val save=compose.onNodeWithText("ثبت رمز شخصی")
 save.assertIsNotEnabled()
 compose.onNodeWithTag("current_secret").performTextInput("old-password-fixture")
 compose.onNodeWithTag("new_secret").performTextInput("new-personal-fixture")
 compose.onNodeWithTag("new_secret").performTextReplacement("abcdef")
 compose.onNodeWithTag("repeat_secret").performTextInput("abcde")
 save.assertIsNotEnabled()
 compose.onNodeWithTag("repeat_secret").performTextReplacement("abcdef")
 save.assertIsEnabled()
 }
}
