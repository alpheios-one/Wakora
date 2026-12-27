package app.wakora.ui.alarm

import app.wakora.ui.tour.TourTarget
import app.wakora.ui.tour.TourTargets
import app.wakora.ui.tour.tourTarget

import app.wakora.ui.components.DeleteColor
import app.wakora.ui.components.holdToDelete

import android.text.format.DateFormat
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import java.time.ZonedDateTime
import java.time.Duration
import app.wakora.alarm.NextAlarmCalculator
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.material3.OutlinedButton
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import app.wakora.ui.components.swell
import app.wakora.ui.components.edgeBump
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.composed
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.draw.rotate
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R
import app.wakora.ui.components.symbol
import app.wakora.ui.components.impulse
import app.wakora.data.Alarm
import app.wakora.data.AlarmFeature
import app.wakora.data.AppSettings
import app.wakora.data.features
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

fun formatAlarmTime(hour: Int, minute: Int, is24h: Boolean): Pair<String, String?> =
  if (is24h) "%02d:%02d".format(hour, minute) to null
  else "%d:%02d".format((hour % 12).let { if (it == 0) 12 else it }, minute) to (if (hour < 12) "AM" else "PM")

/** [date] short and in the user's language, e.g. "Thu, Dec 24"; with the year if it is not [today]'s. */
fun formatAlarmDate(date: LocalDate, locale: Locale, today: LocalDate = LocalDate.now()): String {
  val skeleton = if (date.year == today.year) "EEEMMMd" else "EEEMMMdyyyy"
  return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(date)
}

/** The switched-on ones of [pinned] by time, each with its text: the time, and the label if it has one. */
fun pinnedEntries(pinned: List<Alarm>, is24h: Boolean): List<Pair<Alarm, String>> =
  pinned.filter { it.enabled }.sortedBy { it.hour * 60 + it.minute }.map {
    val (time, suffix) = formatAlarmTime(it.hour, it.minute, is24h)
    it to listOfNotNull(time, suffix, it.label.trim().ifEmpty { null }).joinToString(" ")
  }

/** When [alarm] rings: its date if it has one, otherwise its days. */
@Composable
fun scheduleSummary(alarm: Alarm): String =
  alarm.localDate?.let { formatAlarmDate(it, LocalConfiguration.current.locales[0]) } ?: daysSummary(alarm.days)

@Composable
fun daysSummary(days: Set<Int>): String = when {
  days.isEmpty() -> stringResource(R.string.days_once)
  days.size == 7 -> stringResource(R.string.days_daily)
  days == setOf(1, 2, 3, 4, 5) -> stringResource(R.string.days_weekdays)
  days == setOf(6, 7) -> stringResource(R.string.days_weekend)
  else -> {
    val locale = LocalConfiguration.current.locales[0]
    days.sorted().joinToString(" ") { DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, locale) }
  }
}

/**
 * The alarms, built up from the bottom where the thumb is: the last entry is an empty card that adds
 * an alarm. New alarms push the list up, deleted ones let it drop back down. Tapping a card anywhere
 * opens the alarm in full ([onOpen], with the card's bounds on screen so it can zoom out of the card);
 * the time is set there. Pinned alarms have a page of their own, built the same way; the ones switched
 * on are named in a line at the top of the alarm page ([pinned]), where a tap opens them ([onOpenPinned]).
 */
