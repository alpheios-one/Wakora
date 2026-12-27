package app.wakora.cast

import org.junit.Assert.assertEquals
import org.junit.Test

class GrowingLevelTest {
  @Test fun `grows from 30 percent to full and stays there`() {
    assertEquals(0.3, CastRinger.growingLevel(0L, 60), 0.001)
    assertEquals(0.65, CastRinger.growingLevel(30_000L, 60), 0.001)
    assertEquals(1.0, CastRinger.growingLevel(60_000L, 60), 0.001)
    assertEquals(1.0, CastRinger.growingLevel(600_000L, 60), 0.001)
  }

  @Test fun `without growing louder it is full at once`() {
    assertEquals(1.0, CastRinger.growingLevel(0L, 0), 0.001)
  }
}
