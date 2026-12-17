package app.wakora.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Wakora always draws white content on colorful gradients, so controls use one dark scheme
 * with light accents; dialogs get a deep, slightly translucent-looking surface.
 */
private val WakoraColors = darkColorScheme(
  primary = Color.White,
  onPrimary = Color(0xFF1B1F3B),
  primaryContainer = Color(0xFF3A3F6B),
  onPrimaryContainer = Color.White,
  secondary = Color(0xFFD7DBFF),
  tertiary = Color(0xFFFFD6A8),
  background = Color(0xFF101327),
  surface = Color(0xFF1B1F3B),
  surfaceContainerHigh = Color(0xFF262B4F),
  onSurface = Color.White,
  onSurfaceVariant = Color(0xFFCDD0E8),
  outline = Color(0x99FFFFFF),
)

@Composable
fun WakoraTheme(content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = WakoraColors, typography = Typography, content = content)
}
