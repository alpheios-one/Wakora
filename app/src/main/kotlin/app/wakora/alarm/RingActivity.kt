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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import app.wakora.ui.theme.GradientTheme
import app.wakora.wakora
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
      // The screen takes the theme of the alarm's page; nothing is drawn until the settings are read.
      val settings by wakora.settings.settings.collectAsState(initial = null)
      val appSettings = settings
      val ringing = state
      if (appSettings != null && ringing != null) {
        val theme = ringTheme(appSettings, ringing.alarm.id)
        if (solving && ringing.mode == AlarmRingService.Mode.RING) {
          RingBackground(theme) {
            ChallengeScreen(
              challenge = ringing.alarm.challenge,
              onSolved = { AlarmRingService.dismiss(this) },
              onBack = { solving = false },
            )
          }
        } else {
          RingScreen(
            ringing,
            theme,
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
private fun RingBackground(theme: GradientTheme, content: @Composable () -> Unit) {
  Box(
    Modifier
      .fillMaxSize()
      .background(Brush.verticalGradient(theme.colors))
      .safeDrawingPadding()
  ) { content() }
}

@Composable
private fun RingScreen(state: RingingState, theme: GradientTheme, onSnooze: () -> Unit, onDismiss: () -> Unit) = RingBackground(theme) {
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
      if (state.mode == AlarmRingService.Mode.RING && state.alarm.id != AlarmScheduler.TIMER_ALARM_ID && !state.snoozeOff) {
        OutlinedButton(
          onClick = onSnooze,
          modifier = Modifier.heightIn(min = 56.dp),
          border = BorderStroke(2.dp, Color.White),
          colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0x66000000), contentColor = Color.White),
        ) { Text(stringResource(R.string.snooze), fontSize = 18.sp) }
      }
      Button(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 56.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = darkestColor(theme)),
      ) {
        // Gentle Wake only skips the soft sound; the alarm still rings.
        val label = if (state.mode == AlarmRingService.Mode.GENTLE_WAKE) R.string.gentle_wake_skip else R.string.dismiss
        Text(stringResource(label), fontSize = 18.sp, fontWeight = FontWeight.Medium)
      }
    }
  }
}
