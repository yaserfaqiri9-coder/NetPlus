package com.example.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.remote.PaymentMethodDto
import com.example.data.remote.PaymentMethodDraft
import com.example.data.remote.PaymentMethodsRemote
import com.example.data.remote.depositRequestV2Payload
import com.example.data.remote.isPaymentImagePath
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaymentMethodsTest {
    @get:Rule val compose = createComposeRule()

    private fun method(id: String, currency: String = "AFN", revision: Int = 1) =
        PaymentMethodDto(id, "روش بررسی", "TEST-NOT-A-DESTINATION", "مقادیر آزمایشی", "", currency = currency,
            isActive = true, sortOrder = 0, revision = revision)

    @Test fun customerMustChooseCurrentMethodAndUnsupportedCurrencyCannotSubmit() {
        val record = method("one")
        val rows = mutableStateOf(listOf(record))
        val selection = mutableStateOf<String?>(null)
        val remote = PaymentMethodsRemote(client = null)
        compose.setContent {
            MaterialTheme {
                val selected = selectedPaymentMethod(rows.value, selection.value, "AFN")
                CustomerPaymentMethodPicker("test", PaymentMethodsState(rows.value), selected, true,
                    onChoose = { selection.value = it }, onRefresh = {}, remote = remote)
            }
        }
        compose.onNodeWithText("شماره حساب: TEST-NOT-A-DESTINATION").assertDoesNotExist()
        compose.onNodeWithTag("payment_method_one").performClick()
        compose.onNodeWithText("شماره حساب: TEST-NOT-A-DESTINATION").assertIsDisplayed()
        compose.runOnIdle { rows.value = listOf(record.copy(revision = 2)) }
        compose.onNodeWithText("شماره حساب: TEST-NOT-A-DESTINATION").assertDoesNotExist()
        assertNull(selectedPaymentMethod(listOf(record), record.selectionKey, "USD"))
        assertNull(selectedPaymentMethod(listOf(record.copy(archivedAt = "fixture")), record.selectionKey, "AFN"))
        assertNull(selectedPaymentMethod(listOf(record.copy(isActive = false)), record.selectionKey, "AFN"))
    }

    @Test fun depositPayloadUsesExpectedMethodRevisionAndNeverTrustsClientCurrencyOrUser() {
        val body = depositRequestV2Payload("deposit", "method", 7, 100L, "REF", "", null)
        assertEquals("deposit", body["p_id"]?.jsonPrimitive?.content)
        assertEquals("method", body["p_payment_method_id"]?.jsonPrimitive?.content)
        assertEquals("7", body["p_expected_method_revision"]?.jsonPrimitive?.content)
        assertEquals("100", body["p_amount_minor"]?.jsonPrimitive?.content)
        assertEquals(JsonNull, body["p_receipt_path"])
        assertFalse(body.containsKey("p_currency"))
        assertFalse(body.containsKey("p_user_id"))
    }

    @Test fun methodDraftAndPrivateImagePathValidation() {
        val draft = PaymentMethodDraft("روش بررسی", "Fixture only", "Test name", "", null, "AFN", false, 0)
        assertTrue(draft.isValid)
        assertFalse(draft.copy(accountNumber = " ").isValid)
        assertFalse(draft.copy(currency = "OTHER").isValid)
        assertTrue(isPaymentImagePath("payment/9895c068-d752-481d-8c9a-380acbfa9cfb.png"))
        assertFalse(isPaymentImagePath("https://fixture.invalid/image.png"))
        assertFalse(isPaymentImagePath("payment/../image.png"))
    }
}
