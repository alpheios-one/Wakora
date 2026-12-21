package app.wakora.data

import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Everything needed to set Wakora up again elsewhere: alarms, settings, radio stations and webhook
 * services. Left out are what only concerns this phone: the certificates trusted here, and the
 * snooze or early dismiss of a ring under way. Sound files added by the user stay references.
 */
@Serializable
data class Backup(
  /** Layout of the file; newer files are read as far as possible. */
  val format: Int = Backups.FORMAT,
  /** When it was made (ISO instant). */
  val createdAt: String = "",
  val appVersion: String = "",
  val alarms: List<Alarm> = emptyList(),
  val nextId: Int = 1,
  val settings: AppSettings = AppSettings(),
)

object Backups {
  const val FORMAT = 1

  private val json = Json {
    prettyPrint = true
    ignoreUnknownKeys = true
    encodeDefaults = true
    coerceInputValues = true
  }

  fun create(alarms: List<Alarm>, nextId: Int, settings: AppSettings, appVersion: String, now: Instant = Instant.now()): Backup =
    Backup(
      createdAt = now.toString(),
      appVersion = appVersion,
      alarms = alarms.map { it.copy(snoozedUntil = null, skippedRingAt = null) },
      nextId = nextId,
      settings = settings.copy(trustedDevices = emptyMap(), lastSeenVersion = null),
    )

  fun encode(backup: Backup): String = json.encodeToString(Backup.serializer(), backup)

  /** The backup in [text], or null if it is not one (or cannot be read at all). */
  fun decode(text: String): Backup? = runCatching { json.decodeFromString(Backup.serializer(), text) }.getOrNull()
    ?.takeIf { it.format >= 1 && it.createdAt.isNotEmpty() }

  /**
   * The settings after restoring [backup] on a phone whose settings are [current]: everything from
   * the backup, except what only concerns this phone: the trusted certificates and the version whose
   * news were shown last.
   */
  fun restoredSettings(backup: Backup, current: AppSettings): AppSettings =
    backup.settings.copy(trustedDevices = current.trustedDevices, lastSeenVersion = current.lastSeenVersion)

  /** An id for the next new alarm that no restored alarm uses. */
  fun nextId(backup: Backup): Int = maxOf(backup.nextId, (backup.alarms.maxOfOrNull { it.id } ?: 0) + 1)
}
