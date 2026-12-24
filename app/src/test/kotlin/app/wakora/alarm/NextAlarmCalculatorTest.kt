package app.wakora.alarm

import app.wakora.data.Alarm
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextAlarmCalculatorTest {
  private val zone = ZoneId.of("Europe/Zurich")

  private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = ZonedDateTime.of(y, mo, d, h, mi, 0, 0, zone)

  @Test
  fun oneTime_laterToday() {
    val alarm = Alarm(id = 1, hour = 7, minute = 30)
    val now = at(2026, 12, 15, 6, 0) // Tuesday
    assertEquals(at(2026, 12, 15, 7, 30), NextAlarmCalculator.next(alarm, now))
  }

  @Test
  fun oneTime_alreadyPassed_movesToTomorrow() {
    val alarm = Alarm(id = 1, hour = 7, minute = 30)
    val now = at(2026, 12, 15, 8, 0)
    assertEquals(at(2026, 12, 16, 7, 30), NextAlarmCalculator.next(alarm, now))
  }

  @Test
  fun exactlyNow_isNotReturned() {
    val alarm = Alarm(id = 1, hour = 7, minute = 30)
    val now = at(2026, 12, 15, 7, 30)
    assertEquals(at(2026, 12, 16, 7, 30), NextAlarmCalculator.next(alarm, now))
  }

  @Test
  fun disabled_returnsNull() {
    assertNull(NextAlarmCalculator.next(Alarm(id = 1, hour = 7, minute = 0, enabled = false), at(2026, 12, 15, 6, 0)))
  }

  @Test
  fun weekdays_skipsWeekend() {
    val alarm = Alarm(id = 1, hour = 6, minute = 0, days = setOf(1, 2, 3, 4, 5))
    val now = at(2026, 12, 18, 7, 0) // Friday after the alarm
    assertEquals(at(2026, 12, 21, 6, 0), NextAlarmCalculator.next(alarm, now)) // Monday
  }

  @Test
  fun singleWeekday_passedToday_nextWeek() {
    val alarm = Alarm(id = 1, hour = 6, minute = 0, days = setOf(2)) // Tuesday
    val now = at(2026, 12, 15, 6, 1) // Tuesday, just after
    assertEquals(at(2026, 12, 22, 6, 0), NextAlarmCalculator.next(alarm, now))
  }

  @Test
  fun springForwardGap_shiftsByGap() {
    // 29.03.2026: clocks jump from 02:00 to 03:00 in Zurich.
    val alarm = Alarm(id = 1, hour = 2, minute = 30)
    val now = at(2026, 3, 28, 23, 0)
    assertEquals(ZonedDateTime.of(2026, 3, 29, 3, 30, 0, 0, zone), NextAlarmCalculator.next(alarm, now))
  }

  @Test
  fun fallBack_usesFirstOccurrence() {
    // 25.10.2026: 02:30 occurs twice; the earlier offset (+02:00) comes first.
    val alarm = Alarm(id = 1, hour = 2, minute = 30)
    val now = at(2026, 10, 25, 0, 0)
    val result = NextAlarmCalculator.next(alarm, now)!!
    assertEquals(2, result.hour)
    assertEquals(2 * 3600, result.offset.totalSeconds)
  }

  @Test
  fun dated_ringsOnThatDay() {
    val alarm = Alarm(id = 1, hour = 7, minute = 30, date = "2026-12-24")
    assertEquals(at(2026, 12, 24, 7, 30), NextAlarmCalculator.next(alarm, at(2026, 12, 15, 6, 0)))
  }

  @Test
  fun dated_moreThanAWeekAhead() {
    val alarm = Alarm(id = 1, hour = 6, minute = 0, date = "2027-03-01")
    assertEquals(at(2027, 3, 1, 6, 0), NextAlarmCalculator.next(alarm, at(2026, 12, 15, 6, 0)))
  }

  @Test
  fun dated_todayLater() {
    val alarm = Alarm(id = 1, hour = 7, minute = 30, date = "2026-12-15")
    assertEquals(at(2026, 12, 15, 7, 30), NextAlarmCalculator.next(alarm, at(2026, 12, 15, 6, 0)))
  }

  @Test
  fun dated_passedToday_returnsNull() {
    val alarm = Alarm(id = 1, hour = 7, minute = 30, date = "2026-12-15")
    assertNull(NextAlarmCalculator.next(alarm, at(2026, 12, 15, 7, 30)))
  }

  @Test
  fun dated_pastDay_returnsNull() {
    val alarm = Alarm(id = 1, hour = 7, minute = 30, date = "2026-12-14")
    assertNull(NextAlarmCalculator.next(alarm, at(2026, 12, 15, 6, 0)))
  }

  @Test
  fun dated_takesPrecedenceOverDays() {
    // 2026-12-24 is a Thursday; Monday alone would ring on 2026-12-21.
    val alarm = Alarm(id = 1, hour = 7, minute = 0, days = setOf(1), date = "2026-12-24")
    assertEquals(at(2026, 12, 24, 7, 0), NextAlarmCalculator.next(alarm, at(2026, 12, 15, 6, 0)))
    assertEquals(false, alarm.isRepeating)
  }

  @Test
  fun dated_unreadableDate_actsAsOneTime() {
    val alarm = Alarm(id = 1, hour = 7, minute = 30, date = "not a date")
    assertEquals(at(2026, 12, 16, 7, 30), NextAlarmCalculator.next(alarm, at(2026, 12, 15, 8, 0)))
  }

  @Test
  fun dated_springForwardGap_movesForward() {
    // 2027-03-28 02:30 does not exist in Zurich; it rings at 03:30.
    val alarm = Alarm(id = 1, hour = 2, minute = 30, date = "2027-03-28")
    val result = NextAlarmCalculator.next(alarm, at(2027, 3, 27, 12, 0))!!
    assertEquals(3, result.hour)
    assertEquals(30, result.minute)
  }

  @Test
  fun skippedRing_repeating_movesToNextDay() {
    val alarm = Alarm(id = 1, hour = 7, minute = 0, days = (1..7).toSet(), skippedRingAt = at(2026, 12, 15, 7, 0).toInstant().toEpochMilli())
    assertEquals(at(2026, 12, 16, 7, 0), NextAlarmCalculator.next(alarm, at(2026, 12, 15, 6, 45)))
  }

  @Test
  fun skippedRing_onlyOneWeekday_movesToNextWeek() {
    val alarm = Alarm(id = 1, hour = 7, minute = 0, days = setOf(2), skippedRingAt = at(2026, 12, 15, 7, 0).toInstant().toEpochMilli())
    assertEquals(at(2026, 12, 22, 7, 0), NextAlarmCalculator.next(alarm, at(2026, 12, 15, 6, 45)))
  }

  @Test
  fun skippedRing_inThePast_changesNothing() {
    val alarm = Alarm(id = 1, hour = 7, minute = 0, days = (1..7).toSet(), skippedRingAt = at(2026, 12, 14, 7, 0).toInstant().toEpochMilli())
    assertEquals(at(2026, 12, 15, 7, 0), NextAlarmCalculator.next(alarm, at(2026, 12, 15, 6, 45)))
  }

  private fun millis(at: ZonedDateTime) = at.toInstant().toEpochMilli()

  @Test
  fun ringsAt_theNextRing() {
    val alarm = Alarm(id = 1, hour = 7, minute = 0)
    assertTrue(NextAlarmCalculator.ringsAt(alarm, millis(at(2026, 12, 15, 7, 0)), at(2026, 12, 15, 6, 59)))
  }

  @Test
  fun ringsAt_notOnceDismissedEarly() {
    // One-time alarm dismissed early: switched off, so a clock video left over for it does nothing.
    val off = Alarm(id = 1, hour = 7, minute = 0, enabled = false)
    assertFalse(NextAlarmCalculator.ringsAt(off, millis(at(2026, 12, 15, 7, 0)), at(2026, 12, 15, 6, 59)))
    // Repeating alarm dismissed early: that ring is skipped.
    val skipped = Alarm(id = 1, hour = 7, minute = 0, days = (1..7).toSet(), skippedRingAt = millis(at(2026, 12, 15, 7, 0)))
    assertFalse(NextAlarmCalculator.ringsAt(skipped, millis(at(2026, 12, 15, 7, 0)), at(2026, 12, 15, 6, 59)))
  }

  @Test
  fun ringsAt_notAfterTheTimeWasChanged() {
    val alarm = Alarm(id = 1, hour = 7, minute = 30)
    assertFalse(NextAlarmCalculator.ringsAt(alarm, millis(at(2026, 12, 15, 7, 0)), at(2026, 12, 15, 6, 59)))
  }

  @Test
  fun ringsAt_theEndOfASnooze() {
    val end = millis(at(2026, 12, 15, 7, 10))
    val alarm = Alarm(id = 1, hour = 7, minute = 0, enabled = false, snoozedUntil = end)
    assertTrue(NextAlarmCalculator.ringsAt(alarm, end, at(2026, 12, 15, 7, 9)))
  }
}
