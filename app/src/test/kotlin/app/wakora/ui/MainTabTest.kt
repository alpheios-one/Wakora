package app.wakora.ui

import app.wakora.data.Page
import org.junit.Assert.assertEquals
import org.junit.Test

class MainTabTest {

  @Test
  fun thePinnedAlarmsAreLeftOfTheAlarmPageWhileThereAreAny() {
    val pages = listOf(Page.CLOCK, Page.ALARM, Page.TIMER)
    assertEquals(listOf(MainTab.CLOCK, MainTab.PINNED, MainTab.ALARM, MainTab.TIMER), mainTabs(pages, hasPinned = true))
    assertEquals(listOf(MainTab.CLOCK, MainTab.ALARM, MainTab.TIMER), mainTabs(pages, hasPinned = false))
  }

  @Test
  fun withoutTheAlarmPageThereAreNoPinnedOnes() {
    assertEquals(listOf(MainTab.CLOCK), mainTabs(listOf(Page.CLOCK), hasPinned = true))
  }

  @Test
  fun everyPageHasItsTab() {
    Page.entries.forEach { assertEquals(it.name, MainTab.of(it).name) }
  }
}
