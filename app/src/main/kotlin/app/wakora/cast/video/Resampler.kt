package app.wakora.cast.video

/**
 * Turns PCM of any rate and channel count into 16-bit stereo at [OUT_RATE], the format of the
 * video's sound. Linear interpolation is plenty for an alarm; one instance per source keeps its
 * place between pieces.
 */
class Resampler(private val inRate: Int, private val inChannels: Int) {
  private val step = inRate.toDouble() / OUT_RATE
  /** Position of the next output frame, in input frames, relative to the start of the next piece. */
  private var pos = 0.0
  private var lastLeft = 0
  private var lastRight = 0

  /** Converts 16-bit samples ([samples] interleaved, [count] of them) into stereo bytes, little endian. */
  fun convert(samples: ShortArray, count: Int): ByteArray {
    if (inChannels <= 0 || inRate <= 0) return ByteArray(0)
    val frames = count / inChannels
    if (frames == 0) return ByteArray(0)
    val bytes = ByteArray((((frames + 1) / step).toInt() + 2) * FRAME_BYTES)
    var n = 0
    fun left(i: Int): Int = if (i < 0) lastLeft else samples[i * inChannels].toInt()
    fun right(i: Int): Int = if (i < 0) lastRight else samples[i * inChannels + if (inChannels > 1) 1 else 0].toInt()
    fun put(v: Double) {
      val s = v.toInt().coerceIn(-32768, 32767)
      bytes[n++] = s.toByte()
      bytes[n++] = (s shr 8).toByte()
    }
    // The last frame of the previous piece counts as index -1, so pieces join without a click.
    while (pos <= frames - 1 && n + FRAME_BYTES <= bytes.size) {
      val i = kotlin.math.floor(pos).toInt()
      val f = pos - i
      val b = (i + 1).coerceAtMost(frames - 1)
      put(left(i) + (left(b) - left(i)) * f)
      put(right(i) + (right(b) - right(i)) * f)
      pos += step
    }
    lastLeft = left(frames - 1)
    lastRight = right(frames - 1)
    pos -= frames
    return bytes.copyOf(n)
  }

  companion object {
    const val OUT_RATE = 44_100
    /** Bytes of one output frame: two channels of 16 bits. */
    const val FRAME_BYTES = 4
  }
}
