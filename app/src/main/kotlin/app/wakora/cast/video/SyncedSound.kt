package app.wakora.cast.video

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import app.wakora.diagnostics.EventLog
import kotlin.concurrent.thread
import kotlin.math.abs

/** The last seconds of the sound under the clock video, by frame number since the sound encoder began. Thread safe. */
class SoundHistory(seconds: Int = 30) {
  private val data = ByteArray(seconds * Resampler.OUT_RATE * Resampler.FRAME_BYTES)
  private val capacity = data.size / Resampler.FRAME_BYTES
  /** When frame 0 belongs in the video (System.nanoTime); 0 before the first sound. */
  @Volatile var startNs = 0L
  private var newest = 0L

  /** Adds [piece], whose first frame is [frame]; the frames follow each other. */
  @Synchronized fun add(frame: Long, piece: ByteArray) {
    var at = (frame % capacity).toInt() * Resampler.FRAME_BYTES
    for (b in piece) {
      data[at] = b
      if (++at == data.size) at = 0
    }
    newest = frame + piece.size / Resampler.FRAME_BYTES
  }

  /** Copies the frames from [frame] on into [into]; false if they are not all there (any more, or yet). */
  @Synchronized fun copy(frame: Long, into: ByteArray): Boolean {
    val frames = into.size / Resampler.FRAME_BYTES
    if (frame < 0 || frame + frames > newest || frame < newest - capacity) return false
    var at = (frame % capacity).toInt() * Resampler.FRAME_BYTES
    for (i in into.indices) {
      into[i] = data[at]
      if (++at == data.size) at = 0
    }
    return true
  }
}

/**
 * How far a cast device plays behind the phone, from its position reports. A single report is off by
 * the way over the network, so the middle one of the last few counts; when the device had to load,
 * the delay really changes, which several reports in a row show.
 */
class DelayMeter {
  private val reports = ArrayDeque<Long>()

  /** The delay in milliseconds; null before there are enough reports. */
  @Volatile var delayMs: Long? = null
    private set

  /** Lowest and highest of the reports that count now, for the log. */
  val spread: String get() = "${reports.minOrNull()} to ${reports.maxOrNull()} ms, ${reports.size} of them"

  fun report(ms: Long) {
    val now = delayMs
    reports.addLast(ms)
    while (reports.size > KEPT) reports.removeFirst()
    val last = reports.takeLast(ENOUGH)
    if (now != null && last.size == ENOUGH && last.all { abs(it - now) > JUMP_MS } && last.max() - last.min() < JUMP_MS) {
      reports.clear()
      reports.addAll(last)
    }
    if (reports.size >= ENOUGH) delayMs = reports.sorted()[reports.size / 2]
  }

  private companion object {
    const val KEPT = 11
    const val ENOUGH = 3
    const val JUMP_MS = 120L
  }
}

/**
 * Plays the sound of the clock video on the phone too, as much later as the cast device plays it, so
 * both sound together. The phone's own output is measured with the time stamps of its audio track.
 * [onLost] runs once on the main thread when that does not work (any more): the phone then has to
 * play the sound by itself.
 */
class SyncedSound(private val history: SoundHistory, private val delayMs: () -> Long?, private val onLost: () -> Unit) {
  @Volatile private var running = true
  @Volatile var volume = 1f
    set(value) {
      field = value
      try { track?.setVolume(value) } catch (_: IllegalStateException) { }
    }
  @Volatile private var track: AudioTrack? = null

  fun start() {
    thread(name = "SyncedSound", isDaemon = true) {
      val reason = try { play() } catch (e: Exception) { "error: ${e.message}" }
      if (running) {
        EventLog.w(TAG, "The phone no longer plays in step with the cast device ($reason)")
        Handler(Looper.getMainLooper()).post { if (running) onLost() }
      }
    }
  }

  /** Plays until released; returns why it could not go on. */
  private fun play(): String {
    val rate = Resampler.OUT_RATE
    val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
    val t = AudioTrack.Builder()
      .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
      .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
      .setBufferSizeInBytes(maxOf(min, rate * Resampler.FRAME_BYTES / 5))
      .setTransferMode(AudioTrack.MODE_STREAM)
      .build()
    track = t
    try {
      t.setVolume(volume)
      t.play()
      val chunk = ByteArray(CHUNK_FRAMES * Resampler.FRAME_BYTES)
      val stamp = AudioTimestamp()
      var written = 0L
      /** Frame of the history that is written next; -1 until the first time stamp. */
      var next = -1L
      var checkAt = 0L
      /** The time stamps are rough while the track starts: the second look corrects finely, once. */
      var fine = true
      var goodAt = System.nanoTime()
      while (running) {
        val now = System.nanoTime()
        if (now >= checkAt && t.getTimestamp(stamp) && stamp.framePosition > 0) {
          delayMs()?.let { delay ->
            // The next frame is heard once everything written before it has played.
            val heardAt = stamp.nanoTime + (written - stamp.framePosition) * 1_000_000_000L / rate
            val wanted = (heardAt - delay * 1_000_000L - history.startNs) * rate / 1_000_000_000L
            val off = (next - wanted) * 1000 / rate
            if (next < 0 || abs(off) > (if (fine) FINE_MS else ALLOWED_MS)) {
              fine = next < 0
              EventLog.i(TAG, if (next < 0) "The phone plays in step with the cast device, $delay ms behind the video" else "Back in step: was $off ms off, now $delay ms behind the video")
              if (next >= 0 && history.copy(next, chunk)) {
                fade(chunk, out = true)
                written += write(t, chunk)
                next = wanted + CHUNK_FRAMES
              } else {
                next = wanted
              }
              if (history.copy(next, chunk)) {
                fade(chunk, out = false)
                written += write(t, chunk)
                next += CHUNK_FRAMES
                goodAt = now
              }
              // What is written already must play out before the next look makes sense.
              checkAt = now + 2_000_000_000L
            } else {
              fine = false
              checkAt = now + 1_000_000_000L
            }
          }
        }
        if (next >= 0 && history.copy(next, chunk)) goodAt = now else chunk.fill(0)
        if (now - goodAt > LOST_NS) return "no sound for ${LOST_NS / 1_000_000_000L} s"
        written += write(t, chunk)
        if (next >= 0) next += CHUNK_FRAMES
      }
      return "ended"
    } finally {
      track = null
      try { t.pause(); t.flush() } catch (_: IllegalStateException) { }
      t.release()
    }
  }

  private fun write(t: AudioTrack, chunk: ByteArray): Int {
    val n = t.write(chunk, 0, chunk.size)
    if (n < 0) throw IllegalStateException("audio track refused the sound ($n)")
    return n / Resampler.FRAME_BYTES
  }

  /** Lets the sound of [chunk] fade, so a jump makes no click. */
  private fun fade(chunk: ByteArray, out: Boolean) {
    for (i in 0 until chunk.size / 2) {
      val frame = i / 2
      val part = if (out) CHUNK_FRAMES - 1 - frame else frame
      val s = ((chunk[2 * i].toInt() and 0xFF) or (chunk[2 * i + 1].toInt() shl 8)) * part / CHUNK_FRAMES
      chunk[2 * i] = s.toByte()
      chunk[2 * i + 1] = (s shr 8).toByte()
    }
  }

  fun release() {
    running = false
  }

  private companion object {
    const val TAG = "SyncedSound"
    /** Ten milliseconds. */
    const val CHUNK_FRAMES = 441
    /** Off by more than this, the phone jumps back into step. */
    const val ALLOWED_MS = 25L
    const val FINE_MS = 8L
    const val LOST_NS = 3_000_000_000L
  }
}
