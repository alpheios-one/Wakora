package app.wakora.cast

import android.content.ContentResolver
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.webkit.MimeTypeMap
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * Serves one alarm sound to a cast device in the home network, from the phone itself: a file or
 * sound of the phone as it is, a radio stream passed on as it arrives. Only the path with a random
 * token answers; the server lives as long as one alarm rings.
 */
class LocalAudioServer private constructor(
  private val context: Context,
  private val source: Uri,
  address: InetAddress,
) : Closeable {

  private val token = UUID.randomUUID().toString()
  private val socket = ServerSocket(0, 8, address)
  private val streaming = source.scheme == "http" || source.scheme == "https"

  /** Address the cast device loads. */
  val url: String = "http://${address.hostAddress}:${socket.localPort}/$token"

  /** For a stream: when data last went out (elapsed realtime); shows a stream that hangs. */
  val lastDataAt = AtomicLong(SystemClock.elapsedRealtime())

  /** Content type of the sound, known before the device asks. */
  val contentType: String = if (streaming) "audio/mpeg" else typeOf(source)

  init {
    thread(name = "LocalAudioServer", isDaemon = true) {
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
        if (parts.size < 2 || parts[1].substringBefore('?') != "/$token") {
          out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
          return
        }
        val head = parts[0] == "HEAD"
        if (streaming) relayStream(out, head) else sendLocal(out, head)
      } catch (e: IOException) {
        Log.i(TAG, "Client gone: ${e.message}")
      }
    }
  }

  /**
   * A sound of the phone as an endless stream: the device plays it on and on without relying on its
   * own repeat. MP3 frames can simply follow each other; a WAV file keeps one header and repeats its
   * samples. The loop ends when the device closes the connection.
   */
  private fun sendLocal(out: OutputStream, head: Boolean) {
    out.write("HTTP/1.1 200 OK\r\nContent-Type: $contentType\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n".toByteArray())
    out.flush()
    if (head) return
    val wavDataAt = wavDataOffset()
    // MP3: only the plain audio frames, again and again (no text, tags or length header in between).
    if (wavDataAt == null && contentType == "audio/mpeg") {
      val data = openSource().use { it.readBytes() }
      val range = Mp3Frames.audioRange(data)
      if (range != null) {
        while (true) {
          // In small pieces: the device reads at its playing speed, and each piece shows it still does.
          var at = range.first
          while (at <= range.last) {
            val n = minOf(16 * 1024, range.last - at + 1)
            out.write(data, at, n)
            at += n
            lastDataAt.set(SystemClock.elapsedRealtime())
          }
          out.flush()
        }
      }
    }
    if (wavDataAt != null) {
      // The header once, with the size of the data as large as it can be.
      val header = openSource().use { it.readNBytesCompat(wavDataAt) }
      putIntLe(header, 4, Int.MAX_VALUE - 8)
      putIntLe(header, wavDataAt - 4, Int.MAX_VALUE - wavDataAt)
      out.write(header)
    }
    val buffer = ByteArray(16 * 1024)
    while (true) {
      var sent = 0L
      openSource().use { input ->
        if (wavDataAt != null) input.skipFully(wavDataAt.toLong())
        while (true) {
          val n = input.read(buffer)
          if (n < 0) break
          out.write(buffer, 0, n)
          sent += n
          lastDataAt.set(SystemClock.elapsedRealtime())
        }
      }
      out.flush()
      if (sent == 0L) throw IOException("empty sound")
    }
  }

  private fun openSource(): InputStream = context.contentResolver.openInputStream(source) ?: throw IOException("cannot open $source")

  /** Where the samples of a WAV file start, or null if it is no WAV file. */
  private fun wavDataOffset(): Int? = try {
    val head = openSource().use { it.readNBytesCompat(4096) }
    if (head.size < 12 || String(head, 0, 4, Charsets.US_ASCII) != "RIFF" || String(head, 8, 4, Charsets.US_ASCII) != "WAVE") null
    else {
      var at = 12
      var found: Int? = null
      while (at + 8 <= head.size) {
        val id = String(head, at, 4, Charsets.US_ASCII)
        val size = (head[at + 4].toInt() and 0xFF) or ((head[at + 5].toInt() and 0xFF) shl 8) or
          ((head[at + 6].toInt() and 0xFF) shl 16) or ((head[at + 7].toInt() and 0xFF) shl 24)
        if (id == "data") { found = at + 8; break }
        at += 8 + size + (size and 1)
      }
      found
    }
  } catch (_: IOException) { null }

  private fun putIntLe(bytes: ByteArray, at: Int, value: Int) {
    for (i in 0..3) bytes[at + i] = (value ushr (8 * i)).toByte()
  }

  private fun InputStream.readNBytesCompat(n: Int): ByteArray {
    val out = ByteArray(n)
    var got = 0
    while (got < n) { val r = read(out, got, n - got); if (r < 0) break; got += r }
    return out.copyOf(got)
  }

  private fun InputStream.skipFully(n: Long) {
    var left = n
    while (left > 0) { val s = skip(left); if (s <= 0) { if (read() < 0) return; left-- } else left -= s }
  }

  private fun relayStream(out: OutputStream, head: Boolean) {
    val conn = open(URL(source.toString()))
    try {
      val type = conn.contentType?.takeIf { it.startsWith("audio/") } ?: contentType
      out.write("HTTP/1.1 200 OK\r\nContent-Type: $type\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n".toByteArray())
      out.flush()
      if (head) return
      val buffer = ByteArray(16 * 1024)
      conn.inputStream.use { input ->
        while (true) {
          val n = input.read(buffer)
          if (n < 0) break
          out.write(buffer, 0, n)
          out.flush()
          lastDataAt.set(SystemClock.elapsedRealtime())
        }
      }
    } finally {
      conn.disconnect()
    }
  }

  /** Opens the stream, following redirects also between http and https (stations move a lot). */
  private fun open(url: URL, hops: Int = 0): HttpURLConnection {
    val conn = url.openConnection() as HttpURLConnection
    conn.instanceFollowRedirects = false
    conn.connectTimeout = TIMEOUT_MS
    conn.readTimeout = TIMEOUT_MS
    conn.setRequestProperty("User-Agent", "Wakora")
    val code = conn.responseCode
    if (code in 300..399 && hops < 5) {
      val next = conn.getHeaderField("Location") ?: throw IOException("redirect without target")
      conn.disconnect()
      return open(URL(url, next), hops + 1)
    }
    if (code !in 200..299) {
      conn.disconnect()
      throw IOException("stream answered $code")
    }
    return conn
  }

  private fun typeOf(uri: Uri): String {
    val byResolver = if (uri.scheme == ContentResolver.SCHEME_CONTENT) context.contentResolver.getType(uri) else null
    val extension = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
    // The sounds shipped with the app are MP3 or WAV; their resource URIs have no extension, so the file itself tells.
    val byName = if (uri.scheme == ContentResolver.SCHEME_ANDROID_RESOURCE) (if (wavDataOffset() != null) "audio/wav" else "audio/mpeg") else MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
    return byResolver ?: byName ?: "audio/mpeg"
  }

  override fun close() {
    try { socket.close() } catch (_: IOException) { }
  }

  companion object {
    private const val TAG = "LocalAudioServer"
    private const val TIMEOUT_MS = 8_000

    /** A server for [source] on the phone's address in the Wi-Fi or Ethernet network, or null if there is none. */
    fun start(context: Context, source: Uri): LocalAudioServer? {
      val address = homeNetworkAddress(context) ?: return null
      return try { LocalAudioServer(context, source, address) } catch (e: IOException) {
        Log.w(TAG, "Cannot start", e)
        null
      }
    }

    /** IPv4 address of the phone in its current Wi-Fi or Ethernet network. */
    fun homeNetworkAddress(context: Context): InetAddress? {
      val cm = context.getSystemService(ConnectivityManager::class.java)
      val network = cm.activeNetwork ?: return null
      val caps = cm.getNetworkCapabilities(network) ?: return null
      if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return null
      return cm.getLinkProperties(network)?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
    }
  }
}
