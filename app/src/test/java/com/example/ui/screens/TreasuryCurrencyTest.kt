package com.example.ui.screens

import com.example.domain.model.Currency
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class TreasuryCurrencyTest {
    @Test fun independentOpeningAndFundingForAllThreeCurrencies() {
        val samples = listOf(
            Triple(Currency.AFN, "۱٬۲۰۰", 1200L),
            Triple(Currency.USD, "۱۲٫۳۵", 1235L),
            Triple(Currency.TOMAN, "۱۲۰٬۰۰۰٬۰۰۰", 120000000L)
        )
        for ((unit, text, minor) in samples) {
            val args = treasuryReportArgs(unit, "مجموع", 0, TreasuryFilters())
            assertEquals(unit.code, args.getValue("p_currency").jsonPrimitive.content)
            for (name in listOf("p_from", "p_to", "p_amount", "p_manager", "p_customer", "p_kind")) {
                assertEquals(JsonNull, args.getValue(name))
            }
            for (opened in listOf(false, true)) {
                val key = java.util.UUID.randomUUID().toString()
                val payload = treasuryFundArgs(unit, opened, text, " 123 ", " آزمایش ", key)
                assertEquals(unit.code, payload.getValue("p_currency").jsonPrimitive.content)
                assertEquals(if (opened) "funding" else "opening", payload.getValue("p_kind").jsonPrimitive.content)
                assertEquals(minor, payload.getValue("p_amount").jsonPrimitive.long)
                assertEquals(key, payload.getValue("p_key").jsonPrimitive.content)
                assertEquals(payload, treasuryFundArgs(unit, opened, text, "123", "آزمایش", key))
            }
        }
    }

    @Test fun zeroAllowedForOpeningOnlyAndNumbersNeverRounded() {
        for (currency in Currency.entries) {
            assertEquals(0L, treasuryMinor("۰", currency, false))
            assertNull(treasuryMinor("۰", currency, true))
            assertNull(treasuryMinor("-1", currency, false))
            assertNull(treasuryMinor("1.001", currency, false))
            assertNull(treasuryMinor("2E5", currency, false))
        }
        assertEquals(0L, treasuryMinor("٠٫٠٠", Currency.USD, false))
        assertEquals(1L, treasuryMinor("۰٫۰۱", Currency.USD, true))
        assertNull(treasuryMinor("1.01", Currency.TOMAN, false))
        assertNull(treasuryMinor("92233720368547758.08", Currency.USD, false))
        val args = treasuryFundArgs(Currency.TOMAN, false, "9007199254740993", "1", "test", java.util.UUID.randomUUID().toString())
        assertTrue(args.getValue("p_amount").jsonPrimitive.isString)
        assertEquals(9007199254740993L, args.getValue("p_amount").jsonPrimitive.long)
    }

    @Test fun wrongCurrencyMissingOpeningFlagAndCrossCurrencyEntriesAreRejected() {
        val good = """{"currency":"USD","balance":0,"opened":false,"entries":[]}"""
        assertEquals(false, parseTreasuryReport(good, Currency.USD)["opened"]?.jsonPrimitive?.boolean)
        assertTrue(runCatching { parseTreasuryReport(good, Currency.AFN) }.isFailure)
        assertTrue(runCatching { parseTreasuryReport(good.replace("false", "null"), Currency.USD) }.isFailure)
        val bad = good.replace("[]", """[{"currency":"AFN","id":"test","kind":"opening"}]""")
        assertTrue(runCatching { parseTreasuryReport(bad, Currency.USD) }.isFailure)
    }

    @Test fun dailySeriesIsPerCurrencyAndRejectsDuplicatesAndMissingDays() {
        val series = buildJsonArray {
            for (i in 1..7) for (unit in Currency.entries) add(buildJsonObject {
                put("day","2026-12-0$i"); put("currency",unit.code)
                put("amount", (unit.minorFactor * i).toString()); put("count", i)
            })
        }
        val parsed = parseSalesWeek(series.toString())
        assertEquals(700.toBigInteger(), parsed.getValue(Currency.USD).last().amount)
        assertEquals(7.toBigInteger(), parsed.getValue(Currency.TOMAN).last().amount)
        assertTrue(runCatching { parseSalesWeek(series.toString().replace("2026-12-07", "2026-12-06")) }.isFailure)
        assertTrue(runCatching { parseSalesWeek(JsonArray(series.dropLast(1)).toString()) }.isFailure)
    }
}
