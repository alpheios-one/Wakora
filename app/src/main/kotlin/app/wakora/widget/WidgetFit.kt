package app.wakora.widget

/** Text sizes of the widget's lines in dp, and which date pattern is used (an index into the candidates). */
internal data class WidgetSizes(val time: Float, val date: Float, val datePattern: Int, val alarm: Float, val alarmIcon: Boolean = true)

/**
 * Fits the time, the date and the next alarm into the widget's size: everything that is switched on is
 * shown, made smaller where room is short. The date first takes a shorter form ("Mi., 30. Sept.", then
 * "Mi., 30.9."), and only then a smaller font. With too little height, the time shrinks first; once it
 * would be less than [TIME_TO_LINE] times the lines under it, all of them shrink together.
 *
 * Widths and heights are given per dp of text size, as the font measures them, so this needs no Android.
 */
internal object WidgetFit {
  /** As tall as the clock on the lock screen of the phone this was measured on (digits about 77 dp high). */
  const val MAX_TIME = 104f
  /** Room kept above and below the digits, per dp of text size, where the font's own is cut off. */
  const val DIGIT_ROOM_ABOVE = 0.04f
  const val DIGIT_ROOM_BELOW = 0.12f
  const val MIN_TEXT = 6f
  /** Room above the date and above the alarm, as in the layout. */
  const val DATE_GAP = 2f
  const val ALARM_GAP = 3f
  /** The alarm icon and its distance to the text, as in the layout. */
  const val ICON = 16f
  const val ICON_GAP = 6f
  /** Below this size of the alarm text, the icon gives its room to the text. */
  const val ICON_MIN_TEXT = 10f
  /** Room the date and the alarm keep on either side, as in the layout, so no stroke is cut off at the edge. */
  const val LINE_PADDING = 2f
  /** Share of the width the text may use, leaving a margin for the shadows and the launcher's rounding. */
  const val WIDTH_SHARE = 0.94f
  const val TIME_TO_LINE = 2f

  /**
   * @param timeWidth width of the time per dp of text size
   * @param timeHeight height the time takes per dp of text size: its line, or the digits with a little room around them
   * @param lineHeight height of the date's or the alarm's line per dp of text size
   * @param dateWidths width of the widest date per dp of text size, for each pattern, longest first; empty when the date is not shown
   * @param alarmWidth width of the alarm text per dp of text size; null when the alarm is not shown
   * @param dateSize the date's size when there is room enough; [alarmSize] likewise
   */
  fun fit(
    width: Float,
    height: Float,
    timeWidth: Float,
    timeHeight: Float,
    lineHeight: Float,
    dateWidths: List<Float>,
    alarmWidth: Float?,
    dateSize: Float,
    alarmSize: Float,
  ): WidgetSizes {
    val room = width * WIDTH_SHARE
    val lineRoom = room - 2 * LINE_PADDING
    // The date: the longest pattern that fits at full size, otherwise the shortest one, made smaller.
    var pattern = 0
    var date = 0f
    if (dateWidths.isNotEmpty()) {
      pattern = dateWidths.indexOfFirst { it * dateSize <= lineRoom }.takeIf { it >= 0 } ?: dateWidths.lastIndex
      date = minOf(dateSize, (lineRoom / dateWidths[pattern]).coerceAtLeast(MIN_TEXT))
    }
    // The alarm: next to its icon while that leaves it big enough, otherwise alone.
    val besideIcon = if (alarmWidth == null) 0f else (lineRoom - ICON - ICON_GAP) / alarmWidth
    val icon = besideIcon >= minOf(alarmSize, ICON_MIN_TEXT)
    val alarm = when {
      alarmWidth == null -> 0f
      icon -> minOf(alarmSize, besideIcon)
      else -> minOf(alarmSize, (lineRoom / alarmWidth).coerceAtLeast(MIN_TEXT))
    }
    val gaps = (if (date > 0f) DATE_GAP else 0f) + (if (alarm > 0f) ALARM_GAP else 0f)
    val lines = (date + alarm) * lineHeight
    val timeByWidth = minOf(MAX_TIME, room / timeWidth)
    val timeByHeight = (height - gaps - lines) / timeHeight
    val biggestLine = maxOf(date, alarm)
    if (biggestLine <= 0f || timeByHeight >= minOf(timeByWidth, TIME_TO_LINE * biggestLine)) {
      return sizes(minOf(timeByWidth, timeByHeight), date, pattern, alarm, icon)
    }
    // Too little height even so: everything shrinks together, the time staying twice the lines.
    val scale = ((height - gaps) / (TIME_TO_LINE * biggestLine * timeHeight + lines)).coerceIn(0f, 1f)
    return sizes(minOf(timeByWidth, TIME_TO_LINE * biggestLine * scale), date * scale, pattern, alarm * scale, icon)
  }

  private fun sizes(time: Float, date: Float, pattern: Int, alarm: Float, icon: Boolean) = WidgetSizes(
    time = time.coerceAtLeast(MIN_TEXT),
    date = if (date > 0f) date.coerceAtLeast(MIN_TEXT) else 0f,
    datePattern = pattern,
    alarm = if (alarm > 0f) alarm.coerceAtLeast(MIN_TEXT) else 0f,
    alarmIcon = icon,
  )
}
