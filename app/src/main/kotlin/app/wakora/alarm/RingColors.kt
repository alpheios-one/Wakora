package app.wakora.alarm

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import app.wakora.data.AppSettings
import app.wakora.data.Page
import app.wakora.ui.theme.GradientTheme
import app.wakora.ui.theme.GradientThemes

/** Contrast of white text on a color of the notification, as WCAG asks for normal text. */
private const val MIN_CONTRAST_WITH_WHITE = 4.5f

/** The theme an alarm rings in: the timer page's theme for the timer, the alarm page's for every alarm. */
fun ringTheme(settings: AppSettings, alarmId: Int): GradientTheme {
  val page = if (alarmId == AlarmScheduler.TIMER_ALARM_ID) Page.TIMER else Page.ALARM
  return GradientThemes.resolve(settings.pageThemes[page], settings.customTheme)
}

/**
 * The color of the ringing notification, taken from [theme]: its middle stop, or the next darker stop
 * when the middle one is too light. White text and the action buttons must stay readable on it, so a
 * theme without a dark enough stop has its middle stop darkened until they do.
 */
fun ringNotificationColor(theme: GradientTheme): Int {
  val colors = theme.colors
  if (colors.isEmpty()) return Color.Black.toArgb()
  val middle = colors.size / 2
  colors.drop(middle).firstOrNull { contrastWithWhite(it) >= MIN_CONTRAST_WITH_WHITE }?.let { return it.toArgb() }
  var color = colors[middle]
  while (contrastWithWhite(color) < MIN_CONTRAST_WITH_WHITE) color = lerp(color, Color.Black, 0.1f)
  return color.toArgb()
}

/** The darkest stop of [theme], for text on white buttons. */
fun darkestColor(theme: GradientTheme): Color = theme.colors.minByOrNull { it.luminance() } ?: Color.Black

private fun contrastWithWhite(color: Color): Float = 1.05f / (color.luminance() + 0.05f)
