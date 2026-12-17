package app.wakora.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Mp3FramesTest {
  /** MPEG 1 layer III, 128 kbit/s, 44.1 kHz, no padding: 417 bytes per frame. */
  private fun frame(fill: Byte = 0x11): ByteArray =
    ByteArray(417) { fill }.also { it[0] = 0xFF.toByte(); it[1] = 0xFB.toByte(); it[2] = 0x90.toByte(); it[3] = 0x64 }

  @Test fun frameLength() = assertEquals(417, Mp3Frames.frameLength(frame(), 0))

  @Test fun skipsTextTagsAndInfoFrame() {
    val text = "ffmpeg version x\n".toByteArray()
    val info = frame().also { "Info".toByteArray().copyInto(it, 36) }
    val audio = frame() + frame() + frame()
    val tail = "TAG".toByteArray() + ByteArray(125)
    val data = text + info + audio + tail
    val range = Mp3Frames.audioRange(data)!!
    assertEquals(text.size + info.size, range.first)
    assertEquals(text.size + info.size + audio.size - 1, range.last)
  }

  @Test fun noAudio() = assertNull(Mp3Frames.audioRange("just text, no sound".toByteArray()))
}
