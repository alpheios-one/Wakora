package app.wakora.data

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * The address this webhook calls: its service's base address followed by its event, or its own
 * [Automation.url]. A service that no longer exists leaves the own address.
 */
fun Automation.targetUrl(services: List<WebhookService>): String {
  val service = serviceId?.let { id -> services.firstOrNull { it.id == id } } ?: return url
  return service.baseUrl + WebhookServices.encodeEvent(event)
}

/** The HTTP method this webhook is called with: its service's, if that sets one, otherwise its own. */
fun Automation.effectiveMethod(services: List<WebhookService>): String =
  serviceId?.let { id -> services.firstOrNull { it.id == id } }?.method ?: method

object WebhookServices {

  /** The methods a webhook can be called with. */
  val METHODS = listOf("POST", "GET", "PUT")

  /** [event] as it goes into the address: spaces and other special characters percent-encoded. */
  fun encodeEvent(event: String): String = URLEncoder.encode(event, "UTF-8").replace("+", "%20")

  /** The event as typed, from its encoded form; left as it is if it cannot be decoded. */
  fun decodeEvent(encoded: String): String =
    runCatching { URLDecoder.decode(encoded.replace("+", "%2B"), "UTF-8") }.getOrDefault(encoded)

  /**
   * Webhooks with an own address that starts with [service]'s base address are linked to it, the
   * rest of the address becoming their event. Returns the webhooks and how many were linked.
   */
  fun link(automations: List<Automation>, service: WebhookService): Pair<List<Automation>, Int> {
    var linked = 0
    val result = automations.map { a ->
      val rest = a.url.removePrefix(service.baseUrl)
      if (a.type == AutomationType.WEBHOOK && a.serviceId == null && service.baseUrl.isNotEmpty() &&
        a.url.startsWith(service.baseUrl) && rest.isNotEmpty()
      ) {
        linked++
        a.copy(serviceId = service.id, event = decodeEvent(rest), url = "")
      } else {
        a
      }
    }
    return result to linked
  }

  /** Webhooks of the removed [service] keep calling the same address the same way, now as their own. */
  fun unlink(automations: List<Automation>, service: WebhookService): List<Automation> =
    automations.map { a ->
      if (a.serviceId == service.id) a.copy(serviceId = null, url = a.targetUrl(listOf(service)), event = "", method = a.effectiveMethod(listOf(service))) else a
    }

  /**
   * [input] as an address: trimmed, with the scheme in lower case, so that a keyboard writing
   * "Http://" at the start of a field does not make a valid address invalid. Without a scheme it
   * gets https://, the only one webhooks use; nobody has to type it.
   */
  fun normalizeUrl(input: String): String {
    val trimmed = input.trim()
    val colon = trimmed.indexOf("://")
    val url = if (colon > 0 && trimmed.substring(0, colon).all { it.isLetter() }) trimmed.substring(0, colon).lowercase() + trimmed.substring(colon) else HTTPS + trimmed
    // Only the scheme is no address yet.
    return if (url == HTTPS) "" else url
  }

  /** Whether a host follows the scheme of [url], so a slip while typing shows at once and not only when the alarm rings. */
  fun hasHost(url: String): Boolean {
    val rest = url.substringAfter("://", "")
    val host = rest.takeWhile { it != '/' && it != '?' && it != '#' }
    // A colon still without its port is fine while it is the last thing typed.
    return HOST.matches(host) && !(host.endsWith(":") && host.length < rest.length)
  }

  /** A name or an IPv4 address, or an IPv6 address in brackets, perhaps with its network (%wlan0); before it perhaps a login, after it perhaps a port. */
  private val HOST = Regex("""([^\s@]+@)?([^\s:@\[\]]+|\[[0-9a-fA-F:.]+(%[^\s\]]+)?\])(:\d*)?""")

  /** [url] as an input field shows it behind a fixed https://. */
  fun withoutHttps(url: String): String = url.removePrefix(HTTPS)

  /** Whether an input field shows https:// before [url]: always, except for an address with another scheme. */
  fun showsHttps(url: String): Boolean = url.isEmpty() || url.startsWith(HTTPS)

  const val HTTPS = "https://"

  /** The host of [baseUrl] for showing, without the key or the path. */
  fun host(baseUrl: String): String =
    runCatching { java.net.URL(baseUrl).let { if (it.port > 0) "${it.host}:${it.port}" else it.host } }.getOrDefault(baseUrl)
}
