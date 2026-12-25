package app.wakora.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebhookServicesTest {

  private val hub = WebhookService("s1", "Hub", "https://hub.example:7681/api/trigger?key=SECRET&event=")
  private fun webhook(url: String = "", serviceId: String? = null, event: String = "") =
    Automation(AutomationType.WEBHOOK, url = url, serviceId = serviceId, event = event)

  @Test
  fun serviceAddressIsBasePlusEncodedEvent() {
    assertEquals("https://hub.example:7681/api/trigger?key=SECRET&event=Light%20on", webhook(serviceId = "s1", event = "Light on").targetUrl(listOf(hub)))
    assertEquals("https://hub.example:7681/api/trigger?key=SECRET&event=K%C3%BCche%26Bad", webhook(serviceId = "s1", event = "Küche&Bad").targetUrl(listOf(hub)))
  }

  @Test
  fun ownAddressOrMissingServiceKeepsTheOwnAddress() {
    assertEquals("https://other.example/x", webhook(url = "https://other.example/x").targetUrl(listOf(hub)))
    assertEquals("https://old.example/y", webhook(url = "https://old.example/y", serviceId = "gone", event = "e").targetUrl(listOf(hub)))
  }

  @Test
  fun linkTakesMatchingOwnAddresses() {
    val list = listOf(
      webhook(url = hub.baseUrl + "Light%20on"),
      webhook(url = "https://other.example/x"),
      webhook(url = hub.baseUrl),
    )
    val (linked, count) = WebhookServices.link(list, hub)
    assertEquals(1, count)
    assertEquals("s1", linked[0].serviceId)
    assertEquals("Light on", linked[0].event)
    assertEquals("", linked[0].url)
    assertNull(linked[1].serviceId)
    assertNull(linked[2].serviceId)
  }

  @Test
  fun linkLeavesWebhooksOfOtherServicesAlone() {
    val list = listOf(webhook(serviceId = "s2", event = "x", url = hub.baseUrl + "y"))
    assertEquals(0, WebhookServices.link(list, hub).second)
  }

  @Test
  fun unlinkKeepsTheSameAddressAndRelinkRestoresIt() {
    val original = listOf(webhook(serviceId = "s1", event = "Light on"))
    val unlinked = WebhookServices.unlink(original, hub)
    assertNull(unlinked[0].serviceId)
    assertEquals(original[0].targetUrl(listOf(hub)), unlinked[0].url)
    val (relinked, count) = WebhookServices.link(unlinked, hub.copy(id = "s9"))
    assertEquals(1, count)
    assertEquals("Light on", relinked[0].event)
    assertEquals("s9", relinked[0].serviceId)
  }

  @Test
  fun hostIsShownWithoutKey() {
    assertEquals("hub.example:7681", WebhookServices.host(hub.baseUrl))
  }

  @Test
  fun storedWebhooksWithoutServiceStayOwnAddresses() {
    val read = storeJson.decodeFromString(Automation.serializer(), """{"type":"WEBHOOK","url":"https://a.example/x"}""")
    assertNull(read.serviceId)
    assertEquals("", read.event)
  }

  @Test
  fun addressSchemeIsWrittenInLowerCase() {
    assertEquals("https://Hub.example/A?b=C", WebhookServices.normalizeUrl("  Https://Hub.example/A?b=C "))
    assertEquals("http://127.0.0.1:8787/x", WebhookServices.normalizeUrl("HTTP://127.0.0.1:8787/x"))
  }

  @Test
  fun httpsIsAddedWhereNoSchemeIsTyped() {
    assertEquals("https://hub.example:7681/api?event=", WebhookServices.normalizeUrl(" hub.example:7681/api?event= "))
    assertEquals("https://192.168.1.20/x?to=http://a", WebhookServices.normalizeUrl("192.168.1.20/x?to=http://a"))
    assertEquals("", WebhookServices.normalizeUrl(" "))
    assertEquals("", WebhookServices.normalizeUrl("https://"))
  }

  @Test
  fun anAddressNeedsAHost() {
    listOf("https://hub", "https://hub:7681/x", "https://hub:", "https://192.168.1.20?e=Light on", "https://[fd12::1]:8443/x", "https://[fe80::1%wlan0]:7681/x", "https://a:b@hub.example/x", "http://127.0.0.1:8787/x")
      .forEach { assertEquals(it, true, WebhookServices.hasHost(it)) }
    listOf("", "https://", "https://my light", "https://http:/hub.example/x", "https:///x", "https://?event=", "https://hub:abc/x", "https://[fe80::1%]/x", "https://[wlan0]/x")
      .forEach { assertEquals(it, false, WebhookServices.hasHost(it)) }
  }

  /** Letter by letter as in the field, which shows https:// itself: typing the scheme anyway changes nothing. */
  @Test
  fun typingAnAddressGivesTheSameWithAndWithoutTheScheme() {
    fun type(text: String) = text.fold("") { url, c -> WebhookServices.normalizeUrl(WebhookServices.withoutHttps(url) + c) }
    assertEquals("https://hub.example/x", type("hub.example/x"))
    assertEquals("https://hub.example/x", type("https://hub.example/x"))
    assertEquals("http://hub.example/x", type("http://hub.example/x"))
    assertEquals(false, WebhookServices.showsHttps(type("http://hub.example/x")))
  }
}
