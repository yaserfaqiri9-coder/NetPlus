package com.example.domain.model

import java.math.BigInteger

internal fun formatReportingMoney(amount: BigInteger, currency: Currency): String {
    val (whole, fraction) = amount.abs().divideAndRemainder(BigInteger.valueOf(currency.minorFactor))
    val grouped = whole.toString().reversed().chunked(3).joinToString(",").reversed()
    val decimal = if (fraction.signum() == 0) "" else "." + fraction.toString().padStart(2, '0')
    return "${if (amount.signum() < 0) "-" else ""}$grouped$decimal ${currency.symbolLabel}"
}

/** A zero fulfillment cost must be explicitly entered; empty or malformed text is not zero. */
internal fun parseReportingCost(input: String, currency: Currency): Long? {
    val raw = input.trim()
    if (raw.isEmpty() || raw.length > 32) return null
    val normalized = raw.map { ch ->
        when {
            ch == '.' || ch == '٫' -> '.'
            ch in '۰'..'۹' -> '0' + (ch - '۰')
            ch in '٠'..'٩' -> '0' + (ch - '٠')
            else -> ch
        }
    }.joinToString("")
    val pattern = if (currency == Currency.USD) Regex("[0-9]+(?:\\.[0-9]{1,2})?") else Regex("[0-9]+")
    if (!pattern.matches(normalized)) return null
    val parts = normalized.split('.')
    val major = parts.first().toBigIntegerOrNull() ?: return null
    val minor = (parts.getOrNull(1)?.padEnd(2, '0') ?: "0").toBigInteger()
    val amount = major * BigInteger.valueOf(currency.minorFactor) + minor
    return if (amount <= BigInteger.valueOf(Long.MAX_VALUE)) amount.toLong() else null
}
