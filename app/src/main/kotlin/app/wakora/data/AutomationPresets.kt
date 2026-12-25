package app.wakora.data

import kotlinx.serialization.Serializable

/**
 * Webhooks set up once in the settings under a name, used by any number of alarms ([Alarm.presetIds]).
 * Alarms refer to it instead of holding a copy: a change here applies to all of them at once.
 */
@Serializable
data class AutomationPreset(val id: String, val name: String, val automations: List<Automation> = emptyList())

/** Minutes before the ring at which this webhook fires, or null if it does not fire before the ring. */
val Automation.leadMinutes: Int?
  get() = if (AutomationTrigger.BEFORE_RING in triggers) offsetMinutes.coerceIn(0, Automation.MAX_OFFSET_MINUTES) else null

/**
 * One webhook to fire for an alarm, its own or from a preset. [key] names it within the alarm by its
 * [Automation.id], so it keeps its name when others are removed, or when it moves between the alarm
 * and a preset. [keys] also holds the keys of those that do the same and are left out for it: what was
 * sent under any of them is not sent again.
 */
data class AutomationStep(val key: String, val automation: Automation, val keys: Set<String> = setOf(key)) {
  val leadMinutes: Int? get() = automation.leadMinutes
}

private fun Automation.active() = enabled && type == AutomationType.WEBHOOK

private fun Alarm.chosen(presets: List<AutomationPreset>): List<AutomationPreset> =
  presetIds.distinct().mapNotNull { id -> presets.firstOrNull { it.id == id } }

/** Every webhook that is on for this alarm, its own and those of its presets; to fire them, use [steps]. */
fun Alarm.activeWebhooks(presets: List<AutomationPreset>): List<Automation> =
  (automations + chosen(presets).flatMap { it.automations }).filter { it.active() }

/**
 * The webhooks to fire for this alarm: its own first, then those of its presets in [settings]. One of
 * a preset that makes the same call at the same moments as another before it is left out, so an alarm
 * that still holds the webhooks of its preset as its own fires each only once.
 */
fun Alarm.steps(settings: AppSettings): List<AutomationStep> {
  val services = settings.webhookServices
  val result = withAutomationIds().automations.filter { it.active() }.map { AutomationStep(it.id, it) }.toMutableList()
  chosen(settings.automationPresets).forEach { stored ->
    val preset = stored.withAutomationIds()
    preset.automations.filter { it.active() }.forEach { automation ->
      val same = result.indexOfFirst { it.automation.sameCallAs(automation, services) }
      // The same id with another content: a copy was changed since, e.g. in the alarm it came from.
      val key = if (result.withIndex().any { (i, step) -> i != same && automation.id in step.keys }) preset.keyOf(automation) else automation.id
      if (same < 0) result += AutomationStep(key, automation) else result[same] = result[same].let { it.copy(keys = it.keys + key) }
    }
  }
  return result
}

/** Whether both make the same call at the same moments, whatever their names and what they hold unused. */
private fun Automation.sameCallAs(other: Automation, services: List<WebhookService>): Boolean {
  val method = effectiveMethod(services).uppercase()
  return targetUrl(services) == other.targetUrl(services) && method == other.effectiveMethod(services).uppercase() &&
    triggers == other.triggers && leadMinutes == other.leadMinutes &&
    // GET sends no body; a blank one stands for the default.
    (method == "GET" || body.ifBlank { "" } == other.body.ifBlank { "" })
}

private fun AutomationPreset.keyOf(automation: Automation) = "$id.${automation.id}"

/**
 * This alarm with an id for each webhook. Those without one (data of 0.4.23 and older, or written
 * without) get one from their position, always the same, so what was sent or is waiting is recognized.
 */
fun Alarm.withAutomationIds(): Alarm = automations.withIds("$id").let { if (it === automations) this else copy(automations = it) }

/** As [Alarm.withAutomationIds], for the webhooks of a preset. */
fun AutomationPreset.withAutomationIds(): AutomationPreset = automations.withIds(id).let { if (it === automations) this else copy(automations = it) }

private fun List<Automation>.withIds(owner: String): List<Automation> {
  if (all { it.id.isNotBlank() } && distinctBy { it.id }.size == size) return this
  val used = mapNotNull { a -> a.id.takeIf { it.isNotBlank() } }.toMutableSet()
  val seen = mutableSetOf<String>()
  return mapIndexed { index, a ->
    if (a.id.isNotBlank() && seen.add(a.id)) return@mapIndexed a
    val id = generateSequence("$owner.$index") { "$it+" }.first { it !in used }
    used += id
    a.copy(id = id)
  }
}

object AutomationPresets {

  /**
   * [alarm] with the webhooks of [preset] as its own instead of the reference, so nothing falls away
   * without the preset. One the alarm already holds itself is not added again.
   */
  fun dissolve(alarm: Alarm, preset: AutomationPreset, services: List<WebhookService>): Alarm {
    if (preset.id !in alarm.presetIds) return alarm
    val own = alarm.withAutomationIds().automations.toMutableList()
    val source = preset.withAutomationIds()
    source.automations.forEach { a ->
      // One of its own that is switched off does not stand in for an active one of the preset.
      if (own.any { (it.enabled || !a.enabled) && it.sameCallAs(a, services) }) return@forEach
      own += if (own.any { it.id == a.id }) a.copy(id = source.keyOf(a)) else a
    }
    return alarm.copy(presetIds = alarm.presetIds - preset.id, automations = own)
  }

  /**
   * [alarm] for settings that hold only [available]: presets missing there become its own webhooks, as
   * [known] describes them (e.g. alarms restored from a backup without its settings).
   */
  fun dissolveMissing(alarm: Alarm, available: List<AutomationPreset>, known: List<AutomationPreset>, services: List<WebhookService>): Alarm =
    known.filter { preset -> available.none { it.id == preset.id } }.fold(alarm) { a, preset -> dissolve(a, preset, services) }

  /** What of [presets] the planning of alarms depends on; names, addresses and texts do not matter for it. */
  fun planned(presets: List<AutomationPreset>): List<Any> =
    presets.map { p -> p.id to p.automations.map { Triple(it.enabled, it.triggers, it.offsetMinutes) } }
}
