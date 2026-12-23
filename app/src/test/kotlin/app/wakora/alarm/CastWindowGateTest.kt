package app.wakora.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CastWindowGateTest {

  private val hub = "hub"

  @Test
  fun theWindowOfALaterAlarmWaitsWhileAnotherRingsOnTheSameDeviceAndOpensAfterwards() {
    // 6:00 rings on the hub; at 6:30 the window of 7:00 would open there.
    val gate = CastWindowGate<String>()
    gate.ringing(alarmId = 1, deviceId = hub)
    assertTrue(gate.mustWait(alarmId = 8, deviceId = hub))
    gate.hold(alarmId = 8, ringAt = 7_000L, window = "7:00")
    assertTrue(gate.waiting)
    assertEquals("7:00", gate.ringEnded(nowPlusMargin = 6_400L))
    assertFalse(gate.mustWait(alarmId = 8, deviceId = hub))
  }

  @Test
  fun otherDevicesThePhoneAndTheRingingAlarmItselfNeverWait() {
    val gate = CastWindowGate<String>()
    gate.ringing(alarmId = 1, deviceId = hub)
    assertFalse(gate.mustWait(alarmId = 8, deviceId = "kitchen"))
    assertFalse(gate.mustWait(alarmId = 1, deviceId = hub))
    gate.ringing(alarmId = 1, deviceId = null)
    assertFalse(gate.mustWait(alarmId = 8, deviceId = hub))
  }

  @Test
  fun aWindowWhoseAlarmIsAlmostDueOrClosedMeanwhileStaysShut() {
    val gate = CastWindowGate<String>()
    gate.ringing(alarmId = 1, deviceId = hub)
    gate.hold(alarmId = 8, ringAt = 7_000L, window = "7:00")
    assertNull(gate.ringEnded(nowPlusMargin = 7_000L))

    gate.ringing(alarmId = 1, deviceId = hub)
    gate.hold(alarmId = 8, ringAt = 7_000L, window = "7:00")
    gate.forget(8)
    assertNull(gate.ringEnded(nowPlusMargin = 6_400L))
  }

  @Test
  fun whenTheWaitingAlarmRingsItselfItsWindowIsNoLongerNeeded() {
    val gate = CastWindowGate<String>()
    gate.ringing(alarmId = 1, deviceId = hub)
    gate.hold(alarmId = 8, ringAt = 7_000L, window = "7:00")
    gate.ringing(alarmId = 8, deviceId = hub)
    assertFalse(gate.waiting)
  }
}
