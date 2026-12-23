package app.wakora.diagnostics

import android.util.Log
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * What happened around ringing, kept on the phone for [KEEP_DAYS] days: alarms ringing, snoozed and
 * ended, the cast device playing or failing and why, fallback sounds, webhooks and the early-dismiss
 * window. Android's own log keeps only minutes on many phones; this one answers "what happened this
 * morning" a week later. Read through [DevProvider]; never part of a backup, never sent anywhere.
 *
 * Every entry also goes to Android's log, so [i] and [w] replace `Log.i` and `Log.w` where an event
 * is worth keeping. One line per entry: ISO instant, level, tag, message.
 */
object EventLog {
  const val KEEP_DAYS = 7L
  /** Upper bound of the file; beyond it the oldest half goes, whatever its age. */
  const val MAX_BYTES = 1_000_000L
  private const val FILE = "events.log"

  @Volatile private var file: File? = null
  private val lock = Any()

  /** Where the log lives; set once at app start. Without it entries only go to Android's log. */
  fun init(dir: File, now: Instant = Instant.now()) {
    dir.mkdirs()
    file = File(dir, FILE)
    synchronized(lock) { prune(now) }
  }

  fun i(tag: String, message: String) {
    Log.i(tag, message)
    append("I", tag, message)
  }

  fun w(tag: String, message: String, error: Throwable? = null) {
    if (error != null) Log.w(tag, message, error) else Log.w(tag, message)
    append("W", tag, if (error != null) "$message: ${error.javaClass.simpleName}: ${error.message}" else message)
  }

  /** The entries of the last [days] days, oldest first. */
  fun read(days: Long = KEEP_DAYS, now: Instant = Instant.now()): List<String> = synchronized(lock) {
    val f = file ?: return emptyList()
    if (!f.exists()) return emptyList()
    val since = now.minus(days, ChronoUnit.DAYS)
    f.readLines().filter { line -> timeOf(line)?.let { !it.isBefore(since) } ?: false }
  }

  internal fun append(level: String, tag: String, message: String, now: Instant = Instant.now()) {
    val f = file ?: return
    val line = "$now\t$level\t$tag\t${message.replace('\n', ' ')}\n"
    try {
      synchronized(lock) {
        f.appendText(line)
        if (f.length() > MAX_BYTES) prune(now)
      }
    } catch (e: Exception) {
      // The log must never get in the way of an alarm.
      Log.w("EventLog", "Cannot write the event log", e)
    }
  }

  /** Drops entries older than [KEEP_DAYS] days and, if still too large, the oldest half. */
  private fun prune(now: Instant) {
    val f = file ?: return
    if (!f.exists()) return
    try {
      val since = now.minus(KEEP_DAYS, ChronoUnit.DAYS)
      var lines = f.readLines().filter { line -> timeOf(line)?.let { !it.isBefore(since) } ?: false }
      if (lines.sumOf { it.length + 1L } > MAX_BYTES) lines = lines.drop(lines.size / 2)
      val temp = File(f.parentFile, "$FILE.tmp")
      temp.writeText(if (lines.isEmpty()) "" else lines.joinToString("\n", postfix = "\n"))
      if (!temp.renameTo(f)) {
        f.delete()
        temp.renameTo(f)
      }
    } catch (e: Exception) {
      Log.w("EventLog", "Cannot prune the event log", e)
    }
  }

  private fun timeOf(line: String): Instant? = runCatching { Instant.parse(line.substringBefore('\t')) }.getOrNull()

  /** For tests: forget the file. */
  internal fun reset() {
    file = null
  }
}
