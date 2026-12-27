package app.wakora.cast.video

import java.io.ByteArrayOutputStream

/**
 * Writes H.264 video (Annex B) and AAC audio (ADTS) as MPEG transport stream and cuts it into HLS
 * segments at key frames, each at least [segmentSeconds] long. Every segment starts with the program
 * tables, so it plays on its own. Times are in 90 kHz ticks. Thread safe.
 */
class TsMuxer(private val segmentSeconds: Double, private val onSegment: (seconds: Double, data: ByteArray) -> Unit) {
  private val continuity = IntArray(0x2000)
  private var current = ByteArrayOutputStream()
  private var segmentStart = -1L

  /** Time of the first picture: position 0 of the stream; -1 before it. */
  @Volatile var firstPts = -1L
    private set

  /** One encoded picture in Annex B; [config] (SPS and PPS) is put in front of key frames. */
  @Synchronized fun video(frame: ByteArray, pts: Long, keyFrame: Boolean, config: ByteArray?) {
    if (keyFrame) {
      if (segmentStart >= 0 && (pts - segmentStart) / 90_000.0 >= segmentSeconds) {
        onSegment((pts - segmentStart) / 90_000.0, current.toByteArray())
        current = ByteArrayOutputStream()
        segmentStart = -1
      }
      if (segmentStart < 0) {
        segmentStart = pts
        if (firstPts < 0) firstPts = pts
        tables()
      }
    }
    if (segmentStart < 0) return // nothing before the first key frame
    val payload = ByteArrayOutputStream()
    payload.write(ACCESS_UNIT_DELIMITER)
    if (keyFrame && config != null) payload.write(config)
    payload.write(frame)
    packets(VIDEO_PID, pes(0xE0, payload.toByteArray(), pts, bounded = false), pcr = pts, randomAccess = keyFrame)
  }

  /** One AAC frame without header; the ADTS header is added here. */
  @Synchronized fun audio(aac: ByteArray, pts: Long) {
    if (segmentStart < 0) return
    packets(AUDIO_PID, pes(0xC0, adts(aac.size) + aac, pts, bounded = true), pcr = null, randomAccess = false)
  }

  private fun tables() {
    val pat = byteArrayOf(0x00, 0xB0.toByte(), 0x0D, 0x00, 0x01, 0xC1.toByte(), 0x00, 0x00,
      0x00, 0x01, (0xE0 or (PMT_PID shr 8)).toByte(), (PMT_PID and 0xFF).toByte())
    val pmt = byteArrayOf(0x02, 0xB0.toByte(), 0x17, 0x00, 0x01, 0xC1.toByte(), 0x00, 0x00,
      (0xE0 or (VIDEO_PID shr 8)).toByte(), (VIDEO_PID and 0xFF).toByte(), 0xF0.toByte(), 0x00,
      0x1B, (0xE0 or (VIDEO_PID shr 8)).toByte(), (VIDEO_PID and 0xFF).toByte(), 0xF0.toByte(), 0x00,
      0x0F, (0xE0 or (AUDIO_PID shr 8)).toByte(), (AUDIO_PID and 0xFF).toByte(), 0xF0.toByte(), 0x00)
    packets(0, byteArrayOf(0) + pat + crc(pat), pcr = null, randomAccess = false)
    packets(PMT_PID, byteArrayOf(0) + pmt + crc(pmt), pcr = null, randomAccess = false)
  }

  /** Splits [payload] into 188-byte packets; the first may carry the clock reference and the key frame mark. */
  private fun packets(pid: Int, payload: ByteArray, pcr: Long?, randomAccess: Boolean) {
    var pos = 0
    var first = true
    while (pos < payload.size) {
      val needField = first && (pcr != null || randomAccess)
      val minField = if (needField) 2 + (if (pcr != null) 6 else 0) else 0
      val remaining = payload.size - pos
      val fieldSize = if (remaining >= 184 - minField) minField else 184 - remaining
      val take = 184 - fieldSize
      val packet = ByteArray(PACKET_SIZE)
      packet[0] = SYNC
      packet[1] = ((if (first) 0x40 else 0) or (pid shr 8)).toByte()
      packet[2] = (pid and 0xFF).toByte()
      packet[3] = ((if (fieldSize > 0) 0x30 else 0x10) or (continuity[pid] and 0x0F)).toByte()
      continuity[pid]++
      if (fieldSize > 0) {
        packet[4] = (fieldSize - 1).toByte()
        if (fieldSize > 1) {
          var flags = 0
          if (needField && randomAccess) flags = flags or 0x40
          if (needField && pcr != null) flags = flags or 0x10
          packet[5] = flags.toByte()
          var at = 6
          if (needField && pcr != null) {
            val b = pcr and 0x1FFFFFFFFL
            packet[6] = (b shr 25).toByte(); packet[7] = (b shr 17).toByte(); packet[8] = (b shr 9).toByte()
            packet[9] = (b shr 1).toByte(); packet[10] = (((b and 1) shl 7) or 0x7E).toByte(); packet[11] = 0
            at = 12
          }
          while (at < 4 + fieldSize) packet[at++] = 0xFF.toByte()
        }
      }
      System.arraycopy(payload, pos, packet, 4 + fieldSize, take)
      pos += take
      first = false
      current.write(packet)
    }
  }

  companion object {
    const val PACKET_SIZE = 188
    const val SYNC: Byte = 0x47
    const val PMT_PID = 0x1000
    const val VIDEO_PID = 0x100
    const val AUDIO_PID = 0x101
    private val ACCESS_UNIT_DELIMITER = byteArrayOf(0, 0, 0, 1, 0x09, 0xF0.toByte())

    /** PES packet with a presentation time; [bounded] gives its length (audio), video stays open. */
    fun pes(streamId: Int, data: ByteArray, pts: Long, bounded: Boolean): ByteArray {
      val length = if (bounded) data.size + 8 else 0
      val p = pts and 0x1FFFFFFFFL
      val header = byteArrayOf(0, 0, 1, streamId.toByte(), (length shr 8).toByte(), length.toByte(),
        0x80.toByte(), 0x80.toByte(), 5,
        (0x21L or ((p shr 29) and 0x0E)).toByte(), (p shr 22).toByte(), ((p shr 14) or 1).toByte(),
        (p shr 7).toByte(), ((p shl 1) or 1).toByte())
      return header + data
    }

    /** ADTS header for an AAC LC frame of [size] bytes, 44.1 kHz, stereo. */
    fun adts(size: Int): ByteArray {
      val len = size + 7
      val profile = 1 // AAC LC
      val rate = 4 // 44100 Hz
      val channels = 2
      return byteArrayOf(0xFF.toByte(), 0xF1.toByte(),
        ((profile shl 6) or (rate shl 2) or (channels shr 2)).toByte(),
        (((channels and 3) shl 6) or (len shr 11)).toByte(),
        ((len shr 3) and 0xFF).toByte(),
        (((len and 7) shl 5) or 0x1F).toByte(), 0xFC.toByte())
    }

    /** CRC-32 of MPEG-2 program tables. */
    fun crc(data: ByteArray): ByteArray {
      var c = -1
      for (b in data) {
        c = c xor ((b.toInt() and 0xFF) shl 24)
        repeat(8) { c = if (c and 0x80000000.toInt() != 0) (c shl 1) xor 0x04C11DB7 else c shl 1 }
      }
      return byteArrayOf((c ushr 24).toByte(), (c ushr 16).toByte(), (c ushr 8).toByte(), c.toByte())
    }
  }
}
