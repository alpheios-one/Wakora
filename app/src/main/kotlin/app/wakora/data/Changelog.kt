package app.wakora.data

import android.content.Context
import java.time.LocalDate
import java.util.Locale

/** One version in the history shown under Settings > What's new. */
data class ChangelogEntry(val version: String, val date: LocalDate?, val items: List<String>)

/**
 * The version history, kept in distribution/changelog (one file per language, newest entry first) and
 * packed into the app as assets. The release notes for Google Play are written from the same files
 * (tools/whatsnew.py), so the history and what testers read in the store cannot differ.
 */
object Changelog {
  private val HEADING = Regex("""^##\s+(\d+(?:\.\d+)*)\s*(?:\|\s*(\d{4}-\d{2}-\d{2}))?\s*$""")

  /** The entries of a file: "## 0.4.1 | 2026-12-21" followed by one "- " line per change. Other lines are ignored. */
  fun parse(text: String): List<ChangelogEntry> {
    val entries = mutableListOf<ChangelogEntry>()
    var version: String? = null
    var date: LocalDate? = null
    var items = mutableListOf<String>()
    fun close() {
      version?.let { entries += ChangelogEntry(it, date, items) }
    }
    for (line in text.lineSequence()) {
      val heading = HEADING.matchEntire(line.trim())
      if (heading != null) {
        close()
        version = heading.groupValues[1]
        date = heading.groupValues[2].takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        items = mutableListOf()
      } else if (version != null && line.startsWith("- ")) {
        items += line.substring(2).trim()
      }
    }
    close()
    return entries.filter { it.items.isNotEmpty() }
  }

  /** The file for a language: the six the app is translated to, English for any other. */
  fun fileFor(language: String): String = "changelog-" + when (language) {
    "de" -> "de-DE"
    "es" -> "es-ES"
    "fr" -> "fr-FR"
    "it" -> "it-IT"
    "pt" -> "pt-BR"
    else -> "en-US"
  } + ".md"

  /** The history in the language of [locale]; empty if the file cannot be read. */
  fun load(context: Context, locale: Locale = Locale.getDefault()): List<ChangelogEntry> =
    runCatching { context.assets.open(fileFor(locale.language)).bufferedReader(Charsets.UTF_8).use { parse(it.readText()) } }
      .getOrDefault(emptyList())

  /** The version name of the installed app. */
  fun currentVersion(context: Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

  /** Negative if [a] is the older version, 0 if equal, positive if newer; "0.10.0" is newer than "0.9.0". */
  fun compareVersions(a: String, b: String): Int {
    val x = a.split('.').map { it.toIntOrNull() ?: 0 }
    val y = b.split('.').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(x.size, y.size)) {
      val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
      if (c != 0) return c
    }
    return 0
  }

  /** The entries after [seen] up to and including [current], newest first, at most [max]. */
  fun newerThan(entries: List<ChangelogEntry>, seen: String, current: String, max: Int = 3): List<ChangelogEntry> =
    entries
      .filter { compareVersions(it.version, seen) > 0 && compareVersions(it.version, current) <= 0 }
      .sortedWith { a, b -> compareVersions(b.version, a.version) }
      .take(max)
}
