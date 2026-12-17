package app.wakora.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * A slider for a plain value, on the state-based Material slider. [value] set from outside is
 * followed; every move is reported through [onValueChange].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ValueSlider(
  value: Float,
  onValueChange: (Float) -> Unit,
  valueRange: ClosedFloatingPointRange<Float>,
  modifier: Modifier = Modifier,
  steps: Int = 0,
) {
  val state = remember(valueRange, steps) { SliderState(value, steps, valueRange) }
  LaunchedEffect(value) { if (state.value != value) state.value = value }
  Slider(
    state = state,
    modifier = modifier,
    onValueChange = {
      state.value = it
      onValueChange(it)
    },
  )
}
