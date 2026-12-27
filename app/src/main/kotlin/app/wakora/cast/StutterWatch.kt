package app.wakora.cast

/**
 * Adds up how long a device did not play within the last [windowMs]. A device with too little of a
 * stream ahead plays a moment, loads, plays a moment: each pause is short, but hardly anything is
 * heard. From [limitMs] in the window that counts as broken. Times in elapsed realtime.
 */
class StutterWatch(private val windowMs: Long = 20_000L, private val limitMs: Long = 6_000L) {
  /** Finished pauses, from when to when. */
  private val pauses = ArrayDeque<LongRange>()
  private var pausedAt: Long? = null

  fun reset() {
    pauses.clear()
    pausedAt = null
  }

  /** What the device reported at [now]. */
  fun report(now: Long, playing: Boolean) {
    val since = pausedAt
    if (!playing) {
      if (since == null) pausedAt = now
    } else if (since != null) {
      pauses.addLast(since..now)
      pausedAt = null
    }
  }

  fun tooMuch(now: Long): Boolean {
    val from = now - windowMs
    while (pauses.isNotEmpty() && pauses.first().last <= from) pauses.removeFirst()
    val open = pausedAt?.let { now - maxOf(it, from) } ?: 0L
    return open + pauses.sumOf { it.last - maxOf(it.first, from) } >= limitMs
  }
}
