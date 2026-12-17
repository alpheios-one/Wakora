package app.wakora.cast

/**
 * Finds the plain audio frames of an MP3 file: what comes before (text, ID3 tags, the Xing/Info
 * header frame with the file's length) and an ID3v1 tag at the end are left out. Repeating only
 * these frames gives an endless stream that players take as one continuous sound.
 */
object Mp3Frames {

  /** Start and end (exclusive) of the audio frames in [data], or null if no MPEG audio is found. */
  fun audioRange(data: ByteArray): IntRange? {
    var at = 0
    while (at + 4 <= data.size) {
      val length = frameLength(data, at)
      // A real frame is followed by another one; that rules out stray bytes that look like a header.
      if (length != null && (at + length + 4 > data.size || frameLength(data, at + length) != null)) {
        val start = if (isInfoFrame(data, at, length)) at + length else at
        var end = data.size
        if (end - 128 >= start && data[end - 128] == 'T'.code.toByte() && data[end - 127] == 'A'.code.toByte() && data[end - 126] == 'G'.code.toByte()) end -= 128
        return if (end > start) start until end else null
      }
      at++
    }
    return null
  }

  /** Length of the MPEG audio layer III frame starting at [at], or null if none starts there. */
  internal fun frameLength(data: ByteArray, at: Int): Int? {
    if (at + 4 > data.size) return null
    val b1 = data[at].toInt() and 0xFF
    val b2 = data[at + 1].toInt() and 0xFF
    val b3 = data[at + 2].toInt() and 0xFF
    if (b1 != 0xFF || (b2 and 0xE0) != 0xE0) return null
    val version = (b2 shr 3) and 3 // 0 = MPEG 2.5, 2 = MPEG 2, 3 = MPEG 1
    val layer = (b2 shr 1) and 3 // 1 = layer III
    if (version == 1 || layer != 1) return null
    val bitrateIndex = b3 shr 4
    val rateIndex = (b3 shr 2) and 3
    if (bitrateIndex == 0 || bitrateIndex == 15 || rateIndex == 3) return null
    val padding = (b3 shr 1) and 1
    val mpeg1 = version == 3
    val bitrate = (if (mpeg1) BITRATES_V1 else BITRATES_V2)[bitrateIndex] * 1000
    val rate = when (version) { 3 -> RATES_V1; 2 -> RATES_V2; else -> RATES_V25 }[rateIndex]
    return (if (mpeg1) 144 else 72) * bitrate / rate + padding
  }

  private fun isInfoFrame(data: ByteArray, at: Int, length: Int): Boolean {
    val end = minOf(at + length, data.size)
    val text = String(data, at, end - at, Charsets.ISO_8859_1)
    return "Xing" in text || "Info" in text || "VBRI" in text || "LAME" in text
  }

  private val BITRATES_V1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
  private val BITRATES_V2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
  private val RATES_V1 = intArrayOf(44100, 48000, 32000)
  private val RATES_V2 = intArrayOf(22050, 24000, 16000)
  private val RATES_V25 = intArrayOf(11025, 12000, 8000)
}
