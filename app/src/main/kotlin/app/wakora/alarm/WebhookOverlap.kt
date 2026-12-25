package app.wakora.alarm

import app.wakora.data.Alarm
import app.wakora.data.AutomationPreset
import app.wakora.data.activeWebhooks
import app.wakora.data.leadMinutes
import java.time.Duration
import java.time.ZonedDateTime

/**
 * Finds alarms whose webhooks overlap in time. An alarm with webhooks takes up the time from its
 * first webhook before the ring to the end of its ring: the ring duration, or [UNLIMITED_MINUTES]
 * for an alarm that rings without a limit (its end is not known, so a likely one is assumed and
 * said so). Two such spans that meet on the same morning mean the webhooks of one alarm fire while
 * the other is still going, as the light of a later alarm switching while an earlier one rings.
 * Only a hint: the user decides whether to switch an alarm off.
 */
object WebhookOverlap {
  /** Minutes an alarm without a ring limit is counted as ringing. */
  const val UNLIMITED_MINUTES = 60L
  /** How far ahead rings are compared: a week covers every weekday. */
  private val AHEAD: Duration = Duration.ofDays(8)

  /** An other alarm overlapping, and whether a span was counted with [UNLIMITED_MINUTES]. */
  data class Overlap(val other: Alarm, val otherUnlimited: Boolean)

  data class Result(val alarm: Alarm, val unlimited: Boolean, val overlaps: List<Overlap>)

  /**
   * The enabled alarms among [others] whose webhook spans meet those of [alarm], over the coming
   * week from [now]; null if [alarm] is off, has no webhooks or meets none. [defaultRingMinutes]
   * is the ring duration from the settings (0 = without a limit), [presets] the automation presets there.
   */
  fun check(alarm: Alarm, others: List<Alarm>, defaultRingMinutes: Int, now: ZonedDateTime, presets: List<AutomationPreset>): Result? {
    if (!alarm.enabled || !hasWebhooks(alarm, presets)) return null
    val mine = spans(alarm, defaultRingMinutes, now, presets)
    if (mine.isEmpty()) return null
    val overlaps = others
      .filter { it.id != alarm.id && it.enabled && hasWebhooks(it, presets) }
      .filter { other -> spans(other, defaultRingMinutes, now, presets).any { o -> mine.any { m -> m.first < o.second && o.first < m.second } } }
      .map { Overlap(it, unlimited(it, defaultRingMinutes)) }
    return if (overlaps.isEmpty()) null else Result(alarm, unlimited(alarm, defaultRingMinutes), overlaps)
  }

  private fun hasWebhooks(alarm: Alarm, presets: List<AutomationPreset>) = alarm.activeWebhooks(presets).isNotEmpty()

  private fun unlimited(alarm: Alarm, defaultRingMinutes: Int) = alarm.ringLimitMinutes(defaultRingMinutes) == 0

  /** The spans [alarm] takes up over the coming week, as from-to pairs. */
  internal fun spans(alarm: Alarm, defaultRingMinutes: Int, now: ZonedDateTime, presets: List<AutomationPreset>): List<Pair<ZonedDateTime, ZonedDateTime>> {
    val before = alarm.activeWebhooks(presets).mapNotNull { it.leadMinutes?.toLong() }.maxOrNull() ?: 0L
    val ringFor = alarm.ringLimitMinutes(defaultRingMinutes).toLong().takeIf { it > 0 } ?: UNLIMITED_MINUTES
    val until = now.plus(AHEAD)
    val result = mutableListOf<Pair<ZonedDateTime, ZonedDateTime>>()
    // From a moment before now, so a span under way counts too.
    var from = now.minusMinutes(ringFor)
    repeat(16) {
      val ring = NextAlarmCalculator.next(alarm, from) ?: return result
      if (ring.isAfter(until)) return result
      result += ring.minusMinutes(before) to ring.plusMinutes(ringFor)
      from = ring
    }
    return result
  }
}
