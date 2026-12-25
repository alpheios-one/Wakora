package app.wakora.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * One change to what a backup holds: the app version that made it, when, and what it was. If files
 * written before it must be rewritten to be read correctly (a field renamed or moved, a meaning
 * changed), [migrate] does that on the raw file; a field that is only added needs no step, it reads
 * as its default from older files.
 */
class BackupChange(
  val version: String,
  /** ISO date of the change. */
  val date: String,
  val note: String,
  val migrate: ((JsonObject) -> JsonObject)? = null,
)

/**
 * The history of what a backup holds, oldest first. Add an entry for every change to [Alarm],
 * [AppSettings] or [Backup] that ends up in the file; never change or remove an entry once released,
 * because files made with any of these versions are still around. An entry with [BackupChange.migrate]
 * also raises [Backups.FORMAT], so older apps can tell that a file needs more than they know.
 *
 * The same steps bring the alarms and settings stored on the phone up to date after an update
 * ([StoredDataUpgrade]). A step must therefore leave data that is already current unchanged (rename a
 * field only where the old name is still there), since stores of unknown age get every step.
 */
object BackupChanges {
  val all: List<BackupChange> = listOf(
    BackupChange("0.4.5", "2026-12-21", "Backups introduced (format 1): alarms, settings, radio stations, webhook services."),
    BackupChange("0.4.8", "2026-12-22", "Webhooks can carry a name (automation.label); empty in older files."),
    BackupChange("0.4.10", "2026-12-22", "Setting castSuccessMinutes (when a lost cast device ends the alarm quietly); 30 in older files."),
    BackupChange("0.4.18", "2026-12-23", "Settings autoBackup (a daily backup kept in the app; on in older files) and backupKeepDays (7 in older files)."),
    BackupChange("0.4.20", "2026-12-23", "Setting confirmExit (the back key asks before closing the app); on in older files."),
    BackupChange("0.4.23", "2026-12-23", "Setting castClockVideo (flip clock video on cast devices while the phone charges); off in older files."),
    BackupChange("0.4.24", "2026-12-25", "Alarms can be pinned to the top of the alarm page (alarm.pinned); not pinned in older files."),
    BackupChange(
      "0.4.24", "2026-12-25",
      "Setting snoozeMinutes (10 in older files); alarms follow it unless they have an own value. Alarms with the former fixed value of 10 follow it from now on.",
      ::snoozeFollowsTheSetting,
    ),
  )

  /** Until 0.4.23 every alarm held its snooze minutes, 10 unless changed: those become "default". */
  private fun snoozeFollowsTheSetting(file: JsonObject): JsonObject {
    val alarms = file["alarms"] as? JsonArray ?: return file
    return JsonObject(file + ("alarms" to JsonArray(alarms.map { alarm ->
      if (alarm is JsonObject && (alarm["snoozeMinutes"] as? JsonPrimitive)?.intOrNull == Alarm.DEFAULT_SNOOZE_MINUTES) JsonObject(alarm - "snoozeMinutes") else alarm
    })))
  }

  /** The changes after [from] up to and including [to] (empty [to]: no upper end), oldest first. */
  fun between(from: String, to: String, changes: List<BackupChange> = all): List<BackupChange> =
    changes
      .filter { Changelog.compareVersions(it.version, from.ifBlank { "0" }) > 0 }
      .filter { to.isBlank() || Changelog.compareVersions(it.version, to) <= 0 }
      .sortedWith { a, b -> Changelog.compareVersions(a.version, b.version) }

  /** [file] with every rewrite of [changes] applied, oldest first. */
  fun migrate(file: JsonObject, changes: List<BackupChange>): JsonObject =
    changes.fold(file) { current, change -> change.migrate?.invoke(current) ?: current }
}
