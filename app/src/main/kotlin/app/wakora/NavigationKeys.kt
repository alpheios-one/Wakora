package app.wakora

import androidx.navigation3.runtime.NavKey
import app.wakora.data.Page
import kotlinx.serialization.Serializable

@Serializable data object Main : NavKey

@Serializable data class Themes(val page: Page) : NavKey

@Serializable data object SettingsKey : NavKey

@Serializable data object ChangelogKey : NavKey

@Serializable data class SettingsPageKey(val page: app.wakora.ui.settings.SettingsPage) : NavKey
