package com.example

import com.example.data.remote.AdminAdjustBalanceRpcParams
import com.example.data.remote.adminBalanceIntentHash
import com.example.data.remote.allowLegacyAdminBalanceFallback
import com.example.data.remote.legacyAdminBalancePayload
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class ArianaAdminWalletContractTest {
    @Test
    fun sendsExactDisplayedCurrencyAndKeepsSameWriteTokenForLegacyCompatibility() {
        val params = AdminAdjustBalanceRpcParams("wallet-user", 449L, true, "REF-1", "fixture", "fixed-request", "USD")
        val payload = Json.encodeToJsonElement(params).jsonObject
        assertEquals("USD", payload.getValue("p_expected_currency").jsonPrimitive.content)
        assertEquals("449", payload.getValue("p_amount_minor").jsonPrimitive.content)
        assertEquals("fixed-request", payload.getValue("p_idempotency_key").jsonPrimitive.content)
        assertEquals(payload.filterKeys { it != "p_expected_currency" }, legacyAdminBalancePayload(payload).toMap())
    }

    @Test
    fun fallsBackOnlyForMissingFunctionWhenGoogleIsDisabled() {
        assertTrue(allowLegacyAdminBalanceFallback(false, "PGRST202"))
        listOf(null, "PT409", "PGRST203", "42501", "P0001", "57014").forEach {
            assertFalse(allowLegacyAdminBalanceFallback(false, it))
        }
        assertFalse(allowLegacyAdminBalanceFallback(true, "PGRST202"))
    }

    @Test
    fun changingAnUnconfirmedIntentCurrencyCannotReuseItsRetryTokenThroughTheForm() {
        val usd = adminBalanceIntentHash("wallet-user", 449L, true, "REF-1", "fixture", "USD")
        assertEquals(usd, adminBalanceIntentHash("wallet-user", 449L, true, "REF-1", "fixture", "USD"))
        assertNotEquals(usd, adminBalanceIntentHash("wallet-user", 449L, true, "REF-1", "fixture", "AFN"))
        assertNotEquals(usd, adminBalanceIntentHash("wallet-user", 449L, false, "REF-1", "fixture", "USD"))
    }
}
