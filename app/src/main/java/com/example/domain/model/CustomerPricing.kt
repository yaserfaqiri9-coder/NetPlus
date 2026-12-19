package com.example.domain.model

import java.math.RoundingMode

/** All inputs are minor units. Round only once, to a whole target minor unit. */
internal fun convertSaleAmount(amount: Long, base: Long, quote: Long): Long? {
    if (amount <= 0 || base <= 0 || quote <= 0) return null
    return try {
        amount.toBigDecimal().multiply(quote.toBigDecimal())
            .divide(base.toBigDecimal(), 0, RoundingMode.HALF_UP).longValueExact().takeIf { it > 0 }
    } catch (_: ArithmeticException) { null }
}
