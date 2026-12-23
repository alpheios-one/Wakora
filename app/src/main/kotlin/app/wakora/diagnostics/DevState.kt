package app.wakora.diagnostics

import app.wakora.alarm.NextAlarmCalculator
import app.wakora.data.Alarm
import app.wakora.data.AppSettings
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the development interface ([DevProvider]) shows: the alarms and settings exactly as stored,
 * so as on the screen, with when each alarm rings next. Whole objects, never picked field by field:
 * a field added to [Alarm] or [AppSettings] is part of it without further ado (checked by
 * DevStateTest). Left out are only the certificates trusted on this phone; their number is given.
 */
@Serializable
data class DevState(
  val appVersion: String,
  /** When this was read (ISO, local time zone). */
  val now: String,
  val alarms: List<DevAlarm>,
  val nextId: Int,
  val settings: AppSettings,
  val trustedDevices: Int,
)

/** One alarm as stored, with its next ring (ISO, local time zone; null: does not ring). */
@Serializable
data class DevAlarm(val alarm: Alarm, val nextRing: String?)

object DevStates {
  val json = Json {
    prettyPrint = true
    encodeDefaults = true
    ignoreUnknownKeys = true
    explicitNulls = true
  }

  fun of(appVersion: String, alarms: List<Alarm>, nextId: Int, settings: AppSettings, now: ZonedDateTime): DevState =
    DevState(
      appVersion = appVersion,
      now = now.toOffsetDateTime().toString(),
      alarms = alarms.map { DevAlarm(it, NextAlarmCalculator.next(it, now)?.toOffsetDateTime()?.toString()) },
      nextId = nextId,
      settings = settings.copy(trustedDevices = emptyMap()),
      trustedDevices = settings.trustedDevices.size,
    )

  fun encode(state: DevState): String = json.encodeToString(DevState.serializer(), state)

  /** An alarm written through the interface: the same JSON as in [DevState] (the inner `alarm`). */
  fun decodeAlarm(text: String): Alarm = json.decodeFromString(Alarm.serializer(), text)

  /**
   * Settings written through the interface replace the stored ones, all of them, as saved from the
   * screen; the certificates trusted on this phone stay as they are.
   */
  fun decodeSettings(text: String, current: AppSettings): AppSettings =
    json.decodeFromString(AppSettings.serializer(), text).copy(trustedDevices = current.trustedDevices)
}
