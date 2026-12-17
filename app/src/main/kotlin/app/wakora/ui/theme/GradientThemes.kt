package app.wakora.ui.theme

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import app.wakora.R
import app.wakora.data.CustomTheme

/** Groups of the themes, by how they are built. */
enum class ThemeCategory(@param:StringRes val title: Int) {
  TWO(R.string.theme_cat_two),
  THREE(R.string.theme_cat_three),
  MULTI(R.string.theme_cat_multi),
  DARK(R.string.theme_cat_dark),
}

/** A full-screen background: two to five gradient stops from top to bottom plus an accent for highlights. */
data class GradientTheme(
  val id: String,
  @param:StringRes val name: Int,
  val category: ThemeCategory,
  val colors: List<Color>,
  val accent: Color = Color.White,
)

private fun theme(id: String, name: Int, category: ThemeCategory, vararg colors: Long) =
  GradientTheme(id, name, category, colors.map { Color(it) })

object GradientThemes {
  const val CUSTOM_ID = "custom"

  // Every theme ends dark enough for white text and cards. Ids are stored in the settings: keep them.
  val all: List<GradientTheme> = listOf(
    theme("peach", R.string.theme_peach, ThemeCategory.TWO, 0xFFFFB88C, 0xFFC2415E),
    theme("mint", R.string.theme_mint, ThemeCategory.TWO, 0xFF5EE7B4, 0xFF0F5E6B),
    theme("lavender", R.string.theme_lavender, ThemeCategory.TWO, 0xFFB69CF2, 0xFF3B2667),
    theme("ocean", R.string.theme_ocean, ThemeCategory.TWO, 0xFF1BB6E8, 0xFF1A2A80),
    theme("citrus", R.string.theme_citrus, ThemeCategory.TWO, 0xFFF7C948, 0xFFD9480F),
    theme("berry", R.string.theme_berry, ThemeCategory.TWO, 0xFFC33764, 0xFF1D2671),
    theme("dawn", R.string.theme_dawn, ThemeCategory.THREE, 0xFF41206E, 0xFFD9481E, 0xFFF59E3B),
    theme("glacier", R.string.theme_glacier, ThemeCategory.THREE, 0xFF3F7DF2, 0xFF1531B8, 0xFF050B3A),
    theme("lagoon", R.string.theme_lagoon, ThemeCategory.THREE, 0xFF1FB59A, 0xFF0E6E86, 0xFF071F45),
    theme("rose", R.string.theme_rose, ThemeCategory.THREE, 0xFFF7A1B5, 0xFFC2407A, 0xFF3C0F3A),
    theme("forest", R.string.theme_forest, ThemeCategory.THREE, 0xFF9CCB5A, 0xFF2F7A45, 0xFF0B2A1E),
    theme("desert", R.string.theme_desert, ThemeCategory.THREE, 0xFFF6D28B, 0xFFD27A3C, 0xFF5A2418),
    theme("alpine", R.string.theme_alpine, ThemeCategory.THREE, 0xFFBFE3F5, 0xFF5E93C4, 0xFF24365E),
    theme("nebula", R.string.theme_nebula, ThemeCategory.THREE, 0xFFB04BD6, 0xFF3B2A9C, 0xFF0A0A2E),
    theme("aurora", R.string.theme_aurora, ThemeCategory.THREE, 0xFF4CF2B0, 0xFF2A6FD1, 0xFF1A0F3F),
    theme("mars", R.string.theme_mars, ThemeCategory.THREE, 0xFFF08A4B, 0xFF9B2C1F, 0xFF2B0B0B),
    theme("rainbow", R.string.theme_rainbow, ThemeCategory.MULTI, 0xFFFF5F6D, 0xFFFFC371, 0xFF47C9A2, 0xFF4F7DFF, 0xFF4A2C8F),
    theme("tropics", R.string.theme_tropics, ThemeCategory.MULTI, 0xFF00B4DB, 0xFF3CCF91, 0xFFF2C94C, 0xFFF2994A, 0xFF8E2C4E),
    theme("sunset", R.string.theme_sunset, ThemeCategory.MULTI, 0xFFF7B267, 0xFFF27A5E, 0xFFC94B8B, 0xFF4B3FA8, 0xFF0B1D51),
    theme("candy", R.string.theme_candy, ThemeCategory.MULTI, 0xFFF78CA0, 0xFFF9748F, 0xFFA18CD1, 0xFF6A82FB, 0xFF2E3280),
    theme("galaxy", R.string.theme_galaxy, ThemeCategory.MULTI, 0xFF6A3093, 0xFF302B63, 0xFF1F1C4F, 0xFF0F0C29),
    theme("autumn", R.string.theme_autumn, ThemeCategory.MULTI, 0xFFF6C453, 0xFFE07A2E, 0xFFA33E1E, 0xFF4A1A10),
    theme("graphite", R.string.theme_graphite, ThemeCategory.DARK, 0xFF4A4E57, 0xFF23262C, 0xFF0B0C0F),
    theme("midnight", R.string.theme_midnight, ThemeCategory.DARK, 0xFF1E2A5A, 0xFF0D1433, 0xFF020409),
    theme("ember", R.string.theme_ember, ThemeCategory.DARK, 0xFF5A1A1A, 0xFF250909, 0xFF080202),
    theme("deepsea", R.string.theme_deepsea, ThemeCategory.DARK, 0xFF2C5364, 0xFF203A43, 0xFF0F2027),
    theme("aubergine", R.string.theme_aubergine, ThemeCategory.DARK, 0xFF3D1A4F, 0xFF1E0B29, 0xFF0A0410),
  )

  fun resolve(id: String?, custom: CustomTheme?): GradientTheme =
    if (id == CUSTOM_ID && custom != null) {
      GradientTheme(CUSTOM_ID, R.string.theme_custom, ThemeCategory.THREE, listOf(Color(custom.top.toInt()), Color(custom.middle.toInt()), Color(custom.bottom.toInt())))
    } else {
      all.firstOrNull { it.id == id } ?: all.first()
    }
}
