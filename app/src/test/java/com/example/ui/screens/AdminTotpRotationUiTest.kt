package com.example.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.data.remote.AdminTotpGateway
import com.example.data.remote.AdminTotpRotation
import com.example.data.remote.PendingRotationFactor
import com.example.data.remote.RotationFactor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdminTotpRotationUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun cannotRemoveOldUntilNewCodeVerified() {
        val gateway = TestAuthenticator()
        val rotation = AdminTotpRotation(gateway)
        compose.setContent { MaterialTheme { AdminTotpRotationDialog(rotation) {} } }
        compose.onNodeWithText("1. رمزساز قبلی").performClick()
        compose.onNodeWithText("حذف رمزساز قبلی").assertDoesNotExist()
        compose.onNodeWithText("تأیید رمزساز تازه").assertIsNotEnabled()
        compose.onNodeWithTag("admin_totp_replacement_code").performScrollTo().performTextInput("۱۲۳۴۵۶")
        compose.onNodeWithText("تأیید رمزساز تازه").performScrollTo().performClick()
        compose.onNodeWithText("ONLY-TEST-KEY").assertDoesNotExist()
        assertEquals(emptyList<String>(), gateway.removed)
        compose.onNodeWithText("حذف رمزساز قبلی").performScrollTo().performClick()
        compose.onNodeWithText(
            "رمزساز قبلی از حساب حذف شد. در ورود بعدی از رمزساز تازه استفاده کنید؛ تا آن زمان آن را از گوشی پاک نکنید.",
        ).assertIsDisplayed()
        assertEquals(listOf("old"), gateway.removed)
    }

    private class TestAuthenticator : AdminTotpGateway {
        val entries = mutableListOf(RotationFactor("old", "رمزساز قبلی", true))
        val removed = mutableListOf<String>()
        override suspend fun factors() = entries.toList()
        override suspend fun enroll(): PendingRotationFactor {
            entries.add(RotationFactor("new", "رمزساز تازه", false))
            return PendingRotationFactor("new", "ONLY-TEST-KEY")
        }
        override suspend fun verify(id: String, code: String) {
            check(id == "new" && code == "123456")
            entries[1] = entries[1].copy(verified = true)
        }
        override suspend fun unenroll(id: String) {
            removed.add(id)
            entries.removeAll { it.id == id }
        }
    }
}
