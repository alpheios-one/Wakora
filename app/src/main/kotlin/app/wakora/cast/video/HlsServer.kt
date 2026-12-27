package app.wakora.cast.video

import android.os.SystemClock
import android.util.Log
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.math.ceil

/** One finished piece of the live stream. */
class Segment(val sequence: Long, val seconds: Double, val data: ByteArray, /** Where it starts in the whole video. */ val startSeconds: Double = 0.0)

private const val TAG = "HlsServer"

/** The last few segments of a live stream, as HLS wants them: a playlist that slides along. Thread safe. */
class SegmentStore(
  private val keep: Int = 10,
  private val listed: Int = 6,
  private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
  private val segments = ArrayDeque<Segment>()
  private var next = 0L
  private var madeSeconds = 0.0
  private var zeroSeconds = -1.0

  /**
   * Where position 0 of the device lies in the whole video (ms): at the first piece of the first
   * playlist it got. A device connected late does not get the oldest pieces any more.
   */
  val zeroMs: Long @Synchronized get() = (zeroSeconds.coerceAtLeast(0.0) * 1000).toLong()

  /** The device is about to load the stream (anew): its next playlist sets [zeroMs]. */
  @Synchronized fun expectLoad() { zeroSeconds = -1.0 }
  /** The target duration of the playlist only ever grows: HLS does not allow it to change downwards. */
  private var target = 1

  /** When the last segment was added (elapsed realtime); 0 before the first. */
  val lastAddedAt = AtomicLong(0L)

  @Synchronized fun add(seconds: Double, data: ByteArray) {
    segments.addLast(Segment(next++, seconds, data, madeSeconds))
    madeSeconds += seconds
    while (segments.size > keep) segments.removeFirst()
    lastAddedAt.set(clock())
  }

  @Synchronized fun count(): Long = next

  @Synchronized fun get(sequence: Long): Segment? = segments.firstOrNull { it.sequence == sequence }

  @Synchronized fun playlist(): String {
    val shown = segments.toList().takeLast(listed)
    if (zeroSeconds < 0) zeroSeconds = shown.firstOrNull()?.startSeconds ?: -1.0
    target = maxOf(target, ceil(shown.maxOfOrNull { it.seconds } ?: 1.0).toInt())
    return buildString {
      append("#EXTM3U\n#EXT-X-VERSION:3\n")
      append("#EXT-X-TARGETDURATION:$target\n")
      append("#EXT-X-MEDIA-SEQUENCE:${shown.firstOrNull()?.sequence ?: 0}\n")
      for (s in shown) append(String.format(Locale.ROOT, "#EXTINF:%.3f,\nseg%d.ts\n", s.seconds, s.sequence))
    }
  }
}

/**
 * Serves a [SegmentStore] as a live HLS stream in the home network, from the phone. Cast receivers
 * load HLS from another origin, so every answer allows any origin. Only paths under a random token
 * answer. [lastFetchAt] shows whether the device still takes the stream.
 */
class HlsServer(address: InetAddress, private val store: SegmentStore) : Closeable {
  private val token = UUID.randomUUID().toString()
  private val socket = ServerSocket(0, 16, address)

  /** Address of the playlist the cast device loads. */
  val url = "http://${address.hostAddress}:${socket.localPort}/$token/live.m3u8"

  /** When the device last fetched a segment (elapsed realtime); 0 before the first. */
  val lastFetchAt = AtomicLong(0L)

  init {
    thread(name = "HlsServer", isDaemon = true) {
      while (!socket.isClosed) {
        val client = try { socket.accept() } catch (_: IOException) { break }
        thread(isDaemon = true) { serve(client) }
      }
    }
  }

  private fun serve(client: Socket) {
    client.use { s ->
      try {
        val input = s.getInputStream().bufferedReader()
        val request = input.readLine() ?: return
        // Headers are not needed; read them so the client is not cut off mid-request.
        while (true) { val line = input.readLine() ?: break; if (line.isEmpty()) break }
        val parts = request.split(" ")
        val out = s.getOutputStream()
        val method = parts.getOrNull(0) ?: return
        val path = parts.getOrNull(1)?.substringBefore('?') ?: return
        if (method == "OPTIONS") {
          out.write("HTTP/1.1 204 No Content\r\n${CORS}Content-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
          return
        }
        val prefix = "/$token/"
        val name = if (path.startsWith(prefix)) path.removePrefix(prefix) else ""
        val body: ByteArray?
        val type: String
        if (name == "live.m3u8") {
          type = "application/vnd.apple.mpegurl"
          body = store.playlist().toByteArray()
        } else {
          type = "video/mp2t"
          body = name.takeIf { it.startsWith("seg") && it.endsWith(".ts") }
            ?.removePrefix("seg")?.removeSuffix(".ts")?.toLongOrNull()?.let { store.get(it)?.data }
          if (body != null) {
            lastFetchAt.set(SystemClock.elapsedRealtime())
            Log.d(TAG, "Device fetched $name")
          }
        }
        if (body == null) {
          out.write("HTTP/1.1 404 Not Found\r\n${CORS}Content-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
          return
        }
        out.write("HTTP/1.1 200 OK\r\nContent-Type: $type\r\n${CORS}Cache-Control: no-cache\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
        if (method != "HEAD") out.write(body)
        out.flush()
      } catch (e: IOException) {
        Log.i(TAG, "Client gone: ${e.message}")
      }
    }
  }

  override fun close() {
    try { socket.close() } catch (_: IOException) { }
  }

  private companion object {
    const val CORS = "Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: *\r\nAccess-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n"
  }
}
