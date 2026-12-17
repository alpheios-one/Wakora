package app.wakora.alarm

import app.wakora.data.Alarm
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
