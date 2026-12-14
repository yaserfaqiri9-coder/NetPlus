package com.example.domain.model

import java.text.NumberFormat
import java.util.Locale

enum class Currency(
    val code: String,
    val persianName: String,
    val symbolLabel: String,
    val minorFactor: Long
) {
    AFN(
        code = "AFN",
        persianName = "افغانی",
        symbolLabel = "افغانی",
        minorFactor = 1L
    ),
    USD(
        code = "USD",
        persianName = "دالر آمریکا",
        symbolLabel = "دالر",
        minorFactor = 100L
    ),
    TOMAN(
        code = "TOMAN",
        persianName = "تومان ایران",
        symbolLabel = "تومان",
        minorFactor = 1L
    );

    companion object {
        fun fromCode(raw: String?): Currency =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: AFN
    }
}

/**
 * Formats an exact integer minor-unit amount in the user's selected currency.
 * Never uses Float/Double and never displays cents or abstract tokens.
 */
fun formatCurrencyAmount(amountMinor: Long, currency: Currency, includePlusSign: Boolean = false): String {
    val absValue = java.math.BigInteger.valueOf(amountMinor).abs()
    val signPrefix = when {
        amountMinor < 0 -> "-"
        includePlusSign && amountMinor > 0 -> "+"
        else -> ""
    }
    val nf = NumberFormat.getIntegerInstance(Locale.US)
    val numericPart = when (currency) {
        Currency.AFN, Currency.TOMAN -> nf.format(absValue)
        Currency.USD -> {
            val parts = absValue.divideAndRemainder(java.math.BigInteger.valueOf(100L))
            val whole = parts[0]
            val remainder = parts[1]
            if (remainder.signum() == 0) {
                nf.format(whole)
            } else {
                val remStr = remainder.toString().padStart(2, '0')
                "${nf.format(whole)}.$remStr"
            }
        }
    }
    return "$signPrefix$numericPart ${currency.symbolLabel}"
}

/**
 * Parses a user-entered decimal/integer amount string into exact minor units.
 * Returns null if invalid or <= 0.
 */
fun parseCurrencyInputToMinor(input: String, currency: Currency): Long? {
    val normalized = AfghanPhoneUtils.toAsciiDigits(input.trim()).replace('٫', '.').replace('٬', ',')
    if (',' in normalized && !Regex("[0-9]{1,3}(,[0-9]{3})+([.][0-9]{1,2})?").matches(normalized)) return null
    val cleaned = normalized.replace(",", "")
    if (!Regex(if (currency == Currency.USD) "[0-9]+([.][0-9]{1,2})?" else "[0-9]+").matches(cleaned)) return null
    if (cleaned.isEmpty()) return null
    return when (currency) {
        Currency.AFN, Currency.TOMAN -> {
            val whole = cleaned.toLongOrNull() ?: return null
            if (whole <= 0L) null else whole
        }
        Currency.USD -> {
            val parts = cleaned.split(".")
            if (parts.size > 2) return null
            val whole = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return null
            val frac = if (parts.size == 2) {
                val rawFrac = parts[1]
                if (rawFrac.length > 2) return null
                rawFrac.padEnd(2, '0').toLongOrNull() ?: return null
            } else 0L
            if (whole < 0L || whole > (Long.MAX_VALUE-frac)/100L) return null
            val total = whole * 100L + frac
            if (total <= 0L) null else total
        }
    }
}
