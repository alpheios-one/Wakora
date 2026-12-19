package app.wakora.alarm

import app.wakora.data.Alarm
import java.time.LocalTime
import java.time.ZonedDateTime

object NextAlarmCalculator {

  /**
   * Next moment strictly after [now] at which [alarm] rings, or null if it is disabled.
   *
   * A wall-clock time that does not exist on a day (spring-forward gap) is moved forward
   * by the length of the gap, as [ZonedDateTime.of] does. An alarm with a date rings only on
   * that date: once it has passed, there is no next moment.
   */
  fun next(alarm: Alarm, now: ZonedDateTime): ZonedDateTime? {
    if (!alarm.enabled) return null
    val time = LocalTime.of(alarm.hour, alarm.minute)
    alarm.localDate?.let { date -> return ZonedDateTime.of(date, time, now.zone).takeIf { it.isAfter(now) } }
    // Eight days covers "same weekday next week" when today's slot has already passed.
    for (offset in 0L..7L) {
      val date = now.toLocalDate().plusDays(offset)
      if (alarm.isRepeating && date.dayOfWeek.value !in alarm.days) continue
      val candidate = ZonedDateTime.of(date, time, now.zone)
      if (candidate.isAfter(now)) return candidate
    }
    return null
  }
}
