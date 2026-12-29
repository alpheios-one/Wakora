package app.wakora.data

import java.time.LocalDate
import kotlinx.serialization.Serializable

/**
 * When an automation fires: before the ring (with its lead time), on snooze, on dismiss, or when
 * the alarm is ended early, between its first webhook before the ring and the ring itself, or when
 * it falls silent unanswered. Stored by name: keep the names.
 */
@Serializable
enum class AutomationTrigger {
  BEFORE_RING, SNOOZE, DISMISS, EARLY_DISMISS,
  /** The alarm fell silent unanswered after its ring duration ([Alarm.ringMinutes]). */
  MISSED,
}

/** What the phone does while the alarm plays on a cast device. */
@Serializable
enum class PhoneDuringCast { SILENT, QUIET, NORMAL }

/** Wake-up challenge that must be solved before an alarm can be dismissed. */
@Serializable
enum class Challenge { NONE, SHAKE, MATH, PATTERN, MATCH }

/**
 * What an automation does when it fires. GEMINI is retired: it is only kept so that older data can
 * still be read, and such automations are removed when the app starts.
 */
@Serializable
enum class AutomationType { WEBHOOK, GEMINI }

/**
 * An action that fires a fixed number of minutes before the alarm rings
 * (0 = exactly at ring time).
 */
@Serializable
data class Automation(
  val type: AutomationType,
  /** Names it within its alarm or preset, whatever its place there; see [withAutomationIds]. */
  val id: String = "",
  val enabled: Boolean = true,
  /** A name the user gave it, to tell several apart; empty shows "Webhook". */
  val label: String = "",
  /** When it fires; one webhook may fire on several of these. Never empty. */
  val triggers: Set<AutomationTrigger> = setOf(AutomationTrigger.BEFORE_RING),
  /** Minutes before the alarm, 0..[MAX_OFFSET_MINUTES]. */
  val offsetMinutes: Int = 0,
  /** Webhook target; ignored for other types, and while [serviceId] names a service. */
  val url: String = "",
  /**
   * A webhook service from the settings ([AppSettings.webhookServices]): the call goes to its base
   * address followed by [event]. Null uses [url] as it is.
   */
  val serviceId: String? = null,
  /** With a [serviceId]: what to trigger there, as typed (encoded when called). */
  val event: String = "",
  /** HTTP method for webhooks, e.g. POST or GET; a service may set it for all its webhooks, see [effectiveMethod]. */
  val method: String = "POST",
  /** Optional request body for webhooks; empty sends the default JSON payload. */
  val body: String = "",
) {
  companion object {
    const val MAX_OFFSET_MINUTES = 30
  }
}

