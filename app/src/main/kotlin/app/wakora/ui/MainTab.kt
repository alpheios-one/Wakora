package app.wakora.ui

import app.wakora.data.Page

/** What the main screen swipes between: the pages, and the pinned alarms on a page of their own. */
internal enum class MainTab(val page: Page) {
  /** Belongs to the alarm page: its theme, and never opened on by itself. */
  PINNED(Page.ALARM),
  ALARM(Page.ALARM),
  CLOCK(Page.CLOCK),
  STOPWATCH(Page.STOPWATCH),
  TIMER(Page.TIMER);

  companion object {
    fun of(page: Page): MainTab = entries.first { it.page == page && it != PINNED }
  }
}

/** [pages] in their order, with the pinned alarms directly left of the alarm page while there are any. */
internal fun mainTabs(pages: List<Page>, hasPinned: Boolean): List<MainTab> =
  pages.flatMap { page -> listOfNotNull(MainTab.PINNED.takeIf { hasPinned && page == Page.ALARM }, MainTab.of(page)) }
