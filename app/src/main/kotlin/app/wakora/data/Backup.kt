package app.wakora.data

import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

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

/**
 * A backup as read from a file: brought up to this app's version by [BackupChanges], with what that took.
 * [madeWith] is the app version that wrote it (empty if unknown), [changes] what is new since then.
 */
class ReadBackup(val backup: Backup, val madeWith: String, val changes: List<BackupChange>, val newer: Boolean)

object Backups {
  /** Raised with every [BackupChange] that rewrites older files. */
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
  fun decode(text: String): Backup? = read(text, appVersion = "")?.backup

  /**
   * Reads the backup in [text] for this app, version [appVersion] (empty: no upper end): finds the
   * version it was made with, applies the changes since then, then reads it. Null if it is not a backup.
   */
  fun read(text: String, appVersion: String): ReadBackup? {
    val file = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
    val madeWith = runCatching { file["appVersion"]?.jsonPrimitive?.contentOrNull }.getOrNull().orEmpty()
    val format = runCatching { file["format"]?.jsonPrimitive?.intOrNull }.getOrNull() ?: 1
    val changes = BackupChanges.between(madeWith, appVersion)
    val backup = runCatching { json.decodeFromJsonElement(Backup.serializer(), BackupChanges.migrate(file, changes)) }.getOrNull()
      ?.takeIf { it.format >= 1 && it.createdAt.isNotEmpty() } ?: return null
    val newer = format > FORMAT || (madeWith.isNotBlank() && appVersion.isNotBlank() && Changelog.compareVersions(madeWith, appVersion) > 0)
    return ReadBackup(backup, madeWith, changes, newer)
  }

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
