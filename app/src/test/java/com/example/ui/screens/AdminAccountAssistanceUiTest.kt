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
import com.example.data.remote.*
import com.example.domain.model.Currency
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdminAccountAssistanceUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun an_unverified_manager_can_unlock_only_after_authenticator_challenge() {
        val operator = FakeOperator(verified = false)
        compose.setContent { MaterialTheme { AdminAccountAssistanceDialog(operator, onClose = {}, unlockOnly = true) } }
        compose.onNodeWithText("راه‌اندازی برنامهٔ رمزساز").performClick()
        compose.onNodeWithText("test-authenticator-seed").assertIsDisplayed()
        compose.onNodeWithText("تأیید رمزساز").assertIsNotEnabled()
        compose.onNodeWithTag("assistance_totp").performTextInput("123456")
        compose.onNodeWithText("تأیید رمزساز").performClick()
        compose.onNodeWithText("تأیید دومرحله‌ای انجام شد.").assertIsDisplayed()
        compose.onNodeWithText("test-authenticator-seed").assertDoesNotExist()
        assertEquals(1, operator.verifications)
        assertEquals(0, operator.listCalls)
    }

    @Test fun approval_requires_explicit_identity_confirmation_and_recovery_stays_disabled() {
        val operator = FakeOperator(verified = true, recoveryEnabled = false)
        compose.setContent { MaterialTheme { AdminAccountAssistanceDialog(operator, onClose = {}) } }
        compose.onNodeWithTag("assistance_approve_new").performClick()
        compose.onNodeWithTag("assistance_confirm_review").assertIsNotEnabled()
        assertEquals(emptyList<String>(), operator.approvals)
        compose.onNodeWithTag("assistance_identity_check").performClick()
        compose.onNodeWithTag("assistance_confirm_review").performClick()
        compose.onNodeWithTag("assistance_activation").assertIsDisplayed()
        assertEquals(listOf("new"), operator.approvals)
        compose.onNodeWithText("کد را رساندم").performClick()
        compose.onNodeWithTag("assistance_activation").assertDoesNotExist()
        compose.onNodeWithTag("assistance_approve_reset").assertIsNotEnabled()
    }

    @Test fun failed_review_never_displays_an_activation_code_or_success() {
        val operator = FakeOperator(verified = true, reviewUnavailable = true)
        compose.setContent { MaterialTheme { AdminAccountAssistanceDialog(operator, onClose = {}) } }
        compose.onNodeWithTag("assistance_approve_new").performClick()
        compose.onNodeWithTag("assistance_identity_check").performClick()
        compose.onNodeWithTag("assistance_confirm_review").performClick()
        compose.onNodeWithText("نتیجهٔ ثبت تأیید نشد. فهرست را تازه کنید؛ تأیید را بی‌بررسی تکرار نکنید.").assertIsDisplayed()
        compose.onNodeWithTag("assistance_activation").assertDoesNotExist()
        assertEquals(emptyList<String>(), operator.approvals)
    }

    @Test fun live_registration_never_prompts_for_a_password_and_submits_assisted_request() {
        var captured: Triple<String, String, Currency>? = null
        compose.setContent {
            MaterialTheme {
                RegisterScreen(
                    isLoading = false,
                    errorMessage = null,
                    assistedRegistration = true,
                    onRegister = { _, _, _, _ -> error("Native signup must not be used") },
                    onRequestAdminProvisioning = { phone, name, currency, _ ->
                        captured = Triple(phone, name, currency)
                    },
                    onBack = {}
                )
            }
        }
        compose.onNodeWithTag("register_password_input").assertDoesNotExist()
        compose.onNodeWithTag("register_name_input").performTextInput("Test customer")
        compose.onNodeWithTag("register_phone_input").performTextInput("0700000001")
        compose.onNodeWithTag("register_terms").performScrollTo().performClick()
        compose.onNodeWithTag("register_submit_button").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(Triple("+93700000001", "Test customer", Currency.AFN), captured) }
    }

    @Test fun pilot_mode_issues_a_code_only_for_an_explicitly_verified_number_name_and_currency() {
        val operator = FakeOperator(verified = true, prefersManagerInitiation = true, managerInvitationEnabled = true)
        compose.setContent { MaterialTheme { AdminAccountAssistanceDialog(operator, onClose = {}) } }
        compose.onNodeWithTag("assistance_invite_open").performClick()
        compose.onNodeWithTag("assistance_invite_name").performScrollTo().performTextInput("  Test customer  ")
        compose.onNodeWithTag("assistance_invite_phone").performScrollTo().performTextInput("۰۷۰۰۰۰۰۰۰۱")
        compose.onNodeWithTag("assistance_invite_confirm").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("assistance_invite_currency_AFN").performScrollTo().performClick()
        compose.onNodeWithTag("assistance_invite_identity").performScrollTo().performClick()
        compose.onNodeWithTag("assistance_invite_currency_USD").performScrollTo().performClick()
        compose.onNodeWithTag("assistance_invite_confirm").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("assistance_invite_identity").performScrollTo().performClick()
        compose.onNodeWithTag("assistance_invite_confirm").performScrollTo().performClick()
        compose.onNodeWithTag("assistance_activation").assertIsDisplayed()
        assertEquals(listOf(Triple("+93700000001", "Test customer", Currency.USD)), operator.invites)
        assertEquals(emptyList<String>(), operator.recoveries)
    }

    @Test fun private_registration_invitation_redeems_code_without_a_dead_public_signup() {
        var result: Pair<String, String>? = null
        compose.setContent {
            MaterialTheme {
                RegisterScreen(isLoading = false, errorMessage = null, assistedRegistration = true,
                    privateManagerOnboarding = true, onRegister = { _, _, _, _ -> error("Native registration must be unavailable") },
                    onRequestAdminProvisioning = { _, _, _, _ -> error("Unconfigured public intake must be unavailable") },
                    onRedeemManagerCode = { code, password -> result = code to password }, onBack = {})
            }
        }
        compose.onNodeWithTag("register_submit_button").assertDoesNotExist()
        compose.onNodeWithTag("register_manager_code_button").performClick()
        compose.onNodeWithTag("manager_activation_code").performTextInput("ab".repeat(32))
        compose.onNodeWithTag("manager_activation_password").performTextInput("fixture-password")
        compose.onNodeWithText("ثبت رمز").performClick()
        compose.runOnIdle { assertEquals("ab".repeat(32) to "fixture-password", result) }
    }

    @Test fun a_configured_ingress_keeps_existing_requests_and_hides_manager_initiation() {
        val operator = FakeOperator(
            verified = true, prefersManagerInitiation = false, managerInvitationEnabled = true,
            recoveryEnabled = true, managerRecoveryEnabled = true
        )
        compose.setContent { MaterialTheme { AdminAccountAssistanceDialog(operator, onClose = {}) } }
        compose.onNodeWithTag("assistance_approve_new").assertIsDisplayed()
        compose.onNodeWithTag("assistance_invite_open").assertDoesNotExist()
        compose.onNodeWithTag("assistance_recovery_open").assertDoesNotExist()
    }

    @Test fun a_failed_manager_issue_never_displays_a_code_or_retries_automatically() {
        val operator = FakeOperator(
            verified = true, prefersManagerInitiation = true, managerInvitationEnabled = true,
            issueUnavailable = true
        )
        compose.setContent { MaterialTheme { AdminAccountAssistanceDialog(operator, onClose = {}) } }
        compose.onNodeWithTag("assistance_invite_open").performClick()
        compose.onNodeWithTag("assistance_invite_name").performScrollTo().performTextInput("Test customer")
        compose.onNodeWithTag("assistance_invite_phone").performScrollTo().performTextInput("0700000001")
        compose.onNodeWithTag("assistance_invite_currency_AFN").performScrollTo().performClick()
        compose.onNodeWithTag("assistance_invite_identity").performScrollTo().performClick()
        compose.onNodeWithTag("assistance_invite_confirm").performScrollTo().performClick()
        compose.onNodeWithTag("assistance_activation").assertDoesNotExist()
        compose.onNodeWithTag("assistance_invite_confirm").assertDoesNotExist()
        compose.onNodeWithText("صدور کد تأیید نشد. اگر درخواست ثبت شده باشد، امکان صدور دوباره تا ۱۵ دقیقه وجود ندارد.").assertIsDisplayed()
        assertEquals(1, operator.inviteAttempts)
    }

    @Test fun enabled_manager_recovery_uses_the_separate_existing_account_action_without_name_or_currency() {
        val operator = FakeOperator(
            verified = true, prefersManagerInitiation = true, managerInvitationEnabled = true,
            recoveryEnabled = true, managerRecoveryEnabled = true
        )
        compose.setContent { MaterialTheme { AdminAccountAssistanceDialog(operator, onClose = {}) } }
        compose.onNodeWithTag("assistance_recovery_open").performClick()
        compose.onNodeWithTag("assistance_invite_name").assertDoesNotExist()
        compose.onNodeWithTag("assistance_invite_currency_AFN").assertDoesNotExist()
        compose.onNodeWithTag("assistance_invite_phone").performScrollTo().performTextInput("0700000002")
        compose.onNodeWithTag("assistance_invite_confirm").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("assistance_invite_identity").performScrollTo().performClick()
        compose.onNodeWithTag("assistance_invite_confirm").performScrollTo().performClick()
        compose.onNodeWithTag("assistance_activation").assertIsDisplayed()
        assertEquals(listOf("+93700000002"), operator.recoveries)
        assertEquals(emptyList<Triple<String, String, Currency>>(), operator.invites)
    }

    @Test fun legacy_or_incomplete_capabilities_never_expose_new_actions() {
        val operator = FakeOperator(
            verified = true, prefersManagerInitiation = true,
            recoveryEnabled = false, managerRecoveryEnabled = true
        )
        compose.setContent { MaterialTheme { AdminAccountAssistanceDialog(operator, onClose = {}) } }
        compose.onNodeWithTag("assistance_approve_new").assertIsDisplayed()
        compose.onNodeWithTag("assistance_invite_open").assertDoesNotExist()
        compose.onNodeWithTag("assistance_recovery_open").assertDoesNotExist()
    }

    private class FakeOperator(
        private var verified: Boolean,
        private val recoveryEnabled: Boolean = false,
        private val reviewUnavailable: Boolean = false,
        override val prefersManagerInitiation: Boolean = false,
        private val managerInvitationEnabled: Boolean = false,
        private val managerRecoveryEnabled: Boolean = false,
        private val issueUnavailable: Boolean = false,
    ) : AssistanceOperator {
        var verifications = 0
        var listCalls = 0
        val approvals = mutableListOf<String>()
        val invites = mutableListOf<Triple<String, String, Currency>>()
        val recoveries = mutableListOf<String>()
        var inviteAttempts = 0
        override suspend fun mfaStatus() = AssistanceMfaStatus(verified, emptyList())
        override suspend fun enroll() = AssistanceMfaEnrollment(AssistanceFactor("factor", "Authenticator"), "test-authenticator-seed")
        override suspend fun verify(factorId: String, code: String) {
            check(factorId == "factor" && code == "123456")
            verifications++
            verified = true
        }
        override suspend fun list(): AssistanceQueue {
            listCalls++
            return AssistanceQueue(listOf(
                AssistanceRequest("new", AssistanceKind.PROVISIONING, "+93700000001", "Test customer", "USD"),
                AssistanceRequest("reset", AssistanceKind.RECOVERY, "+93700000002", "", "AFN"),
            ).filterNot { it.id in approvals }, recoveryEnabled, managerInvitationEnabled, managerRecoveryEnabled)
        }
        override suspend fun review(id: String, approve: Boolean, identityVerified: Boolean): AssistanceActivation? {
            check(!reviewUnavailable && approve && identityVerified && id == "new")
            approvals += id
            return AssistanceActivation("b".repeat(64), 900)
        }
        override suspend fun inviteVerified(phone: String, name: String, currency: Currency, identityVerified: Boolean): AssistanceActivation {
            inviteAttempts++
            check(prefersManagerInitiation && managerInvitationEnabled && identityVerified && !issueUnavailable)
            invites += Triple(phone, name, currency)
            return AssistanceActivation("c".repeat(64), 900)
        }
        override suspend fun initiateVerifiedRecovery(phone: String, identityVerified: Boolean): AssistanceActivation {
            check(prefersManagerInitiation && managerRecoveryEnabled && recoveryEnabled && identityVerified)
            recoveries += phone
            return AssistanceActivation("d".repeat(64), 900)
        }
    }
}
