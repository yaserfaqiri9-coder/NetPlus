package com.example.data.remote

import com.example.domain.model.Currency

internal enum class HostedCurrencyGate { READY, SELECT, UNCONFIRMED }

/** Missing hosted state never opens a Google wallet. Legacy non-Google accounts remain compatible. */
internal fun SupabaseProfileDto.hostedCurrencyGate(requireExplicitState: Boolean): HostedCurrencyGate {
    if (!isActive || currency !in Currency.entries.map { it.code }) return HostedCurrencyGate.UNCONFIRMED
    return when (currencySelectionPending) {
        true -> if (role == "customer") HostedCurrencyGate.SELECT else HostedCurrencyGate.UNCONFIRMED
        false -> HostedCurrencyGate.READY
        null -> if (requireExplicitState) HostedCurrencyGate.UNCONFIRMED else HostedCurrencyGate.READY
    }
}
