package app.wakora.data

import kotlinx.serialization.Serializable

/**
 * Webhooks set up once in the settings under a name, used by any number of alarms ([Alarm.presetIds]).
 * Alarms refer to it instead of holding a copy: a change here applies to all of them at once.
 */
@Serializable
data class AutomationPreset(val id: String, val name: String, val automations: List<Automation> = emptyList())

/**
 * One webhook that is on for an alarm, its own or from a preset. [key] names it within the alarm: the
 * position for an own one, preset and position otherwise, so own ones keep theirs when a preset changes.
 */
data class AutomationStep(val key: String, val automation: Automation) {
  /** Minutes before the ring at which it fires, or null if it does not fire before the ring. */
  val leadMinutes: Int?
    get() = if (AutomationTrigger.BEFORE_RING in automation.triggers) automation.offsetMinutes.coerceIn(0, Automation.MAX_OFFSET_MINUTES) else null
}

/**
 * Every webhook that is on for this alarm: its own first, then those of its presets among [presets].
 * One that does the same as another before it (whatever its name) is left out, so an alarm that
 * still holds the webhooks of its preset as its own fires each only once.
 */
fun Alarm.steps(presets: List<AutomationPreset>): List<AutomationStep> {
  val own = automations.mapIndexed { index, it -> AutomationStep("$index", it) }
  val fromPresets = presetIds.distinct().mapNotNull { id -> presets.firstOrNull { it.id == id } }
    .flatMap { preset -> preset.automations.mapIndexed { index, it -> AutomationStep("${preset.id}.$index", it) } }
  fun List<AutomationStep>.active() = filter { it.automation.enabled && it.automation.type == AutomationType.WEBHOOK }
  val result = own.active().toMutableList()
  fromPresets.active().forEach { step -> if (result.none { it.automation.copy(label = "") == step.automation.copy(label = "") }) result += step }
  return result
}

object AutomationPresets {

  /** [alarm] with the webhooks of [preset] as its own instead of the reference, so nothing falls away without the preset. */
  fun dissolve(alarm: Alarm, preset: AutomationPreset): Alarm =
    if (preset.id !in alarm.presetIds) alarm
    else alarm.copy(presetIds = alarm.presetIds - preset.id, automations = alarm.automations + preset.automations)

  /**
   * [alarm] for settings that hold only [available]: presets missing there become its own webhooks, as
   * [known] describes them (e.g. alarms restored from a backup without its settings).
   */
  fun dissolveMissing(alarm: Alarm, available: List<AutomationPreset>, known: List<AutomationPreset>): Alarm =
    known.filter { preset -> available.none { it.id == preset.id } }.fold(alarm, ::dissolve)

  /** What of [presets] the planning of alarms depends on; names, addresses and texts do not matter for it. */
  fun planned(presets: List<AutomationPreset>): List<Any> =
    presets.map { p -> p.id to p.automations.map { Triple(it.enabled, it.triggers, it.offsetMinutes) } }
}