@Composable
fun AlarmListPage(
  alarms: List<Alarm>,
  settings: AppSettings,
  onToggle: (Alarm, Boolean) -> Unit,
  modifier: Modifier = Modifier,
  /** The pinned alarms, to name those switched on at the top. */
  pinned: List<Alarm> = emptyList(),
  onOpenPinned: (Alarm, Rect) -> Unit = { _, _ -> },
  /** Adds an alarm; null leaves out the card for it (page of the pinned alarms). */
  onAdd: (() -> Unit)? = {},
  onDelete: (Alarm) -> Unit = {},
  deleted: List<Alarm> = emptyList(),
  onUndo: (Alarm) -> Unit = {},
  onOpen: ((Alarm, Rect) -> Unit)? = null,
  /** The card of an alarm came to lie elsewhere on the screen, e.g. after it was pinned. */
  onMoved: (Alarm, Rect) -> Unit = { _, _ -> },
  tourTargets: TourTargets? = null,
) {
  val is24h = DateFormat.is24HourFormat(LocalContext.current)
  // Moves on at every full minute, for the "rings in" part of the cards.
  val now by produceState(ZonedDateTime.now()) {
    while (true) {
      delay(60_000 - System.currentTimeMillis() % 60_000 + 50)
      value = ZonedDateTime.now()
    }
  }
  // The guided tour lights up the alarm added last.
  val newest = alarms.maxOfOrNull { it.id }
  // Just deleted alarms keep their place (same key) and show "deleted, undo" there.
  val deletedNow = deleted.filter { d -> alarms.none { it.id == d.id } }
  val deletedIds = deletedNow.map { it.id }.toSet()
  val shown = (alarms + deletedNow).sortedBy { it.hour * 60 + it.minute }
  val pinnedOn = pinnedEntries(pinned, is24h)
  Column(modifier.fillMaxSize()) {
    if (pinnedOn.isNotEmpty()) PinnedLine(pinnedOn, onOpenPinned)
    // Reversed layout: the first item sits at the bottom and the list starts scrolled to the bottom.
    LazyColumn(
      Modifier.weight(1f).fillMaxWidth(),
      // The line of the pinned alarms takes the place of the space at the top.
      contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = if (pinnedOn.isEmpty()) 24.dp else 0.dp, bottom = 24.dp),
      reverseLayout = true,
      verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
    ) {
      if (onAdd != null) item(key = ADD_KEY) { AddAlarmCard(onAdd, Modifier.animateItem().tourTarget(TourTarget.ADD_ALARM, tourTargets)) }
      items(shown.asReversed(), key = { it.id }) { alarm ->
        if (alarm.id in deletedIds) {
          DeletedAlarmCard(alarm, is24h, onUndo = { onUndo(alarm) }, modifier = Modifier.animateItem())
        } else {
          AlarmCard(alarm, alarm.features(settings), is24h, now, isNewest = alarm.id == newest, onToggle, onDelete, onOpen, onMoved, tourTargets, Modifier.animateItem())
        }
      }
    }
  }
}

/** The pinned alarms switched on ([pinnedEntries]) in one line right below the page symbols; a tap opens one. Too long for the screen, it scrolls sideways. */
@Composable
private fun PinnedLine(entries: List<Pair<Alarm, String>>, onOpen: (Alarm, Rect) -> Unit) {
  val view = LocalView.current
  Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    entries.forEachIndexed { i, (alarm, text) ->
      key(alarm.id) {
        if (i > 0) PinnedText("·")
        var bounds by remember { mutableStateOf(Rect.Zero) }
        PinnedText(
          text,
          Modifier
            .onGloballyPositioned { bounds = it.boundsInRoot() }
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = stringResource(R.string.open_alarm_settings)) {
              view.impulse()
              onOpen(alarm, bounds)
            }
            // Part of the area to tap, so it is not only as high as the text.
            .padding(horizontal = 6.dp, vertical = 5.dp),
        )
      }
    }
  }
}

@Composable
private fun PinnedText(text: String, modifier: Modifier = Modifier) =
  Text(text, modifier, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false)

