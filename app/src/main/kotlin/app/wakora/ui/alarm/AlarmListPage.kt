package app.wakora.ui.alarm

import app.wakora.ui.tour.TourTarget
import app.wakora.ui.tour.TourTargets
import app.wakora.ui.tour.tourTarget

import app.wakora.ui.components.DeleteColor
import app.wakora.ui.components.UNDO_MS
import app.wakora.ui.components.holdToDelete

import android.text.format.DateFormat
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import java.time.ZonedDateTime
import java.time.Duration
import app.wakora.alarm.NextAlarmCalculator
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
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
import app.wakora.ui.components.impulse
import app.wakora.data.Alarm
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
 * the time is set there. Pinned alarms stay fixed above the list and do not scroll with it.
 */
@Composable
fun AlarmListPage(
  alarms: List<Alarm>,
  onToggle: (Alarm, Boolean) -> Unit,
  modifier: Modifier = Modifier,
  onAdd: () -> Unit = {},
  onDelete: (Alarm) -> Unit = {},
  deleted: List<Alarm> = emptyList(),
  onUndo: (Alarm) -> Unit = {},
  onDeletedGone: (Alarm) -> Unit = {},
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
  val (pinned, others) = (alarms + deletedNow).sortedBy { it.hour * 60 + it.minute }.partition { it.pinned }
  val entry: @Composable LazyItemScope.(Alarm) -> Unit = { alarm ->
    if (alarm.id in deletedIds) {
      DeletedAlarmCard(alarm, is24h, onUndo = { onUndo(alarm) }, onGone = { onDeletedGone(alarm) }, modifier = Modifier.animateItem())
    } else {
      AlarmCard(alarm, is24h, now, isNewest = alarm.id == newest, onToggle, onDelete, onOpen, onMoved, tourTargets, Modifier.animateItem())
    }
  }
  BoxWithConstraints(modifier.fillMaxSize()) {
    val pinnedMaxHeight = maxHeight * PINNED_MAX_SHARE
    Column(Modifier.fillMaxSize()) {
      // Pinned alarms stay put above the others; when they need more than their share, they scroll there.
      if (pinned.isNotEmpty()) {
        LazyColumn(
          Modifier.fillMaxWidth().heightIn(max = pinnedMaxHeight),
          contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(pinned, key = { it.id }) { entry(it) }
        }
      }
      // Reversed layout: the first item sits at the bottom and the list starts scrolled to the bottom.
      LazyColumn(
        Modifier.fillMaxWidth().weight(1f),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = if (pinned.isEmpty()) 24.dp else 0.dp, bottom = 24.dp),
        reverseLayout = true,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
      ) {
        item(key = ADD_KEY) { AddAlarmCard(onAdd, Modifier.animateItem().tourTarget(TourTarget.ADD_ALARM, tourTargets)) }
        items(others.asReversed(), key = { it.id }) { entry(it) }
      }
    }
  }
}

/** Pinned alarms take at most this share of the page's height, so the others stay in reach. */
private const val PINNED_MAX_SHARE = 0.5f

/** One alarm of the list: time, switch and a summary; a tap opens it, holding it deletes it. */
@Composable
private fun AlarmCard(
  alarm: Alarm,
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
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
      Row(
        Modifier.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.Bottom,
      ) {
        Text(time, color = Color.White.copy(alpha = alpha), fontSize = 48.sp, fontWeight = FontWeight.Thin)
        if (suffix != null) Text(suffix, color = Color.White.copy(alpha = alpha), fontSize = 16.sp, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
      }
      Spacer(Modifier.weight(1f))
      if (alarm.pinned) {
        Image(painterResource(R.drawable.ic_pin_filled), stringResource(R.string.alarm_pinned), Modifier.padding(end = 12.dp).size(18.dp), alpha = 0.75f * alpha)
      }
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

/** How long a deleted alarm can be brought back from its place in the list. */

/** A deleted alarm in its old place: the time struck through, and a way back for a few seconds. */
@Composable
private fun DeletedAlarmCard(alarm: Alarm, is24h: Boolean, onUndo: () -> Unit, onGone: () -> Unit, modifier: Modifier = Modifier) {
  val gone by rememberUpdatedState(onGone)
  LaunchedEffect(alarm.id) {
    delay(UNDO_MS)
    gone()
  }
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
