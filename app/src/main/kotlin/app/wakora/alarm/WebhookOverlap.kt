package app.wakora.alarm

import app.wakora.data.Alarm
import app.wakora.data.AppSettings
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

  /** [fromSettings]: a change of the settings brought them together, so neither alarm was set last. */
  data class Result(val alarm: Alarm, val unlimited: Boolean, val overlaps: List<Overlap>, val fromSettings: Boolean = false) {
    /** Without what concerns the alarm [id]; null if nothing is left. */
    fun without(id: Int): Result? =
      copy(overlaps = overlaps.filter { it.other.id != id }).takeIf { alarm.id != id && it.overlaps.isNotEmpty() }
  }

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

  /**
   * The hints to show once the settings changed from [before] to [after] (the ring duration or a
   * preset may move the webhooks of many alarms at once): of those [shown] what still applies, then
   * the overlaps that are new. Those there before and not shown were closed by the user and stay so.
   */
  fun afterSettings(alarms: List<Alarm>, shown: List<Result>, before: AppSettings, after: AppSettings, now: ZonedDateTime): List<Result> {
    fun all(settings: AppSettings) = alarms.mapNotNull { check(it, alarms, settings.ringMinutes, now, settings.automationPresets) }
    fun pairs(results: List<Result>) = results.flatMap { r -> r.overlaps.map { setOf(r.alarm.id, it.other.id) } }.toSet()
    val current = all(after)
    val open = (pairs(current) intersect (pairs(shown) + (pairs(current) - pairs(all(before))))).toMutableSet()
    fun take(result: Result, fromSettings: Boolean): Result? =
      result.copy(overlaps = result.overlaps.filter { open.remove(setOf(result.alarm.id, it.other.id)) }, fromSettings = fromSettings).takeIf { it.overlaps.isNotEmpty() }
    val kept = shown.mapNotNull { r ->
      val others = r.overlaps.map { it.other.id }
      current.firstOrNull { it.alarm.id == r.alarm.id }?.let { c -> take(c.copy(overlaps = c.overlaps.filter { it.other.id in others }), r.fromSettings) }
    }
    return kept + current.mapNotNull { take(it, fromSettings = true) }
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
