package com.example.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.example.data.remote.FinancialSummaryRow
import com.example.data.repository.BackendMode
import com.example.domain.model.Currency
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdminReportsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun offline_report_never_displays_financial_totals_as_zeros() {
        val admin = UserProfile("synthetic", "Fixture", "", "", UserRole.ADMIN, Currency.AFN, true, createdAtEpochMs = 0)
        compose.setContent {
            MaterialTheme {
                AdminReportsScreen(
                    ArianaAppUiState(
                        authState = AuthUiState.Authenticated(admin),
                        backendMode = BackendMode.LiveSupabase,
                        isOnline = false
                    ),
                    onBack = {}
                )
            }
        }
        compose.onNodeWithText("برای دریافت گزارش معتبر از سرور، به اینترنت وصل شوید.").assertIsDisplayed()
        compose.onNodeWithText("مجموع فروش تکمیل‌شده").assertDoesNotExist()
    }

    @Test fun missing_cost_is_shown_as_unknown_not_sales_or_zero_profit() {
        compose.setContent {
            MaterialTheme {
                FinanceSummaryTab("synthetic") {
                    listOf(FinancialSummaryRow("AFN", 1, 0, 0, "420", "500", "0", "0", null, "2026-01-01T00:00:00Z"))
                }
            }
        }
        compose.onNodeWithText("سود ناخالص نامشخص است:", substring = true).assertExists()
        compose.onNodeWithText("سود ناخالص").assertDoesNotExist()
    }
}
