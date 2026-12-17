package app.wakora.alarm

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R
import app.wakora.challenge.ChallengeScreen
import app.wakora.data.Challenge
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Full-screen alarm UI, shown over the lock screen. */
class RingActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
      setShowWhenLocked(true)
      setTurnScreenOn(true)
    } else {
      @Suppress("DEPRECATION")
      window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
    }
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

    setContent {
      val state by AlarmRingService.state.collectAsState()
      // Nothing (or nothing anymore) is ringing: close the screen.
      LaunchedEffect(state) { if (state == null) finish() }
      // Back must not silently dismiss an alarm.
      BackHandler {}
      var solving by rememberSaveable { mutableStateOf(false) }
      state?.let { ringing ->
        if (solving && ringing.mode == AlarmRingService.Mode.RING) {
          RingBackground {
            ChallengeScreen(
              challenge = ringing.alarm.challenge,
              onSolved = { AlarmRingService.dismiss(this) },
              onBack = { solving = false },
            )
          }
        } else {
          RingScreen(
            ringing,
            onSnooze = { AlarmRingService.snooze(this) },
            onDismiss = {
              // Gentle Wake can always be stopped; the real alarm may require a challenge.
              if (ringing.mode == AlarmRingService.Mode.RING && ringing.alarm.challenge != Challenge.NONE) solving = true
              else AlarmRingService.dismiss(this)
            },
          )
        }
      }
    }
  }
}

@Composable
private fun RingBackground(content: @Composable () -> Unit) {
  Box(
    Modifier
      .fillMaxSize()
      .background(Brush.verticalGradient(listOf(Color(0xFF3B1E6B), Color(0xFFE2531F), Color(0xFFF7A43A))))
      .safeDrawingPadding()
  ) { content() }
}

@Composable
private fun RingScreen(state: RingingState, onSnooze: () -> Unit, onDismiss: () -> Unit) = RingBackground {
  val now = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Text(now, color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.Thin)
    if (state.alarm.label.isNotBlank()) Text(state.alarm.label, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Light)
    Spacer(Modifier.height(64.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
      if (state.mode == AlarmRingService.Mode.RING && state.alarm.id != AlarmScheduler.TIMER_ALARM_ID) {
        OutlinedButton(onClick = onSnooze) { Text(stringResource(R.string.snooze), color = Color.White) }
      }
      OutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.dismiss), color = Color.White) }
    }
  }
}
