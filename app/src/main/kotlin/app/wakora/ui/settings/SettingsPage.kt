package app.wakora.ui.settings

import app.wakora.R
import kotlinx.serialization.Serializable

/** A page of the settings, opened from a tile of the overview. */
@Serializable
enum class SettingsPage(val title: Int) {
  DISPLAY(R.string.settings_page_display),
  WAKE(R.string.settings_page_wake),
  BACKUP(R.string.section_backup),
  RELIABILITY(R.string.reliability),
  ABOUT(R.string.settings_page_about),
}
