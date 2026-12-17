package app.wakora.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.util.SizeF
import android.os.Bundle
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import app.wakora.MainActivity
import app.wakora.R
import app.wakora.alarm.NextAlarmCalculator
import app.wakora.data.Alarm
import app.wakora.data.AppSettings
import app.wakora.data.Page
import app.wakora.wakora
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Home screen widget with the time, the date and the next alarm. Time and date are TextClocks and
 * run by themselves; the next alarm is written when alarms change ([refresh]). Tapping the widget
 * opens Wakora on the page chosen in the settings (the alarm page unless changed); the settings
 * also choose whether the date and the next alarm are shown.
 *
 * Made smaller, it first drops the alarm, then the date, and only then shrinks the time ([TIERS]).
 * The time never wraps: it sizes itself to the room it has.
 */
class ClockWidget : AppWidgetProvider() {

  override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
    // Before Android 12 the layout for the new size is picked here.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) onUpdate(context, manager, intArrayOf(id))
  }

  override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
    val pending = goAsync()
    scope.launch {
      try {
        update(context, context.wakora.repository.all(), context.wakora.settings.settings.first())
      } finally {
        pending.finish()
      }
    }
  }

  companion object {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The stacked copies of the time (see the layout); they must all move together. */
    private val TIME_LAYERS = intArrayOf(R.id.widget_time, R.id.widget_time_bold, R.id.widget_time_bold2, R.id.widget_time_bold3)

    /**
     * Which lines fit at a size, in dp: the alarm goes first, then the date. The time takes whatever
     * room is left and sizes itself (auto-size in the layout), so it only shrinks once it is alone.
     */
    private data class Tier(val minWidth: Float, val minHeight: Float, val date: Boolean, val alarm: Boolean)

    private val TIERS = listOf(
      Tier(195f, 126f, date = true, alarm = true),
      Tier(195f, 106f, date = true, alarm = false),
      Tier(0f, 0f, date = false, alarm = false),
    )

    /** Writes [alarms]' next ring time into every placed widget, in the layout that fits its size. */
    fun update(context: Context, alarms: List<Alarm>, settings: AppSettings) {
      val manager = AppWidgetManager.getInstance(context)
      val ids = manager.getAppWidgetIds(ComponentName(context, ClockWidget::class.java))
      if (ids.isEmpty()) return
      val now = ZonedDateTime.now()
      val next = alarms.mapNotNull { NextAlarmCalculator.next(it, now) }.minOrNull()
      val nextText = next?.let { nextText(context, now, it) }
      val wantDate = settings.widgetDate
      val wantAlarm = settings.widgetAlarm && nextText != null
      fun views(tier: Tier) = RemoteViews(context.packageName, R.layout.widget_clock).apply {
        setOnClickPendingIntent(R.id.widget_root, openPage(context, settings.widgetPage))
        // With room for one line only, it is the date if shown, otherwise the alarm.
        val lines = if (tier.alarm) 2 else if (tier.date) 1 else 0
        val showDate = wantDate && lines >= 1
        val showAlarm = wantAlarm && lines >= (if (wantDate) 2 else 1)
        setViewVisibility(R.id.widget_date, if (showDate) View.VISIBLE else View.GONE)
        // With lines below, the time sits right above them; alone, it is centred.
        val below = showDate || showAlarm
        val gravity = if (below) Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL else Gravity.CENTER
        for (layer in TIME_LAYERS) setInt(layer, "setGravity", gravity)
        val alarmText = nextText?.takeIf { showAlarm }
        if (alarmText != null) {
          setViewVisibility(R.id.widget_next, View.VISIBLE)
          setTextViewText(R.id.widget_next, alarmText)
          setTextViewCompoundDrawablesRelative(R.id.widget_next, R.drawable.ic_widget_alarm, 0, 0, 0)
          setContentDescription(R.id.widget_next, context.getString(R.string.widget_next_alarm, alarmText))
        } else {
          setViewVisibility(R.id.widget_next, View.GONE)
        }
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // The launcher picks the largest variant that fits and switches while the widget is resized.
        manager.updateAppWidget(ids, RemoteViews(TIERS.associate { SizeF(it.minWidth, it.minHeight) to views(it) }))
      } else {
        for (id in ids) {
          val options = manager.getAppWidgetOptions(id)
          val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).toFloat()
          val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat()
          val tier = TIERS.firstOrNull { it.minWidth <= width && it.minHeight <= height } ?: TIERS.last()
          manager.updateAppWidget(id, views(tier))
        }
      }
    }

    /** Reads the alarms and settings and updates the widgets, from places that are not suspending. */
    fun refresh(context: Context) {
      val app = context.applicationContext
      scope.launch { update(app, app.wakora.repository.all(), app.wakora.settings.settings.first()) }
    }

    /** "07:00" when it rings today, otherwise with the day: "Do. 07:00". */
    private fun nextText(context: Context, now: ZonedDateTime, at: ZonedDateTime): String {
      val time = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
      val pattern = if (at.toLocalDate() == now.toLocalDate()) time else "EEE $time"
      return at.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    }

    private fun openPage(context: Context, page: Page): PendingIntent {
      val open = Intent(context, MainActivity::class.java)
        .putExtra(MainActivity.EXTRA_OPEN_PAGE, page.name)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      return PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
  }
}