@Serializable
data class Alarm(
  val id: Int,
  val hour: Int,
  val minute: Int,
  val enabled: Boolean = true,
  /** ISO day numbers (1 = Monday .. 7 = Sunday). Empty means a one-time alarm. */
  val days: Set<Int> = emptySet(),
  /**
   * Calendar date (ISO, e.g. 2026-12-24) on which a one-time alarm rings; null rings at the next
   * occurrence of its time. A date takes precedence over [days], which the app keeps empty then.
   */
  val date: String? = null,
  val label: String = "",
  /** Sound URI (system tone, imported file or built-in); null uses the default from the settings. */
  val ringtoneUri: String? = null,
  val vibrate: Boolean = true,
  /** Plays a quiet, slowly rising sound [GENTLE_WAKE_MINUTES] before the alarm. */
  val gentleWake: Boolean = false,
  /** Sound of Gentle Wake; null follows [AppSettings.gentleWakeSound]. See [gentleWakeSounds]. */
  val gentleWakeSound: String? = null,
  val challenge: Challenge = Challenge.NONE,
  /** Minutes a snooze lasts (1..[MAX_SNOOZE_MINUTES]), 0 = no snooze; null follows [AppSettings.snoozeMinutes]. */
  val snoozeMinutes: Int? = null,
  /**
   * How long the alarm rings when nobody reacts: null follows [AppSettings.ringMinutes], 0 rings
   * without a limit, otherwise minutes (1..[MAX_RING_MINUTES]).
   */
  val ringMinutes: Int? = null,
  val automations: List<Automation> = emptyList(),
  /** Presets from the settings ([AppSettings.automationPresets]) whose webhooks this alarm fires too; see [steps]. */
  val presetIds: List<String> = emptyList(),
  /** Cast device the alarm plays on (its Cast device id); null plays on the phone. */
  val castDeviceId: String? = null,
  /** Name of [castDeviceId] as last seen, to show it while the device is not around. */
  val castDeviceName: String = "",
  /** Volume on the cast device, 0..100. */
  val castVolume: Int = 60,
  val phoneDuringCast: PhoneDuringCast = PhoneDuringCast.SILENT,
  /** While snoozed: wall-clock millis of the next ring, otherwise null. */
  val snoozedUntil: Long? = null,
  /** Wall-clock millis of a ring that was dismissed early and must not ring after all; see [app.wakora.alarm.EarlyDismiss]. */
  val skippedRingAt: Long? = null,
  /** Shown on the page of the pinned alarms, left of the alarm page, instead of on that. */
  val pinned: Boolean = false,
) {
  init {
    require(hour in 0..23) { "hour out of range: $hour" }
    require(minute in 0..59) { "minute out of range: $minute" }
    require(days.all { it in 1..7 }) { "invalid day in $days" }
  }

  /** [date] as a calendar date, or null if there is none (or it cannot be read). */
  val localDate: LocalDate? get() = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

  val isRepeating: Boolean get() = days.isNotEmpty() && localDate == null

  /**
   * A copy with all settings and webhooks, switched off so that it does not ring (and fire its
   * webhooks) together with this alarm. A pending snooze, an early dismiss and the pin stay with this alarm.
   * Its id, and those of its webhooks, are assigned when the copy is stored.
   */
  fun duplicate(): Alarm =
    copy(enabled = false, snoozedUntil = null, skippedRingAt = null, pinned = false, automations = automations.map { it.copy(id = "") })

  /** Minutes this alarm rings when nobody reacts, with [defaultMinutes] from the settings; 0 = without a limit. */
  fun ringLimitMinutes(defaultMinutes: Int): Int = (ringMinutes ?: defaultMinutes).coerceIn(0, MAX_RING_MINUTES)

  /** Minutes a snooze of this alarm lasts, with [defaultMinutes] from the settings; 0 = it cannot be snoozed. */
  fun snoozeFor(defaultMinutes: Int): Int = (snoozeMinutes ?: defaultMinutes).coerceIn(0, MAX_SNOOZE_MINUTES)

  companion object {
    const val GENTLE_WAKE_MINUTES = 30
    /** Longest ring duration that can be set; 0 (without a limit) is the default. */
    const val MAX_RING_MINUTES = 120
    const val DEFAULT_SNOOZE_MINUTES = 10
    /** Longest snooze that can be set. */
    const val MAX_SNOOZE_MINUTES = 30
  }
}

@Serializable
data class AlarmStore(
  val alarms: List<Alarm> = emptyList(),
  val nextId: Int = 1,
)

/** The sounds chosen for the ring of this alarm, in the order they are tried: its own, then the default. */
fun Alarm.ringSounds(settings: AppSettings): List<String> = listOfNotNull(ringtoneUri, settings.defaultSound)

/**
 * The sounds chosen for Gentle Wake, in the order they are tried: the alarm's own, the one from the
 * settings, then those of the ring. Without a choice it sounds like the alarm.
 */
fun Alarm.gentleWakeSounds(settings: AppSettings): List<String> = listOfNotNull(gentleWakeSound, settings.gentleWakeSound) + ringSounds(settings)
