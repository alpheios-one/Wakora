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
    BackupChange("0.4.24", "2026-12-25", "Alarms can be pinned to a page of their own (alarm.pinned); not pinned in older files."),
    BackupChange("0.4.24", "2026-12-25", "Automation presets (settings.automationPresets, alarm.presetIds); none in older files."),
    BackupChange("0.4.24", "2026-12-25", "Webhooks carry an id (automation.id); given by their position in older files."),
    BackupChange(
      "0.4.24", "2026-12-25",
      "Setting snoozeMinutes (10 in older files); alarms follow it unless they have an own value. Alarms with the former fixed value of 10 follow it from now on. " +
        "Webhook services hold the HTTP method (webhookService.method); they take over the one all their webhooks share.",
      { file -> servicesTakeTheMethodOfTheirWebhooks(snoozeFollowsTheSetting(file)) },
    ),
    BackupChange("0.4.25", "2026-12-25", "Gentle Wake has a sound of its own (settings.gentleWakeSound, alarm.gentleWakeSound); the sound of the alarm in older files."),
    BackupChange("0.4.25", "2026-12-25", "alarm.phoneDuringCast can be NORMAL (the phone rings along at its normal volume); older apps read it as SILENT."),
    BackupChange("0.4.31", "2026-12-27", "settings.lastAlarmMinutes is gone: a new alarm starts at the current time; older files with it are read without it."),
    BackupChange("0.4.34", "2026-12-29", "settings.snoozeMinutes and alarm.snoozeMinutes can be 0 (no snooze); older apps read it as 1 minute."),
  )

  /**
   * Until 0.4.23 every alarm held its snooze minutes, 10 unless changed: those become "default". Once
   * the settings hold the default this was done, and 10 is a value the user chose.
   */
  private fun snoozeFollowsTheSetting(file: JsonObject): JsonObject {
    val settings = file["settings"] as? JsonObject
    if (settings != null && "snoozeMinutes" in settings) return file
    val done = if (settings == null) file else JsonObject(file + ("settings" to JsonObject(settings + ("snoozeMinutes" to JsonPrimitive(Alarm.DEFAULT_SNOOZE_MINUTES)))))
    val alarms = file["alarms"] as? JsonArray ?: return done
    return JsonObject(done + ("alarms" to JsonArray(alarms.map { alarm ->
      if (alarm is JsonObject && (alarm["snoozeMinutes"] as? JsonPrimitive)?.intOrNull == Alarm.DEFAULT_SNOOZE_MINUTES) JsonObject(alarm - "snoozeMinutes") else alarm
    })))
  }

  /** Until 0.4.23 only webhooks had a method: a service takes it over where all its webhooks agree. */
  private fun servicesTakeTheMethodOfTheirWebhooks(file: JsonObject): JsonObject {
    val settings = file["settings"] as? JsonObject ?: return file
    val services = settings["webhookServices"] as? JsonArray ?: return file
    val webhooks = (file["alarms"] as? JsonArray).orEmpty()
      .flatMap { ((it as? JsonObject)?.get("automations") as? JsonArray).orEmpty() }.filterIsInstance<JsonObject>()
    val updated = services.map { service ->
      if (service !is JsonObject || "method" in service) return@map service
      val methods = webhooks.filter { it["serviceId"] is JsonPrimitive && it["serviceId"] == service["id"] }.map { it["method"] ?: JsonPrimitive("POST") }.distinct()
      methods.singleOrNull()?.let { JsonObject(service + ("method" to it)) } ?: service
    }
    return JsonObject(file + ("settings" to JsonObject(settings + ("webhookServices" to JsonArray(updated)))))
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
