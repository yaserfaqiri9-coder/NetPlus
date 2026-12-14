package com.example.domain.model

import org.junit.Assert.*
import org.junit.Test

class CurrencyExtremesTest {
    @Test fun formattingMinLongKeepsAnExactMagnitudeAndOneSign() {
        assertEquals("-9,223,372,036,854,775,808 "+Currency.AFN.symbolLabel,
            formatCurrencyAmount(Long.MIN_VALUE,Currency.AFN))
        assertEquals("-92,233,720,368,547,758.08 "+Currency.USD.symbolLabel,
            formatCurrencyAmount(Long.MIN_VALUE,Currency.USD))
    }
    @Test fun decimalBoundariesNeverRoundOrOverflow() {
        assertEquals(Long.MAX_VALUE,parseCurrencyInputToMinor("92233720368547758.07",Currency.USD))
        assertNull(parseCurrencyInputToMinor("92233720368547758.08",Currency.USD))
        assertNull(parseCurrencyInputToMinor("1.001",Currency.USD))
        assertNull(parseCurrencyInputToMinor("1.5",Currency.AFN))
        assertEquals(125L,parseCurrencyInputToMinor("1.25",Currency.USD))
    }
}
