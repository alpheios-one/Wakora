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

object WebhookServices {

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

  /** Webhooks of the removed [service] keep calling the same address, now as their own. */
  fun unlink(automations: List<Automation>, service: WebhookService): List<Automation> =
    automations.map { a ->
      if (a.serviceId == service.id) a.copy(serviceId = null, url = a.targetUrl(listOf(service)), event = "") else a
    }

  /** The host of [baseUrl] for showing, without the key or the path. */
  fun host(baseUrl: String): String =
    runCatching { java.net.URL(baseUrl).let { if (it.port > 0) "${it.host}:${it.port}" else it.host } }.getOrDefault(baseUrl)
}
