package app.wakora.ui.stopwatch

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.wakora.wakora
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/**
 * Stopwatch state. Times are wall-clock millis, so a running stopwatch survives app restarts
 * (elapsedRealtime would reset on reboot, wall clock only jumps on manual clock changes).
 */
@Serializable
data class StopwatchState(
  val running: Boolean = false,
  /** Time accumulated before the current run. */
  val accumulatedMs: Long = 0,
  /** Start of the current run, valid while [running]. */
  val startedAtMs: Long = 0,
  /** Total elapsed time at each lap press, oldest first. */
  val lapMarks: List<Long> = emptyList(),
) {
  fun elapsed(nowMs: Long): Long = accumulatedMs + if (running) (nowMs - startedAtMs).coerceAtLeast(0) else 0

  fun start(nowMs: Long) = if (running) this else copy(running = true, startedAtMs = nowMs)

  fun pause(nowMs: Long) = if (!running) this else copy(running = false, accumulatedMs = elapsed(nowMs))

  fun lap(nowMs: Long) = if (!running) this else copy(lapMarks = lapMarks + elapsed(nowMs))

  fun reset() = StopwatchState()

  /** Duration of each lap, newest first. */
  fun lapDurations(): List<Long> = lapMarks.mapIndexed { i, mark -> mark - (lapMarks.getOrNull(i - 1) ?: 0L) }.reversed()
}

class StopwatchViewModel(app: Application) : AndroidViewModel(app) {
  private val store = app.wakora.stopwatchStore

  val state: StateFlow<StopwatchState> = store.data.stateIn(viewModelScope, SharingStarted.Eagerly, StopwatchState())

  fun toggle() = update { if (it.running) it.pause(now()) else it.start(now()) }
  fun lap() = update { it.lap(now()) }
  fun reset() = update { it.reset() }

  private fun update(f: (StopwatchState) -> StopwatchState) = viewModelScope.launch { store.updateData(f) }

  private fun now() = System.currentTimeMillis()
}
