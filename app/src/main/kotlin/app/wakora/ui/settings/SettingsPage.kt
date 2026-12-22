package app.wakora.ui.settings

import app.wakora.R
import kotlinx.serialization.Serializable

/** A page of the settings, opened from a tile of the overview. */
@Serializable
enum class SettingsPage(val title: Int) {
  WAKE(R.string.settings_page_wake),
  CAST(R.string.settings_page_cast),
  WEBHOOKS(R.string.section_webhooks),
  LOOK(R.string.section_look),
  PAGES(R.string.settings_page_pages),
  USE(R.string.section_use),
  BACKUP(R.string.section_backup),
  RELIABILITY(R.string.reliability),
  ABOUT(R.string.settings_page_about),
}
