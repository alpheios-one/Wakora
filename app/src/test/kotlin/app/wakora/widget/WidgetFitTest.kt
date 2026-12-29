package app.wakora.widget

import app.wakora.alarm.NextAlarmCalculator
import app.wakora.data.Alarm
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetFitTest {

  // Measures close to those of the system font: per dp of text size.
  private val timeWidth = 2.7f
  private val timeHeight = 1.17f
  private val lineHeight = 1.17f
  private val dateWidths = listOf(11f, 7.5f, 5.5f)
  private val alarmWidth = 4.5f

  private fun fit(width: Float, height: Float, date: Boolean = true, alarm: Boolean = true) = WidgetFit.fit(
    width = width,
    height = height,
    timeWidth = timeWidth,
    timeHeight = timeHeight,
    lineHeight = lineHeight,
    dateWidths = if (date) dateWidths else emptyList(),
    alarmWidth = if (alarm) alarmWidth else null,
    dateSize = 16f,
    alarmSize = 14f,
  )

  /** Height the shown lines take, with their gaps. */
  private fun used(s: WidgetSizes) = s.time * timeHeight + s.date * lineHeight + s.alarm * lineHeight +
    (if (s.date > 0f) WidgetFit.DATE_GAP else 0f) + (if (s.alarm > 0f) WidgetFit.ALARM_GAP else 0f)

  @Test
  fun plentyOfRoomKeepsFullSizes() {
    val s = fit(400f, 400f)
    assertEquals(WidgetFit.MAX_TIME, s.time, 0.01f)
    assertEquals(16f, s.date, 0.01f)
    assertEquals(0, s.datePattern)
    assertEquals(14f, s.alarm, 0.01f)
  }

  @Test
  fun timeReachesTheLockScreenSizeInAThreeByTwoWidget() {
    // About 267 x 142 dp, with the time's height counted without the unused room of its line.
    val s = WidgetFit.fit(267f, 142f, 2.35f, 0.91f, lineHeight, dateWidths, alarmWidth, 16f, 14f)
    assertTrue(s.time >= 100f)
    assertEquals(16f, s.date, 0.01f)
    assertEquals(14f, s.alarm, 0.01f)
  }

  @Test
  fun lowWidgetShowsAllThreeAndFits() {
    // The size that hid the alarm before: about 249 x 125 dp.
    val s = fit(249f, 124.7f)
    assertTrue(s.date > 0f && s.alarm > 0f)
    assertTrue(used(s) <= 124.7f + 0.01f)
    assertEquals(16f, s.date, 0.01f)
    assertEquals(14f, s.alarm, 0.01f)
  }

  @Test
  fun veryLowWidgetShrinksEverythingTogether() {
    val s = fit(249f, 40f)
    assertTrue(s.date > 0f && s.alarm > 0f)
    assertTrue(s.date < 16f && s.alarm < 14f)
    assertTrue(used(s) <= 40f + 0.01f)
    assertEquals(WidgetFit.TIME_TO_LINE * s.date, s.time, 0.01f)
  }

  @Test
  fun narrowWidgetShortensTheDateBeforeShrinkingIt() {
    // 11 * 16 = 176 dp does not fit 150 * 0.94 - 4 = 137; 7.5 * 16 = 120 does.
    val s = fit(150f, 300f)
    assertEquals(1, s.datePattern)
    assertEquals(16f, s.date, 0.01f)
    // Narrower still: the shortest form, then a smaller font.
    val t = fit(60f, 300f)
    assertEquals(2, t.datePattern)
    assertTrue(t.date < 16f)
    assertTrue(t.date * 5.5f <= 60f * WidgetFit.WIDTH_SHARE - 2 * WidgetFit.LINE_PADDING + 0.01f)
  }

  @Test
  fun timeAloneTakesTheRoom() {
    val s = fit(249f, 50f, date = false, alarm = false)
    assertEquals(0f, s.date, 0f)
    assertEquals(0f, s.alarm, 0f)
    assertEquals(50f / timeHeight, s.time, 0.01f)
  }

  @Test
  fun timeIsLimitedByWidth() {
    val s = fit(100f, 400f)
    assertEquals(100f * WidgetFit.WIDTH_SHARE / timeWidth, s.time, 0.01f)
  }

  @Test
  fun narrowWidgetDropsTheAlarmIconBeforeTheTextGetsTiny() {
    // 48 dp wide, as the smallest widget: beside the icon the text would be about 5 dp.
    val s = fit(48f, 61f)
    assertTrue(!s.alarmIcon)
    assertTrue(s.alarm * alarmWidth <= 48f * WidgetFit.WIDTH_SHARE - 2 * WidgetFit.LINE_PADDING + 0.01f)
    assertTrue(fit(249f, 125f).alarmIcon)
  }

  @Test
  fun nothingDropsBelowTheSmallestSize() {
    val s = fit(20f, 10f)
    assertTrue(s.time >= WidgetFit.MIN_TEXT && s.date >= WidgetFit.MIN_TEXT && s.alarm >= WidgetFit.MIN_TEXT)
  }

  @Test
  fun runningSnoozeIsTheNextRing() {
    val zone = ZoneId.of("Europe/Zurich")
    val now = ZonedDateTime.of(2026, 12, 21, 9, 25, 0, 0, zone)
    val until = now.plusMinutes(5)
    val alarm = Alarm(id = 1, hour = 9, minute = 20, enabled = true, snoozedUntil = until.toInstant().toEpochMilli())
    assertEquals(until, NextAlarmCalculator.nextRing(listOf(alarm), now))
    // A snooze that is over counts no longer: tomorrow's ring is next.
    val later = now.plusMinutes(10)
    assertEquals(ZonedDateTime.of(2026, 12, 22, 9, 20, 0, 0, zone), NextAlarmCalculator.nextRing(listOf(alarm), later))
    assertNull(NextAlarmCalculator.nextRing(emptyList(), now))
  }
}
