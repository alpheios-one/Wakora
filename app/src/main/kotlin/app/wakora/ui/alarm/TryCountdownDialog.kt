package app.wakora.ui.alarm

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import app.wakora.R
import app.wakora.alarm.EarlyCastService
import kotlinx.coroutines.delay

/**
 * While the clock video starts on the cast device before an alarm is tried out: counts down to the
 * ring. Only "Cancel" or back ends it, not a touch beside it. Shows nothing otherwise.
 */
@Composable
fun TryCountdownDialog() {
  val countdown by EarlyCastService.tryCountdown.collectAsState()
  val ringAt = countdown?.ringAt ?: return
  var left by remember(ringAt) { mutableLongStateOf(secondsLeft(ringAt, System.currentTimeMillis())) }
  LaunchedEffect(ringAt) {
    while (true) {
      left = secondsLeft(ringAt, System.currentTimeMillis())
      delay(200L)
    }
  }
  // The screen stays on, so the app is still in front when the alarm starts.
  val view = LocalView.current
  DisposableEffect(view) {
    val before = view.keepScreenOn
    view.keepScreenOn = true
    onDispose { view.keepScreenOn = before }
  }
  AlertDialog(
    onDismissRequest = EarlyCastService::cancelTry,
    properties = DialogProperties(dismissOnClickOutside = false),
    title = { Text(stringResource(R.string.try_loading_title)) },
    text = {
      Column {
        Text(stringResource(R.string.try_loading_countdown, left.toInt()), fontSize = 22.sp)
        Text(stringResource(R.string.try_loading_text), modifier = Modifier.padding(top = 12.dp))
      }
    },
    confirmButton = { TextButton(onClick = EarlyCastService::cancelTry) { Text(stringResource(R.string.cancel)) } },
  )
}

/** Whole seconds from [now] until [ringAt], rounded up; never below zero. */
internal fun secondsLeft(ringAt: Long, now: Long): Long = ((ringAt - now + 999) / 1_000).coerceAtLeast(0)
