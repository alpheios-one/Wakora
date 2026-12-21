package app.wakora.automation

import app.wakora.automation.LocalTrust.Decision
import app.wakora.data.AppSettings
import app.wakora.data.LocalTrustMode
import java.net.InetAddress
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalTrustTest {

  private fun ip(literal: String) = InetAddress.getByName(literal)

  private val hub = ip("192.168.1.20")
  private val internet = ip("8.8.8.8")

  @Test
  fun homeNetworkAddressesAreLocal() {
    listOf("192.168.1.20", "10.0.0.5", "172.16.3.4", "169.254.10.1", "127.0.0.1", "fd12:3456:789a::1", "fe80::1", "::1")
      .forEach { assertTrue(it, LocalTrust.isLocal(ip(it))) }
  }

  @Test
  fun internetAddressesAreNotLocal() {
    listOf("8.8.8.8", "172.32.0.1", "2001:4860:4860::8888", "100.64.0.1")
      .forEach { assertFalse(it, LocalTrust.isLocal(ip(it))) }
  }

  @Test
  fun offNeverTrusts() {
    assertEquals(Decision.Refuse, LocalTrust.decide(LocalTrustMode.OFF, hub, "AA", trusted = "AA"))
  }

  @Test
  fun askTrustsOnlyTheConfirmedCertificate() {
    assertEquals(Decision.Refuse, LocalTrust.decide(LocalTrustMode.ASK, hub, "AA", trusted = null))
    assertEquals(Decision.Accept, LocalTrust.decide(LocalTrustMode.ASK, hub, "AA", trusted = "AA"))
    assertEquals(Decision.Refuse, LocalTrust.decide(LocalTrustMode.ASK, hub, "BB", trusted = "AA"))
  }

  @Test
  fun automaticTrustsNewAndRenewedCertificates() {
    assertEquals(Decision.Accept, LocalTrust.decide(LocalTrustMode.AUTO, hub, "AA", trusted = null))
    assertEquals(Decision.Accept, LocalTrust.decide(LocalTrustMode.AUTO, hub, "BB", trusted = "AA"))
  }

  @Test
  fun internetServersAreNeverTrustedThisWay() {
    LocalTrustMode.entries.forEach { mode ->
      assertEquals(Decision.Refuse, LocalTrust.decide(mode, internet, "AA", trusted = "AA"))
      assertEquals(Decision.Refuse, LocalTrust.decide(mode, null, "AA", trusted = "AA"))
    }
  }

  @Test
  fun deviceKeyIsHostAndPort() {
    assertEquals("hub-1:7681", LocalTrust.deviceKey(URL("https://Hub-1:7681/api/x?y=1")))
    assertEquals("hub-1:443", LocalTrust.deviceKey(URL("https://hub-1/api")))
  }

  @Test
  fun trustIsOffByDefault() {
    assertEquals(LocalTrustMode.OFF, AppSettings().localTrust)
    assertTrue(AppSettings().trustedDevices.isEmpty())
  }

  @Test
  fun addressesThatLookLocal() {
    listOf(
      "https://192.168.1.20:7681/x", "https://hub:7681/x", "https://hub-1.local/x", "https://nas.fritz.box/x",
      "https://[fd12:3456:789a::1]:8443/x", "https://box.home.arpa/x",
    ).forEach { assertTrue(it, LocalTrust.looksLocal(it)) }
    listOf("https://example.org/x", "https://8.8.8.8/x", "https://hub.proxy.example.com/x", "not a url")
      .forEach { assertFalse(it, LocalTrust.looksLocal(it)) }
  }
}
