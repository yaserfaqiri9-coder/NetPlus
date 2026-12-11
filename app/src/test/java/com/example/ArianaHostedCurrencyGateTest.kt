package com.example

import com.example.data.remote.HostedCurrencyGate
import com.example.data.remote.SupabaseProfileDto
import com.example.data.remote.hostedCurrencyGate
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ArianaHostedCurrencyGateTest {
    @Test
    fun googlePendingFlagBlocksStoreDespiteAfnPlaceholderAndRequiresActualSelection() {
        val profile = Json.decodeFromString<SupabaseProfileDto>(
            """{"id":"fixture","full_name":"Fixture Customer","currency":"AFN","currency_selection_pending":true}"""
        )
        assertEquals(HostedCurrencyGate.SELECT, profile.hostedCurrencyGate(requireExplicitState = true))
        assertEquals(HostedCurrencyGate.SELECT, profile.hostedCurrencyGate(requireExplicitState = false))
    }

    @Test
    fun persistedConfirmedCurrenciesAreNotRequestedAgain() {
        listOf("AFN", "USD", "TOMAN").forEach { code ->
            val profile = SupabaseProfileDto(id = "fixture", fullName = "Fixture", currency = code, currencySelectionPending = false)
            assertEquals(HostedCurrencyGate.READY, profile.hostedCurrencyGate(requireExplicitState = true))
        }
    }

    @Test
    fun missingServerFieldIsUnsafeForGoogleButNonGoogleLegacyCustomersAndManagersContinue() {
        val legacy = Json.decodeFromString<SupabaseProfileDto>("""{"id":"fixture","full_name":"Fixture"}""")
        assertEquals(HostedCurrencyGate.UNCONFIRMED, legacy.hostedCurrencyGate(requireExplicitState = true))
        assertEquals(HostedCurrencyGate.READY, legacy.hostedCurrencyGate(requireExplicitState = false))
        assertEquals(HostedCurrencyGate.READY, legacy.copy(role = "admin").hostedCurrencyGate(requireExplicitState = false))
        assertEquals(HostedCurrencyGate.UNCONFIRMED, legacy.copy(role = "admin", currencySelectionPending = true).hostedCurrencyGate(true))
        assertEquals(HostedCurrencyGate.UNCONFIRMED, legacy.copy(isActive = false, currencySelectionPending = false).hostedCurrencyGate(true))
        assertEquals(HostedCurrencyGate.UNCONFIRMED, legacy.copy(currency = "INVALID", currencySelectionPending = false).hostedCurrencyGate(true))
    }
}
