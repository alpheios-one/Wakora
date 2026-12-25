package app.wakora.data

import android.util.Log
import java.io.File
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Brings the alarms and settings stored on this phone up to the running app version after an update,
 * with the same [BackupChanges] steps that bring an older backup up to date: the stores hold the same
 * parts as a backup (alarms, next id, settings), so they are put together in a backup's layout, the
 * steps since the version that last wrote them are applied, and the parts are written back.
 *
 * The version that last wrote the stores is kept in [VERSION_FILE] next to them. Without it the data
 * comes from a version before this upgrade existed, and every step is applied; the steps are written to
 * leave data that is already current unchanged, so that is safe.
 */
object StoredDataUpgrade {
  private const val TAG = "StoredDataUpgrade"
  const val VERSION_FILE = "data-version"
  private const val ALARMS_FILE = "alarms.json"
  private const val SETTINGS_FILE = "settings.json"

  /**
   * Upgrades the stores in [storeDir] to [appVersion]. Must run before any store is opened. On failure
   * nothing is marked as done, so the next start tries again.
   */
  fun run(storeDir: File, appVersion: String) {
    try {
      upgrade(storeDir, appVersion)
    } catch (e: Exception) {
      Log.w(TAG, "Upgrading stored data failed", e)
    }
  }

  /** As [run], but lets failures through; for tests. */
  internal fun upgrade(storeDir: File, appVersion: String, changes: List<BackupChange> = BackupChanges.all) {
    if (appVersion.isBlank()) return
    val versionFile = File(storeDir, VERSION_FILE)
    val stored = if (versionFile.exists()) versionFile.readText().trim() else ""
    if (stored == appVersion) return
    // Data written by a newer version (a downgrade) is left as it is.
    if (stored.isNotEmpty() && Changelog.compareVersions(stored, appVersion) > 0) return

    val steps = BackupChanges.between(stored, appVersion, changes).filter { it.migrate != null }
    if (steps.isNotEmpty()) {
      val alarmsFile = File(storeDir, ALARMS_FILE)
      val settingsFile = File(storeDir, SETTINGS_FILE)
      val alarms = read(alarmsFile)
      val settings = read(settingsFile)
      if (alarms != null || settings != null) {
        val (newAlarms, newSettings) = apply(alarms, settings, steps)
        // The settings first: they tell a step what it already did, should writing the alarms fail.
        if (settings != null && newSettings != null && newSettings != settings) write(settingsFile, newSettings)
        if (alarms != null && newAlarms != null && newAlarms != alarms) write(alarmsFile, newAlarms)
      }
    }
    storeDir.mkdirs()
    write(versionFile, appVersion)
  }

  /**
   * The stores [alarms] (an `AlarmStore`) and [settings] (`AppSettings`) after [steps], each null if it
   * is not stored. Done in a backup's layout, the one the steps are written for.
   */
  internal fun apply(alarms: JsonObject?, settings: JsonObject?, steps: List<BackupChange>): Pair<JsonObject?, JsonObject?> {
    val asBackup = buildJsonObject {
      alarms?.forEach { (key, value) -> put(key, value) }
      settings?.let { put("settings", it) }
    }
    val migrated = BackupChanges.migrate(asBackup, steps)
    val newAlarms = alarms?.let { JsonObject(migrated.filterKeys { it != "settings" }) }
    val newSettings = settings?.let { migrated["settings"] as? JsonObject ?: it }
    return newAlarms to newSettings
  }

  private fun read(file: File): JsonObject? =
    if (!file.exists()) null else runCatching { storeJson.parseToJsonElement(file.readText()).jsonObject }.getOrNull()

  private fun write(file: File, value: JsonObject) = write(file, value.toString())

  /** Writes through a temporary file, so a store is never left half written. */
  private fun write(file: File, text: String) {
    val temp = File(file.parentFile, "${file.name}.tmp")
    temp.writeText(text)
    if (!temp.renameTo(file)) {
      file.delete()
      check(temp.renameTo(file)) { "Cannot replace ${file.name}" }
    }
  }
}
