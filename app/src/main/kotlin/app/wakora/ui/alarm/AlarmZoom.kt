package app.wakora.ui.alarm

import app.wakora.ui.components.rememberEdgeHaptics
import androidx.compose.ui.input.nestedscroll.nestedScroll
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import app.wakora.R
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.rotate
import app.wakora.data.Alarm
import app.wakora.data.AutomationPreset
import app.wakora.data.WebhookService
import app.wakora.ui.components.AuroraBackground
import app.wakora.ui.components.impulse
import app.wakora.ui.theme.GradientTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * One alarm in full: the card it came from ([from], in root coordinates) zooms up to the whole
 * screen, and back down when closed. Shows the time (tap to set it), the switch and all settings.
 */
@Composable
fun AlarmZoom(
  alarm: Alarm,
  from: Rect?,
  theme: GradientTheme,
  defaultSound: String?,
  /** Gentle Wake sound from the settings; null sounds like the alarm. */
  defaultGentleWakeSound: String?,
  /** Ring duration from the settings, for alarms set to the default; 0 = without a limit. */
  defaultRingMinutes: Int,
  /** Snooze duration from the settings, for alarms set to the default. */
  defaultSnoozeMinutes: Int,
  /** Webhook services from the settings, for webhooks to pick. */
  webhookServices: List<WebhookService>,
  /** Automation presets from the settings, for the alarm to use. */
  automationPresets: List<AutomationPreset>,
  onSavePreset: (AutomationPreset) -> Unit,
  onDeletePreset: (String) -> Unit,
  /** All alarms, to tell which ones use a preset. */
  alarms: List<Alarm>,
  onToggle: (Boolean) -> Unit,
  onPin: (Boolean) -> Unit,
  onEditTime: () -> Unit,
  onSave: (Alarm) -> Unit,
  onDelete: () -> Unit,
  onDuplicate: (Alarm) -> Unit,
  onClosed: () -> Unit,
) {
  val view = LocalView.current
  val scope = rememberCoroutineScope()
  val progress = remember { Animatable(if (from == null) 1f else 0f) }
  LaunchedEffect(Unit) { progress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 380f)) }
  val close: () -> Unit = {
    view.impulse()
    scope.launch {
      progress.animateTo(0f, tween(ZOOM_CLOSE_MS))
      onClosed()
    }
  }
  BackHandler(onBack = close)

  // The window grows from the card's bounds to the full screen. The background inside it keeps the
  // size of the screen and only shows more of itself, so its colours do not stretch and shift.
  AuroraBackground(
    theme,
    motes = false,
    modifier = Modifier.fillMaxSize().drawWithContent {
      val full = Rect(0f, 0f, size.width, size.height)
      val start = from ?: full
      val p = progress.value.coerceIn(0f, 1f)
      val window = Rect(
        lerp(start.left, full.left, p), lerp(start.top, full.top, p),
        lerp(start.right, full.right, p), lerp(start.bottom, full.bottom, p),
      )
      val radius = lerp(20.dp, 0.dp, p).toPx()
      val path = Path().apply { addRoundRect(RoundRect(window, CornerRadius(radius))) }
      clipPath(path) { this@drawWithContent.drawContent() }
    },
  )
  Box(
    Modifier
      .fillMaxSize()
      // The content sits in the growing window.
      .layout { measurable, constraints ->
        val full = Rect(0f, 0f, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val start = from ?: full
        // The spring may overshoot; the card never grows past the screen.
        val p = progress.value.coerceIn(0f, 1f)
        val left = lerp(start.left, full.left, p)
        val top = lerp(start.top, full.top, p)
        val width = lerp(start.width, full.width, p).roundToInt().coerceAtLeast(1)
        val height = lerp(start.height, full.height, p).roundToInt().coerceAtLeast(1)
        val placeable = measurable.measure(Constraints.fixed(width, height))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(left.roundToInt(), top.roundToInt()) }
      }
      .clip(RoundedCornerShape(lerp(20.dp, 0.dp, progress.value.coerceIn(0f, 1f))))
  ) {
    // The content appears once the zoom is mostly done, so nothing is squeezed on the way.
    Column(
      Modifier
        .fillMaxSize()
        .graphicsLayer { alpha = ((progress.value - 0.55f) / 0.45f).coerceIn(0f, 1f) }
        .safeDrawingPadding()
        .nestedScroll(rememberEdgeHaptics())
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
    ) {
      Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = close) { Image(painterResource(R.drawable.ic_chevron_down), stringResource(R.string.back), Modifier.size(28.dp).rotate(90f)) }
        Spacer(Modifier.weight(1f))
        IconButton(
          onClick = {
            view.impulse()
            onPin(!alarm.pinned)
          },
          modifier = Modifier.padding(end = 8.dp),
        ) {
          Image(
            painterResource(if (alarm.pinned) R.drawable.ic_pin_filled else R.drawable.ic_pin),
            stringResource(if (alarm.pinned) R.string.unpin_alarm else R.string.pin_alarm),
            Modifier.size(24.dp),
          )
        }
        Switch(
          checked = alarm.enabled,
          onCheckedChange = {
            view.impulse()
            onToggle(it)
          },
          colors = SwitchDefaults.colors(checkedTrackColor = Color.White.copy(alpha = 0.45f), checkedThumbColor = Color.White),
        )
      }
      val (time, suffix) = formatAlarmTime(alarm.hour, alarm.minute, DateFormat.is24HourFormat(LocalContext.current))
      Row(
        Modifier
          .clip(RoundedCornerShape(16.dp))
          .clickable(onClickLabel = stringResource(R.string.set_time), onClick = onEditTime)
          .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.Bottom,
      ) {
        Text(time, color = Color.White.copy(alpha = if (alarm.enabled) 1f else 0.5f), fontSize = 80.sp, fontWeight = FontWeight.Thin)
        if (suffix != null) Text(suffix, color = Color.White, fontSize = 22.sp, modifier = Modifier.padding(start = 6.dp, bottom = 16.dp))
      }
      Spacer(Modifier.height(8.dp))
      AlarmSettingsPanel(alarm, defaultSound, defaultGentleWakeSound, onSave = onSave, onDelete = onDelete, pageColors = theme.colors, onDuplicate = onDuplicate, defaultRingMinutes = defaultRingMinutes, defaultSnoozeMinutes = defaultSnoozeMinutes, webhookServices = webhookServices, automationPresets = automationPresets, onSavePreset = onSavePreset, onDeletePreset = onDeletePreset, alarms = alarms)
      Spacer(Modifier.height(32.dp))
    }
  }
}

private const val ZOOM_CLOSE_MS = 220
