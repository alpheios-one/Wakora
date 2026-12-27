package app.wakora.cast.video

import android.os.BatteryManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class ClockVideoPartsTest {

  // Plugged in or not: what counts is the charger, whatever the battery does.

  @Test fun noChargerIsNotPluggedIn() = assertNull(PhonePower.sourceOf(0))

  @Test fun everyKindOfChargerCounts() {
    assertEquals("USB", PhonePower.sourceOf(BatteryManager.BATTERY_PLUGGED_USB))
    assertEquals("power adapter", PhonePower.sourceOf(BatteryManager.BATTERY_PLUGGED_AC))
    assertEquals("wireless charger", PhonePower.sourceOf(BatteryManager.BATTERY_PLUGGED_WIRELESS))
    assertEquals("dock", PhonePower.sourceOf(8))
  }

  // Transport stream.

  /** All segments the muxer wrote, as they came out. */
  private fun mux(block: TsMuxer.() -> Unit): List<ByteArray> {
    val out = mutableListOf<ByteArray>()
    TsMuxer(1.0) { _, data -> out.add(data) }.block()
    return out
  }

  private fun frame(size: Int) = ByteArray(size) { 0x55 }

  @Test fun segmentsAreWholePacketsAndStartWithTheTables() {
    val segments = mux {
      video(frame(3000), pts = 90_000, keyFrame = true, config = frame(20))
      audio(frame(300), pts = 90_000)
      video(frame(800), pts = 93_000, keyFrame = false, config = null)
      // One second later a key frame closes the first segment.
      video(frame(3000), pts = 180_000, keyFrame = true, config = frame(20))
    }
    assertEquals(1, segments.size)
    val s = segments.first()
    assertEquals(0, s.size % TsMuxer.PACKET_SIZE)
    for (at in s.indices step TsMuxer.PACKET_SIZE) assertEquals(TsMuxer.SYNC, s[at])
    // First the program association table (PID 0), then the program map (PID 0x1000).
    assertEquals(0, pid(s, 0))
    assertEquals(TsMuxer.PMT_PID, pid(s, TsMuxer.PACKET_SIZE))
    assertEquals(TsMuxer.VIDEO_PID, pid(s, 2 * TsMuxer.PACKET_SIZE))
  }

  @Test fun nothingBeforeTheFirstKeyFrame() {
    val segments = mux {
      video(frame(800), pts = 90_000, keyFrame = false, config = null)
      audio(frame(300), pts = 90_000)
      video(frame(100), pts = 100_000, keyFrame = true, config = null)
      video(frame(100), pts = 190_000, keyFrame = true, config = null)
    }
    // The segment holds the two tables and the key frame at 100'000, one packet each.
    assertEquals(1, segments.size)
    assertEquals(3 * TsMuxer.PACKET_SIZE, segments.first().size)
  }

  @Test fun piecesKeepTheirLengthWhenKeyFramesComeALittleEarly() {
    val lengths = mutableListOf<Double>()
    TsMuxer(ClockEncoder.SEGMENT_SECONDS - ClockEncoder.SEGMENT_TOLERANCE_SECONDS) { seconds, _ -> lengths.add(seconds) }.apply {
      // Key frames every second, some 30 ms early or late.
      repeat(13) { i -> video(frame(100), pts = 90_000L * i + listOf(0L, 2_700L, -2_700L)[i % 3 * (i / 3 % 2)], keyFrame = true, config = null) }
      video(frame(100), pts = 90_000L * 15 - 2_700, keyFrame = true, config = null)
    }
    assertEquals(5, lengths.size)
    for (l in lengths) assertEquals(3.0, l, 0.1)
  }

  @Test fun shortKeyFrameIntervalsJoinIntoOneSegment() {
    val segments = mux {
      video(frame(100), pts = 0, keyFrame = true, config = null)
      video(frame(100), pts = 45_000, keyFrame = true, config = null)
      video(frame(100), pts = 90_000, keyFrame = true, config = null)
    }
    assertEquals(1, segments.size)
  }

  private fun pid(data: ByteArray, at: Int): Int = ((data[at + 1].toInt() and 0x1F) shl 8) or (data[at + 2].toInt() and 0xFF)

  @Test fun crcOfTheStandardProgramTable() {
    // PAT of program 1 with its map on PID 0x1000, as written by common muxers.
    val pat = byteArrayOf(0x00, 0xB0.toByte(), 0x0D, 0x00, 0x01, 0xC1.toByte(), 0x00, 0x00, 0x00, 0x01, 0xF0.toByte(), 0x00)
    assertArrayEquals(byteArrayOf(0x2A, 0xB1.toByte(), 0x04, 0xB2.toByte()), TsMuxer.crc(pat))
  }

  @Test fun adtsHeaderCarriesTheFrameLength() {
    val h = TsMuxer.adts(371)
    assertEquals(7, h.size)
    val length = ((h[3].toInt() and 0x03) shl 11) or ((h[4].toInt() and 0xFF) shl 3) or ((h[5].toInt() and 0xFF) shr 5)
    assertEquals(378, length)
  }

  @Test fun presentationTimeInThePesHeader() {
    val pts = 0x1_2345_6789L
    val h = TsMuxer.pes(0xC0, ByteArray(4), pts, bounded = true)
    val read = ((h[9].toLong() and 0x0E) shl 29) or ((h[10].toLong() and 0xFF) shl 22) or ((h[11].toLong() and 0xFE) shl 14) or
      ((h[12].toLong() and 0xFF) shl 7) or ((h[13].toLong() and 0xFE) shr 1)
    assertEquals(pts, read)
    assertEquals(4 + 8, ((h[4].toInt() and 0xFF) shl 8) or (h[5].toInt() and 0xFF))
  }

  // Playlist.

  @Test fun playlistSlidesAlong() {
    val store = SegmentStore(keep = 4, listed = 3, clock = { 0L })
    repeat(6) { store.add(1.0, ByteArray(1)) }
    val list = store.playlist()
    assertTrue(list.contains("#EXT-X-MEDIA-SEQUENCE:3"))
    assertTrue(list.contains("seg5.ts"))
    assertTrue(!list.contains("seg2.ts"))
    assertTrue(!list.contains("#EXT-X-ENDLIST"))
    assertNull(store.get(1))
    assertEquals(6, store.count())
  }

  @Test fun targetDurationCoversTheLongestSegment() {
    val store = SegmentStore(clock = { 0L })
    store.add(1.4, ByteArray(1))
    assertTrue(store.playlist().contains("#EXT-X-TARGETDURATION:2"))
  }

  @Test fun positionZeroIsTheFirstPieceTheDeviceGot() {
    val store = SegmentStore(keep = 4, listed = 3, clock = { 0L })
    repeat(5) { store.add(3.0, ByteArray(1)) }
    assertEquals(0L, store.zeroMs)
    store.playlist()
    assertEquals(6_000L, store.zeroMs)
    // Later playlists slide along, the position of the device goes on.
    store.add(3.0, ByteArray(1))
    store.playlist()
    assertEquals(6_000L, store.zeroMs)
    store.expectLoad()
    store.playlist()
    assertEquals(9_000L, store.zeroMs)
  }

  @Test fun targetDurationNeverShrinks() {
    val store = SegmentStore(keep = 2, listed = 2, clock = { 0L })
    store.add(3.2, ByteArray(1))
    assertTrue(store.playlist().contains("#EXT-X-TARGETDURATION:4"))
    repeat(3) { store.add(2.0, ByteArray(1)) }
    assertTrue(store.playlist().contains("#EXT-X-TARGETDURATION:4"))
  }

  // Sound into 44.1 kHz stereo.

  @Test fun stereoAtTheSameRateStaysTheSame() {
    val r = Resampler(44_100, 2)
    val input = ShortArray(200) { (it * 100).toShort() }
    val out = r.convert(input, input.size)
    assertEquals(input.size * 2, out.size)
    assertEquals(input[10], ((out[21].toInt() shl 8) or (out[20].toInt() and 0xFF)).toShort())
  }

  @Test fun monoBecomesStereo() {
    val out = Resampler(44_100, 1).convert(ShortArray(10) { 1000 }, 10)
    assertEquals(10 * Resampler.FRAME_BYTES, out.size)
    val left = (out[0].toInt() and 0xFF) or (out[1].toInt() shl 8)
    val right = (out[2].toInt() and 0xFF) or (out[3].toInt() shl 8)
    assertEquals(1000, left)
    assertEquals(1000, right)
  }

  @Test fun rateIsConvertedOverManyPieces() {
    val r = Resampler(48_000, 2)
    var frames = 0
    // One second of 48 kHz in pieces of 1024 frames becomes about one second of 44.1 kHz.
    repeat(48_000 / 1024) { frames += r.convert(ShortArray(2048), 2048).size / Resampler.FRAME_BYTES }
    val expected = 48_000 / 1024 * 1024 * 44_100.0 / 48_000
    assertTrue("got $frames, expected about $expected", abs(frames - expected) < 3)
  }

  // Motion of the leaf.

  @Test fun leafFallsAndLands() {
    assertEquals(0.0, FlipClockPainter.angle(0.0), 1e-9)
    assertEquals(PI / 2, FlipClockPainter.angle(0.33), 1e-9)
    assertEquals(PI, FlipClockPainter.angle(1.0), 1e-9)
    assertTrue(FlipClockPainter.angle(0.5) > PI / 2)
  }

  @Test
  fun colours_squeezedIntoVideoRange() {
    // A smart display reads the video as video range: black is 16, white 235.
    assertEquals(0xFF101010.toInt(), FlipClockPainter.tone(0xFF000000.toInt(), videoRange = true))
    assertEquals(0xFFEBEBEB.toInt(), FlipClockPainter.tone(0xFFFFFFFF.toInt(), videoRange = true))
    assertEquals(0xFF2C2E32.toInt(), FlipClockPainter.tone(0xFF212428.toInt(), videoRange = true))
    // A picture keeps its colours.
    assertEquals(0xFF212428.toInt(), FlipClockPainter.tone(0xFF212428.toInt(), videoRange = false))
  }
}
