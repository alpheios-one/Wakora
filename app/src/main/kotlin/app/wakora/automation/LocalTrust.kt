package app.wakora.automation

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import app.wakora.data.LocalTrustMode
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

/**
 * Trust for devices in the home network whose certificate no public authority signed (a smart
 * home hub, say). Only ever for an encrypted connection whose other end is a local address; a
 * server on the internet always gets the full check. See [LocalTrustMode].
 */
object LocalTrust {

  /** What to do with a certificate the usual check refused. */
  sealed interface Decision {
    data object Accept : Decision
    /** Not trusted (yet): [LocalTrustMode.ASK] waits for the user, [LocalTrustMode.OFF] never trusts. */
    data object Refuse : Decision
  }

  /**
   * For a certificate the usual check refused, from [peer] with [fingerprint]: [trusted] is the
   * fingerprint remembered for this device, if any.
   */
  fun decide(mode: LocalTrustMode, peer: InetAddress?, fingerprint: String, trusted: String?): Decision = when {
    peer == null || !isLocal(peer) -> Decision.Refuse
    mode == LocalTrustMode.AUTO -> Decision.Accept
    mode == LocalTrustMode.ASK && fingerprint == trusted -> Decision.Accept
    else -> Decision.Refuse
  }

  /** An address in the home network: private ranges (IPv4 and IPv6), link-local or the phone itself. */
  fun isLocal(address: InetAddress): Boolean =
    address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress ||
      (address is Inet6Address && (address.address[0].toInt() and 0xFE) == 0xFC)

  /**
   * Whether [url] most likely points into the home network, judged from the address alone (no
   * lookup): a local IP, a name without a dot, or a name ending like the home network's.
   */
  fun looksLocal(url: String): Boolean {
    val host = runCatching { URL(url).host }.getOrNull()?.lowercase()?.removePrefix("[")?.removeSuffix("]")
    if (host.isNullOrEmpty()) return false
    val literal = host.all { it.isDigit() || it == '.' } || host.contains(':')
    if (literal) return runCatching { isLocal(InetAddress.getByName(host)) }.getOrDefault(false)
    return '.' !in host || LOCAL_SUFFIXES.any { host.endsWith(it) }
  }

  private val LOCAL_SUFFIXES = listOf(".local", ".lan", ".home", ".internal", ".home.arpa", ".fritz.box")

  /** Android 17 and later: connections into the home network need this permission, asked for at use. */
  const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
  private const val PERMISSION_SINCE = 37

  fun permissionGranted(context: Context): Boolean =
    Build.VERSION.SDK_INT < PERMISSION_SINCE || context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

  /** The device a webhook calls, as host and port, e.g. "hub:7681"; trust is remembered per device. */
  fun deviceKey(url: URL): String = "${url.host.lowercase()}:${if (url.port > 0) url.port else url.defaultPort}"

  /** SHA-256 of the certificate, as pairs of hex digits joined by colons. */
  fun fingerprint(certificate: X509Certificate): String =
    MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString(":") { "%02X".format(it) }
}

/**
 * Checks a server's certificate as usual; only if that fails, and the server is in the home
 * network, it asks [LocalTrust.decide]. Remembers what it saw, so the caller can store or report it.
 */
internal class LocalTrustManager(
  private val default: X509TrustManager,
  private val mode: LocalTrustMode,
  private val trusted: String?,
) : X509ExtendedTrustManager() {
  /** Fingerprint of a certificate that only the home network rule could accept, or did not. */
  @Volatile var localFingerprint: String? = null
  /** True once a certificate was accepted only because the device is in the home network. */
  @Volatile var acceptedAsLocal = false

  override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String, socket: Socket?) {
    try {
      val ext = default as? X509ExtendedTrustManager
      if (ext != null) ext.checkServerTrusted(chain, authType, socket) else default.checkServerTrusted(chain, authType)
    } catch (e: CertificateException) {
      fallBack(chain, socket?.inetAddress, e)
    }
  }

  override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String, engine: SSLEngine?) {
    // Connections here always run over a socket; without one the peer is unknown, so the usual check alone decides.
    val ext = default as? X509ExtendedTrustManager
    if (ext != null) ext.checkServerTrusted(chain, authType, engine) else default.checkServerTrusted(chain, authType)
  }

  override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
    default.checkServerTrusted(chain, authType)
  }

  private fun fallBack(chain: Array<out X509Certificate>, peer: InetAddress?, refused: CertificateException) {
    val leaf = chain.firstOrNull() ?: throw refused
    if (peer == null || !LocalTrust.isLocal(peer)) throw refused
    val fingerprint = LocalTrust.fingerprint(leaf)
    localFingerprint = fingerprint
    when (LocalTrust.decide(mode, peer, fingerprint, trusted)) {
      LocalTrust.Decision.Accept -> acceptedAsLocal = true
      LocalTrust.Decision.Refuse -> throw refused
    }
  }

  override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String, socket: Socket?) = throw CertificateException("Not a server")
  override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String, engine: SSLEngine?) = throw CertificateException("Not a server")
  override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = throw CertificateException("Not a server")
  override fun getAcceptedIssuers(): Array<X509Certificate> = default.acceptedIssuers
}
