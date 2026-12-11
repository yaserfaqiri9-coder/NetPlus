package com.example.domain.model

import java.math.BigInteger
import org.junit.Assert.*
import org.junit.Test

class ReportingMoneyTest {
    @Test fun keepsExactLedgerTotalsBeyondLongAndNegativeMargins() {
        assertEquals("18,446,744,073,709,551,614 تومان", formatReportingMoney(BigInteger("18446744073709551614"), Currency.TOMAN))
        assertEquals("-12.03 دالر", formatReportingMoney(BigInteger("-1203"), Currency.USD))
        assertEquals("12 دالر", formatReportingMoney(BigInteger("1200"), Currency.USD))
    }

    @Test fun parsesPersianAmountsAndRequiresExplicitZero() {
        assertEquals(1234L, parseReportingCost("۱۲٫۳۴", Currency.USD))
        assertEquals(1200L, parseReportingCost("١٢", Currency.USD))
        assertEquals(150L, parseReportingCost("1.5", Currency.USD))
        assertEquals(0L, parseReportingCost("۰", Currency.AFN))
        assertNull(parseReportingCost("", Currency.AFN))
        assertNull(parseReportingCost("10.50", Currency.TOMAN))
        assertNull(parseReportingCost("-5", Currency.USD))
        assertNull(parseReportingCost("1.005", Currency.USD))
        assertNull(parseReportingCost("1,2", Currency.AFN))
    }

    @Test fun rejectsOverflowInsteadOfWrappingAnAmount() {
        assertEquals(Long.MAX_VALUE, parseReportingCost("92233720368547758.07", Currency.USD))
        assertNull(parseReportingCost("92233720368547758.08", Currency.USD))
        assertNull(parseReportingCost("9223372036854775808", Currency.TOMAN))
    }
}
