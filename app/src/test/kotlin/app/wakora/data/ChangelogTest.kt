package app.wakora.data

import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangelogTest {

  private val text = """
    Some text before the first entry.

    ## 0.4.1 | 2026-12-21
    - First change
    - Second change with «quotes»

    ## 0.4.0
    - Older change
    not a change

    ## 0.3.0 | 2026-12-20
  """.trimIndent()

  @Test
  fun parsesEntriesWithDatesAndChanges() {
    val entries = Changelog.parse(text)
    // The last entry has no changes and is left out.
    assertEquals(listOf("0.4.1", "0.4.0"), entries.map { it.version })
    assertEquals(LocalDate.of(2026, 12, 21), entries[0].date)
    assertEquals(listOf("First change", "Second change with «quotes»"), entries[0].items)
    assertNull(entries[1].date)
    assertEquals(listOf("Older change"), entries[1].items)
  }

  @Test
  fun anInvalidDateIsLeftOut() {
    val entry = Changelog.parse("## 1.0.0 | 2026-13-45\n- Change").single()
    assertNull(entry.date)
    assertEquals(listOf("Change"), entry.items)
  }

  @Test
  fun comparesVersionsNumerically() {
    assertTrue(Changelog.compareVersions("0.10.0", "0.9.0") > 0)
    assertTrue(Changelog.compareVersions("0.4.1", "0.4.2") < 0)
    assertEquals(0, Changelog.compareVersions("0.4", "0.4.0"))
    assertTrue(Changelog.compareVersions("1.0.0", "0.99.9") > 0)
  }

  @Test
  fun newsAreTheEntriesAfterTheSeenVersionUpToTheInstalledOne() {
    val entries = Changelog.parse("## 0.4.2\n- c\n## 0.4.1\n- b\n## 0.4.0\n- a\n## 0.3.0\n- z")
    assertEquals(listOf("0.4.2", "0.4.1"), Changelog.newerThan(entries, seen = "0.4.0", current = "0.4.2").map { it.version })
    // An entry for a later version than the installed one is not news yet.
    assertEquals(listOf("0.4.1", "0.4.0"), Changelog.newerThan(entries, seen = "0.3.0", current = "0.4.1").map { it.version })
    assertEquals(emptyList<String>(), Changelog.newerThan(entries, seen = "0.4.2", current = "0.4.2").map { it.version })
    // Never more than asked for, the newest first.
    assertEquals(listOf("0.4.2", "0.4.1"), Changelog.newerThan(entries, seen = "0.0.0", current = "0.4.2", max = 2).map { it.version })
  }

  @Test
  fun filesAreChosenByLanguageWithEnglishAsFallback() {
    assertEquals("changelog-de-DE.md", Changelog.fileFor("de"))
    assertEquals("changelog-pt-BR.md", Changelog.fileFor("pt"))
    assertEquals("changelog-en-US.md", Changelog.fileFor("en"))
    assertEquals("changelog-en-US.md", Changelog.fileFor("ja"))
  }

  @Test
  fun shippedHistoriesAreCompleteAndAgreeInAllLanguages() {
    val dir = File("../distribution/changelog")
    val locales = listOf("en-US", "de-DE", "fr-FR", "it-IT", "es-ES", "pt-BR")
    val histories = locales.associateWith { Changelog.parse(File(dir, "changelog-$it.md").readText(Charsets.UTF_8)) }
    val reference = histories.getValue("en-US").map { it.version }
    assertTrue(reference.size >= 4)
    histories.forEach { (locale, entries) ->
      assertEquals(locale, reference, entries.map { it.version })
      assertTrue(locale, entries.all { it.date != null && it.items.isNotEmpty() })
    }
  }
}
