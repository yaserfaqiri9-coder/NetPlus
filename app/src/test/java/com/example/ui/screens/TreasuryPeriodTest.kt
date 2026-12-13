package com.example.ui.screens
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test
class TreasuryPeriodTest {
 @Test fun kabulDayAndMonthUseLocalMidnight() {
  val now=Instant.parse("2026-12-13T10:00:00Z").toEpochMilli()
  assertEquals("2026-12-12T19:30:00Z",treasuryPeriodStart("روزانه",now))
  assertEquals("2026-11-30T19:30:00Z",treasuryPeriodStart("ماهانه",now))
  assertNull(treasuryPeriodStart("مجموع",now))
 }
 @Test fun monthRolloverUsesKabulRatherThanUtcDate() {
  val now=Instant.parse("2026-12-31T21:00:00Z").toEpochMilli()
  assertEquals("2026-12-31T19:30:00Z",treasuryPeriodStart("روزانه",now))
  assertEquals("2026-12-31T19:30:00Z",treasuryPeriodStart("ماهانه",now))
 }
}
