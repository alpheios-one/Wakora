package app.wakora.ui.timer

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.wakora.wakora
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** Countdown timer. While running, [endAtMs] (wall clock) is the source of truth. */
@Serializable
data class TimerState(
  /** Set duration; restored after the timer ends or is reset. */
  val durationMs: Long = DEFAULT_MS,
  val running: Boolean = false,
  val endAtMs: Long = 0,
  /** Remaining time while paused. */
  val pausedRemainingMs: Long = 0,
) {
  val paused: Boolean get() = !running && pausedRemainingMs > 0

  fun remaining(nowMs: Long): Long = when {
    running -> (endAtMs - nowMs).coerceAtLeast(0)
    paused -> pausedRemainingMs
    else -> durationMs
  }

  fun setDuration(ms: Long) = if (running || paused) this else copy(durationMs = ms.coerceIn(0, MAX_MS))

  fun adjust(deltaMs: Long, nowMs: Long): TimerState = when {
    running -> copy(endAtMs = (endAtMs + deltaMs).coerceAtLeast(nowMs))
    paused -> copy(pausedRemainingMs = (pausedRemainingMs + deltaMs).coerceIn(0, MAX_MS))
    else -> setDuration(durationMs + deltaMs)
  }

  fun start(nowMs: Long): TimerState {
    val ms = remaining(nowMs)
    return if (running || ms <= 0) this else copy(running = true, endAtMs = nowMs + ms, pausedRemainingMs = 0)
  }

  fun pause(nowMs: Long) = if (!running) this else copy(running = false, pausedRemainingMs = remaining(nowMs).coerceAtLeast(1))

  fun reset() = copy(running = false, endAtMs = 0, pausedRemainingMs = 0)

  companion object {
    const val MAX_MS = 24 * 60 * 60_000L
    /** Duration of a new timer, and what Reset returns to while the timer is idle. */
    const val DEFAULT_MS = 0L
  }
}

class TimerViewModel(app: Application) : AndroidViewModel(app) {
  private val wakora = app.wakora
  private val store = wakora.timerStore

  val state: StateFlow<TimerState> = store.data.stateIn(viewModelScope, SharingStarted.Eagerly, TimerState())

  fun setDuration(ms: Long) = update { it.setDuration(ms) }
  fun adjust(deltaMs: Long) = update { it.adjust(deltaMs, now()) }
  fun toggle() = update { if (it.running) it.pause(now()) else it.start(now()) }
  fun reset() = update { it.reset() }

  private fun update(f: (TimerState) -> TimerState) = viewModelScope.launch {
    val next = store.updateData(f)
    // Keep the system alarm in sync with the stored end time.
    if (next.running) wakora.scheduler.scheduleTimer(next.endAtMs) else wakora.scheduler.cancelTimer()
  }

  private fun now() = System.currentTimeMillis()
}
