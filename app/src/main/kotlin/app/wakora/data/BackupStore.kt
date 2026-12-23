package app.wakora.data

import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A backup kept in the app: the daily one ([daily]) or one made by hand. A backup made by hand can be
 * kept for good ([pinned]); all others go once the days to keep them are over.
 */
class StoredBackup(val file: File, val daily: Boolean, val createdAt: Instant, val pinned: Boolean = false) {
  val name: String get() = file.name

  /** The day it is deleted, keeping [keepDays] days; null if it is kept for good. */
  fun deletedOn(keepDays: Int, zone: ZoneId = ZoneId.systemDefault()): LocalDate? =
    if (pinned) null else createdAt.atZone(zone).toLocalDate().plusDays(keepDays.coerceAtLeast(1).toLong())
}

/**
 * The backups kept inside the app ([dir]), to share or restore from later. The automatic one is made
 * once a day and replaces any earlier one of the same day. Automatic backups and those made by hand
 * are dropped once they are older than the days the user keeps them, except backups made by hand
 * that the user keeps for good. File names carry kind and time, so the list needs nothing besides
 * the files.
 */
class BackupStore(private val dir: File) {

  /** All backups, newest first. */
  fun list(): List<StoredBackup> =
    (dir.listFiles() ?: emptyArray())
      .mapNotNull { parse(it) }
      .sortedByDescending { it.createdAt }

  /** Keeps [text] as a backup made by hand at [now]. */
  fun saveManual(text: String, now: Instant = Instant.now()): StoredBackup = write("$MANUAL${stamp(now)}.json", text, now, daily = false)

  /**
   * Keeps [text] as the daily backup of the day of [now] (replacing an earlier one of that day), then
   * drops backups older than [keepDays] days.
   */
  fun saveDaily(text: String, keepDays: Int, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): StoredBackup {
    val today = now.atZone(zone).toLocalDate()
    list().filter { it.daily && it.createdAt.atZone(zone).toLocalDate() == today }.forEach { it.file.delete() }
    val saved = write("$DAILY${stamp(now)}.json", text, now, daily = true)
    prune(keepDays, today, zone)
    return saved
  }

  /** Drops backups from before the last [keepDays] days (today counting as one), except those kept for good. */
  fun prune(keepDays: Int, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()) {
    list().filter { b -> b.deletedOn(keepDays, zone)?.let { !it.isAfter(today) } ?: false }.forEach { it.file.delete() }
  }

  /** Keeps the backup made by hand called [name] for good ([keep]), or again only for the days to keep. */
  fun pin(name: String, keep: Boolean): StoredBackup? {
    val b = find(name)?.takeIf { !it.daily } ?: return null
    if (b.pinned == keep) return b
    val target = File(dir, "${if (keep) PINNED else MANUAL}${stamp(b.createdAt)}.json")
    return if (b.file.renameTo(target)) StoredBackup(target, daily = false, b.createdAt, pinned = keep) else null
  }

  /** The backup called [name], if it is one of this store. */
  fun find(name: String): StoredBackup? = list().firstOrNull { it.name == name }

  fun delete(name: String): Boolean = find(name)?.file?.delete() ?: false

  private fun write(name: String, text: String, now: Instant, daily: Boolean): StoredBackup {
    dir.mkdirs()
    val file = File(dir, name)
    val temp = File(dir, "$name.tmp")
    temp.writeText(text)
    if (!temp.renameTo(file)) {
      file.delete()
      check(temp.renameTo(file)) { "Cannot write $name" }
    }
    return StoredBackup(file, daily, now)
  }

  private fun parse(file: File): StoredBackup? {
    val name = file.name
    if (!name.endsWith(".json")) return null
    val prefix = listOf(DAILY, MANUAL, PINNED).firstOrNull { name.startsWith(it) } ?: return null
    val stamp = name.removePrefix(prefix).removeSuffix(".json")
    val at = runCatching { Instant.ofEpochMilli(stamp.toLong()) }.getOrNull() ?: return null
    return StoredBackup(file, daily = prefix == DAILY, at, pinned = prefix == PINNED)
  }

  private fun stamp(at: Instant) = at.toEpochMilli().toString()

  companion object {
    private const val MANUAL = "manual-"
    private const val DAILY = "daily-"
    private const val PINNED = "kept-"
    /** Folder in the app's files; also named in res/xml/file_paths.xml for sharing. */
    const val FOLDER = "backups"
    const val DEFAULT_KEEP_DAYS = 7
    const val MAX_KEEP_DAYS = 90
  }
}
