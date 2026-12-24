package app.wakora.alarm

import app.wakora.data.Alarm
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

object NextAlarmCalculator {

  /**
   * Next moment strictly after [now] at which [alarm] rings, or null if it is disabled.
   *
   * A wall-clock time that does not exist on a day (spring-forward gap) is moved forward
   * by the length of the gap, as [ZonedDateTime.of] does. An alarm with a date rings only on
   * that date: once it has passed, there is no next moment. A ring dismissed early
   * ([Alarm.skippedRingAt]) is passed over.
   */
  fun next(alarm: Alarm, now: ZonedDateTime): ZonedDateTime? {
    if (!alarm.enabled) return null
    val time = LocalTime.of(alarm.hour, alarm.minute)
    alarm.localDate?.let { date -> return ZonedDateTime.of(date, time, now.zone).takeIf { it.isAfter(now) && !alarm.skips(it) } }
    // Eight days covers "same weekday next week" when today's slot has already passed.
    for (offset in 0L..7L) {
      val date = now.toLocalDate().plusDays(offset)
      if (alarm.isRepeating && date.dayOfWeek.value !in alarm.days) continue
      val candidate = ZonedDateTime.of(date, time, now.zone)
      if (candidate.isAfter(now) && !alarm.skips(candidate)) return candidate
    }
    return null
  }

  /** The next moment any of [alarms] rings: its next ring, or the end of a snooze that is running. */
  fun nextRing(alarms: List<Alarm>, now: ZonedDateTime): ZonedDateTime? {
    val nowMillis = now.toInstant().toEpochMilli()
    val snoozes = alarms.mapNotNull { alarm ->
      alarm.snoozedUntil?.takeIf { it > nowMillis }?.let { ZonedDateTime.ofInstant(Instant.ofEpochMilli(it), now.zone) }
    }
    return (alarms.mapNotNull { next(it, now) } + snoozes).minOrNull()
  }

  /** Whether [alarm] still rings at [atMillis], seen from [now]: as its next ring or as the end of its snooze. */
  fun ringsAt(alarm: Alarm, atMillis: Long, now: ZonedDateTime): Boolean =
    alarm.snoozedUntil == atMillis || next(alarm, now)?.toInstant()?.toEpochMilli() == atMillis

  private fun Alarm.skips(at: ZonedDateTime) = skippedRingAt == at.toInstant().toEpochMilli()
}