/** One alarm of the list: time, symbols for what is set up in it, switch and a summary; a tap opens it, holding it deletes it. */
@Composable
private fun AlarmCard(
  alarm: Alarm,
  features: List<AlarmFeature>,
  is24h: Boolean,
  now: ZonedDateTime,
  isNewest: Boolean,
  onToggle: (Alarm, Boolean) -> Unit,
  onDelete: (Alarm) -> Unit,
  onOpen: ((Alarm, Rect) -> Unit)?,
  onMoved: (Alarm, Rect) -> Unit,
  tourTargets: TourTargets?,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val (time, suffix) = formatAlarmTime(alarm.hour, alarm.minute, is24h)
  val alpha = if (alarm.enabled) 1f else 0.5f
  val hold = remember { Animatable(0f) }
  var bounds by remember { mutableStateOf(Rect.Zero) }
  Column(
    modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(20.dp))
      .background(Color.White.copy(alpha = 0.10f))
      .onGloballyPositioned {
        val now = it.boundsInRoot()
        if (now != bounds && !now.isEmpty) onMoved(alarm, now)
        bounds = now
      }
      .then(if (isNewest) Modifier.tourTarget(TourTarget.FIRST_ALARM, tourTargets) else Modifier)
      // Holding the card fills it red from the left until it is deleted.
      .drawWithContent {
        drawContent()
        if (hold.value > 0f) drawRect(DeleteColor.copy(alpha = 0.45f), size = Size(size.width * hold.value, size.height))
      }
  ) {
    Column(
      Modifier
        .holdToDelete(hold) { onDelete(alarm) }
        // A tap anywhere opens the alarm; a long press belongs to deleting and opens nothing.
        .then(
          if (onOpen != null) Modifier.combinedClickable(
            onClickLabel = stringResource(R.string.open_alarm_settings),
            hapticFeedbackEnabled = false,
            onLongClick = {},
            onClick = {
              view.impulse()
              onOpen(alarm, bounds)
            },
          ) else Modifier
        )
    ) {
    CardHeader(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 10.dp)) {
      Row(
        Modifier.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.Bottom,
      ) {
        Text(time, color = Color.White.copy(alpha = alpha), fontSize = 48.sp, fontWeight = FontWeight.Thin)
        if (suffix != null) Text(suffix, color = Color.White.copy(alpha = alpha), fontSize = 16.sp, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
      }
      FeatureSymbols(alarm, features, alpha)
      Switch(
        checked = alarm.enabled,
        onCheckedChange = {
          view.impulse()
          onToggle(alarm, it)
        },
        colors = SwitchDefaults.colors(checkedTrackColor = Color.White.copy(alpha = 0.45f), checkedThumbColor = Color.White),
      )
    }
    // Lower part: summary.
    Row(
      Modifier
        .fillMaxWidth()
        .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val snoozeText = alarm.snoozedUntil?.takeIf { it > System.currentTimeMillis() }?.let {
        stringResource(R.string.snooze_until, DateFormat.getTimeFormat(LocalContext.current).format(java.util.Date(it)))
      }
      val ringsIn = if (snoozeText == null && alarm.enabled) NextAlarmCalculator.next(alarm, now)?.let { ringsInText(now, it) } else null
      val details = listOfNotNull(snoozeText, alarm.label.takeIf { it.isNotBlank() }, scheduleSummary(alarm), ringsIn).joinToString(" · ")
      Text(details, color = Color.White.copy(alpha = 0.75f * alpha), fontSize = 14.sp, fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
      if (onOpen != null) {
        // Points right: the alarm opens in full.
        Image(painterResource(R.drawable.ic_chevron_down), stringResource(R.string.open_alarm_settings), Modifier.size(24.dp).rotate(-90f))
      }
    }
    }
  }
}

/**
 * Top of an alarm card with exactly three children: the time, the symbols and the switch. The symbols
 * stand beside the switch; where that is too narrow (12-hour time, large font), in a line of their own below the time.
 */
@Composable
private fun CardHeader(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  Layout(content, modifier) { measurables, constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val width = constraints.maxWidth
    val switch = measurables[2].measure(loose)
    val time = measurables[0].measure(loose.copy(maxWidth = (width - switch.width).coerceAtLeast(0)))
    val symbols = measurables[1].measure(loose)
    val gap = 14.dp.roundToPx()
    val beside = symbols.width == 0 || time.width + symbols.width + gap + switch.width <= width
    val line = maxOf(time.height, switch.height)
    val below = 4.dp.roundToPx()
    layout(width, if (beside) line else line + symbols.height + 2 * below) {
      time.placeRelative(0, (line - time.height) / 2)
      switch.placeRelative(width - switch.width, (line - switch.height) / 2)
      if (beside) symbols.placeRelative(width - switch.width - gap - symbols.width, (line - symbols.height) / 2)
      // In line with the time, which has the same space before it.
      else symbols.placeRelative(8.dp.roundToPx(), line + below)
    }
  }
}

