package com.example.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TreasuryPeriodTest {
    @Test fun kabulMidnightStartsNewDayAndMonthBeforeUtcMidnight() {
        val march = 1772307000000L // 1 March 2026, 00:00 in Kabul
        assertEquals("2026-02-27T19:30:00Z", treasuryStartUtc("روزانه", march - 1))
        assertEquals("2026-01-31T19:30:00Z", treasuryStartUtc("ماهانه", march - 1))
        assertEquals("2026-02-28T19:30:00Z", treasuryStartUtc("روزانه", march))
        assertEquals("2026-02-28T19:30:00Z", treasuryStartUtc("ماهانه", march))
        assertNull(treasuryStartUtc("مجموع", march))
    }
}
