package com.example

import com.example.data.remote.PlaceOrderRpcParams
import com.example.data.remote.serverEpochMs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class ArianaOrderQuoteContractTest {
    @Test
    fun quoteSendsExpectedCurrencyAndExactMinorAmountWithTheSameIdempotencyKey() {
        val params = PlaceOrderRpcParams(
            productId = "fixture-uc",
            recipientId = "5192847301",
            notes = "fixture",
            idempotencyKey = "14ce6be8-2c39-4db4-b6dc-e254f4a095ab",
            expectedCurrency = "USD",
            expectedPriceMinor = 449L
        )
        val codec = Json { encodeDefaults = true }
        val payload = codec.encodeToJsonElement(params).jsonObject
        assertEquals("USD", payload.getValue("p_expected_currency").jsonPrimitive.content)
        assertEquals("449", payload.getValue("p_expected_price_minor").jsonPrimitive.content)
        assertEquals(params.idempotencyKey, payload.getValue("p_idempotency_key").jsonPrimitive.content)
        assertEquals("null", payload.getValue("p_custom_amount_minor").toString())
        assertEquals(payload, codec.encodeToJsonElement(params).jsonObject)
    }
    @Test
    fun serverTimestampAcceptsSupabaseMicrosecondsAndUtcOffset() {
        val utc = "2026-12-08T11:24:15.876543Z".serverEpochMs()
        val offset = "2026-12-08T15:54:15.876543+04:30".serverEpochMs()
        assertEquals(utc, offset)
    }
}