/** A symbol for each of the [features] of [alarm], in one row; see [CardHeader]. */
@Composable
private fun FeatureSymbols(alarm: Alarm, features: List<AlarmFeature>, alpha: Float) {
  Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
    features.forEach { feature ->
      val name = when (feature) {
        AlarmFeature.GENTLE_WAKE -> stringResource(R.string.gentle_wake)
        AlarmFeature.CHALLENGE -> stringResource(R.string.challenge)
        AlarmFeature.CAST -> stringResource(R.string.cast_target) + " " + alarm.castDeviceName
        AlarmFeature.WEBHOOKS -> stringResource(R.string.section_webhooks)
        AlarmFeature.OWN_SOUND -> stringResource(R.string.alarm_own_sound)
      }
      Image(painterResource(feature.symbol), name, Modifier.size(19.dp), alpha = alpha)
    }
  }
}

/** Short time until [at], e.g. "in 7 h 23 min"; rounded up so it never says "in 0 min". */
@Composable
private fun ringsInText(now: ZonedDateTime, at: ZonedDateTime): String {
  val total = (Duration.between(now, at).seconds + 59) / 60
  val days = (total / (24 * 60)).toInt()
  val hours = (total / 60 % 24).toInt()
  val minutes = (total % 60).toInt()
  return when {
    days > 0 -> stringResource(R.string.rings_in_days, days, hours)
    hours > 0 -> stringResource(R.string.rings_in_hours, hours, minutes)
    else -> stringResource(R.string.rings_in_minutes, minutes)
  }
}

/** A deleted alarm in its old place: the time struck through, and a way back for a few seconds. */
@Composable
private fun DeletedAlarmCard(alarm: Alarm, is24h: Boolean, onUndo: () -> Unit, modifier: Modifier = Modifier) {
  val (time, suffix) = formatAlarmTime(alarm.hour, alarm.minute, is24h)
  Row(
    modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(20.dp))
      .background(DeleteColor.copy(alpha = 0.22f))
      .padding(start = 20.dp, end = 16.dp, top = 10.dp, bottom = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text(
        time + (suffix?.let { " $it" } ?: ""),
        color = Color.White.copy(alpha = 0.45f), fontSize = 48.sp, fontWeight = FontWeight.Thin,
        textDecoration = TextDecoration.LineThrough,
      )
      Text(stringResource(R.string.alarm_deleted), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.Light)
    }
    OutlinedButton(onClick = onUndo) { Text(stringResource(R.string.undo), color = Color.White) }
  }
}

/** Key of the add card; alarm ids are never negative. */
private const val ADD_KEY = -1

/** An empty alarm card at the bottom of the list; tapping it adds an alarm. */
@Composable
private fun AddAlarmCard(onAdd: () -> Unit, modifier: Modifier = Modifier) {
  val shape = RoundedCornerShape(20.dp)
  Row(
    modifier
      .fillMaxWidth()
      .height(96.dp)
      .clip(shape)
      .background(Color.White.copy(alpha = 0.05f))
      .border(1.5.dp, Color.White.copy(alpha = 0.35f), shape)
      .clickable(onClick = onAdd),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Image(painterResource(R.drawable.ic_add), null, Modifier.size(28.dp))
    Text(
      stringResource(R.string.add_alarm),
      color = Color.White.copy(alpha = 0.85f), fontSize = 18.sp, fontWeight = FontWeight.Light,
      modifier = Modifier.padding(start = 12.dp),
    )
  }
}
