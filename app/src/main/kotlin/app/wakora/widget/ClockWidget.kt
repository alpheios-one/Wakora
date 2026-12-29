package app.wakora.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import app.wakora.MainActivity
import app.wakora.R
import app.wakora.alarm.NextAlarmCalculator
import app.wakora.data.Alarm
import app.wakora.data.AppSettings
import app.wakora.data.DeviceStorage
import app.wakora.data.Page
import app.wakora.wakora
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Home screen widget with the time, the date and the next alarm. Time and date are TextClocks and
 * run by themselves; the next alarm is written when alarms change ([refresh]) and at midnight, when
 * "07:00" has to become "Di. 07:00" or the other way round. Tapping the widget opens Wakora on the page
 * chosen in the settings (the alarm page unless changed); the settings also choose whether the date and
 * the next alarm are shown.
 *
 * Whatever is switched on is always shown: for each size the launcher reports, [WidgetFit] makes the
 * lines smaller (the date also shorter) until they fit, and the lines stand together in the middle.
 */
class ClockWidget : AppWidgetProvider() {

  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action == ACTION_NEW_DAY) refresh(context) else super.onReceive(context, intent)
  }

  override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
    // The widget was resized: the sizes it was fitted to have changed.
    onUpdate(context, manager, intArrayOf(id))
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
    private const val ACTION_NEW_DAY = "app.wakora.widget.NEW_DAY"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The stacked copies of the time (see the layout); they must all move together. */
    private val TIME_LAYERS = intArrayOf(R.id.widget_time, R.id.widget_time_bold, R.id.widget_time_bold2, R.id.widget_time_bold3)

    /** Size used when the launcher has not told the widget its size yet: the minimum size of the provider. */
    private val DEFAULT_SIZE = SizeF(180f, 110f)

    /**
     * Writes [alarms]' next ring time into every placed widget, fitted to each of its sizes. Before the
     * first unlock after a reboot Android has no widgets and refuses to be asked for them; the
     * [app.wakora.alarm.SystemEventReceiver] updates them once the phone is unlocked.
     */
    fun update(context: Context, alarms: List<Alarm>, settings: AppSettings) {
      if (!DeviceStorage.isUnlocked(context)) return
      val manager = AppWidgetManager.getInstance(context)
      val ids = manager.getAppWidgetIds(ComponentName(context, ClockWidget::class.java))
      planNewDay(context, ids.isNotEmpty())
      if (ids.isEmpty()) return
      val now = ZonedDateTime.now()
      val nextText = NextAlarmCalculator.nextRing(alarms, now)?.let { nextText(context, now, it) }
      val content = Content(
        datePatterns = if (settings.widgetDate) datePatterns(context) else emptyList(),
        alarmText = nextText?.takeIf { settings.widgetAlarm },
        page = settings.widgetPage,
      )
      val measure = Measure(context, content)
      for (id in ids) {
        val sizes = widgetSizes(manager.getAppWidgetOptions(id))
        val views = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          // The launcher picks the variant for the size the widget has and switches while it is resized.
          RemoteViews(sizes.distinct().associateWith { views(context, content, measure, it) })
        } else {
          RemoteViews(views(context, content, measure, sizes.last()), views(context, content, measure, sizes.first()))
        }
        manager.updateAppWidget(id, views)
      }
    }

    /** Reads the alarms and settings and updates the widgets, from places that are not suspending. */
    fun refresh(context: Context) {
      val app = context.applicationContext
      scope.launch { update(app, app.wakora.repository.all(), app.wakora.settings.settings.first()) }
    }

    /** What every size variant shows; only the text sizes differ between them. */
    private class Content(val datePatterns: List<String>, val alarmText: String?, val page: Page)

    /** The fonts' measures per dp of text size, for [WidgetFit]. */
    private class Measure(context: Context, content: Content) {
      private val bold = paint(Typeface.BOLD)
      private val plain = paint(Typeface.NORMAL)
      val timeWidth = bold.measureText("00:00") / PAINT_SIZE

      /**
       * Room of the time's line that no digit uses, above and below them, per dp of text size: cut off so
       * the time can be bigger. Before Android 12 a widget cannot do that, the line keeps its height.
       */
      val cutAbove: Float
      val cutBelow: Float
      val timeHeight: Float
      val lineHeight = plain.fontMetrics.let { it.descent - it.ascent } / PAINT_SIZE
      val dateWidths = content.datePatterns.map { widestDate(it) }
      val alarmWidth = content.alarmText?.let { plain.measureText(it) / PAINT_SIZE }
      val fontScale = context.resources.configuration.fontScale

      init {
        val line = bold.fontMetrics
        val digits = Rect().also { bold.getTextBounds("0123456789:", 0, 11, it) }
        val cut = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        cutAbove = if (cut) ((digits.top - line.ascent) / PAINT_SIZE - WidgetFit.DIGIT_ROOM_ABOVE).coerceAtLeast(0f) else 0f
        cutBelow = if (cut) ((line.descent - digits.bottom) / PAINT_SIZE - WidgetFit.DIGIT_ROOM_BELOW).coerceAtLeast(0f) else 0f
        timeHeight = (line.descent - line.ascent) / PAINT_SIZE - cutAbove - cutBelow
      }

      /** The widest the date gets with [pattern] over a whole year, so its size does not change from day to day. */
      private fun widestDate(pattern: String): Float {
        val day = Calendar.getInstance().apply { set(Calendar.DAY_OF_YEAR, 1) }
        var widest = 0f
        repeat(366) {
          widest = maxOf(widest, plain.measureText(DateFormat.format(pattern, day).toString()))
          day.add(Calendar.DAY_OF_YEAR, 1)
        }
        return widest / PAINT_SIZE
      }

      private fun paint(style: Int) = Paint().apply {
        typeface = Typeface.create("sans-serif", style)
        textSize = PAINT_SIZE
      }

      companion object {
        const val PAINT_SIZE = 100f
      }
    }

    private fun views(context: Context, content: Content, measure: Measure, size: SizeF): RemoteViews {
      val fit = WidgetFit.fit(
        width = size.width,
        height = size.height,
        timeWidth = measure.timeWidth,
        timeHeight = measure.timeHeight,
        lineHeight = measure.lineHeight,
        dateWidths = measure.dateWidths,
        alarmWidth = measure.alarmWidth,
        dateSize = 16f * measure.fontScale,
        alarmSize = 14f * measure.fontScale,
      )
      return RemoteViews(context.packageName, R.layout.widget_clock).apply {
        setOnClickPendingIntent(R.id.widget_root, openPage(context, content.page))
        for (layer in TIME_LAYERS) setTextViewTextSize(layer, TypedValue.COMPLEX_UNIT_DIP, fit.time)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          setViewLayoutMargin(R.id.widget_clock, RemoteViews.MARGIN_TOP, -measure.cutAbove * fit.time, TypedValue.COMPLEX_UNIT_DIP)
          setViewLayoutMargin(R.id.widget_clock, RemoteViews.MARGIN_BOTTOM, -measure.cutBelow * fit.time, TypedValue.COMPLEX_UNIT_DIP)
        }
        if (content.datePatterns.isEmpty()) {
          setViewVisibility(R.id.widget_date, View.GONE)
        } else {
          val pattern = content.datePatterns[fit.datePattern]
          setViewVisibility(R.id.widget_date, View.VISIBLE)
          setCharSequence(R.id.widget_date, "setFormat12Hour", pattern)
          setCharSequence(R.id.widget_date, "setFormat24Hour", pattern)
          setTextViewTextSize(R.id.widget_date, TypedValue.COMPLEX_UNIT_DIP, fit.date)
        }
        val alarmText = content.alarmText
        if (alarmText == null) {
          setViewVisibility(R.id.widget_next, View.GONE)
        } else {
          setViewVisibility(R.id.widget_next, View.VISIBLE)
          setTextViewText(R.id.widget_next, alarmText)
          setTextViewTextSize(R.id.widget_next, TypedValue.COMPLEX_UNIT_DIP, fit.alarm)
          setTextViewCompoundDrawablesRelative(R.id.widget_next, if (fit.alarmIcon) R.drawable.ic_widget_alarm else 0, 0, 0, 0)
          setContentDescription(R.id.widget_next, context.getString(R.string.widget_next_alarm, alarmText))
        }
      }
    }

    /**
     * The sizes the widget is shown at, in dp: from Android 12 the launcher lists them; before, and with
     * launchers that do not, it is the width and height in portrait (first) and in landscape (last).
     */
    private fun widgetSizes(options: Bundle): List<SizeF> {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val listed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
        } else {
          @Suppress("DEPRECATION")
          options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
        }
        listed?.filter { it.width > 0f && it.height > 0f }?.takeIf { it.isNotEmpty() }?.let { return it }
      }
      val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).toFloat()
      val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH).toFloat()
      val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).toFloat()
      val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat()
      if (minWidth <= 0f || maxHeight <= 0f) return listOf(DEFAULT_SIZE)
      return listOf(SizeF(minWidth, maxHeight), SizeF(maxWidth.coerceAtLeast(minWidth), minHeight.coerceAtLeast(1f)))
    }

    /**
     * The date's forms, longest first: the one written for the language ("Mittwoch, 30. September"),
     * then the system's short forms for it ("Mi., 30. Sept.", "Mi., 30.9.").
     */
    private fun datePatterns(context: Context): List<String> {
      val locale = context.resources.configuration.locales[0]
      return listOf(
        context.getString(R.string.widget_date_format),
        DateFormat.getBestDateTimePattern(locale, "EEEdMMM"),
        DateFormat.getBestDateTimePattern(locale, "EEEdM"),
      ).distinct()
    }

    /** Wakes the widget shortly after midnight, so "07:00" gets its day and back. Not needed without widgets. */
    private fun planNewDay(context: Context, needed: Boolean) {
      val alarms = context.getSystemService(AlarmManager::class.java) ?: return
      val intent = Intent(context, ClockWidget::class.java).setAction(ACTION_NEW_DAY)
      val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
      if (!needed) {
        alarms.cancel(pending)
        return
      }
      val zone = ZoneId.systemDefault()
      val at = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).plusSeconds(5)
      alarms.set(AlarmManager.RTC, at.toInstant().toEpochMilli(), pending)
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
