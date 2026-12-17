package app.wakora.challenge

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChallengeLogicTest {

  @Test
  fun mathProblem_answerMatchesText() {
    val rnd = Random(42)
    repeat(200) {
      val p = ChallengeLogic.mathProblem(rnd)
      val (a, op, b) = p.text.split(" ")
      val expected = if (op == "+") a.toInt() + b.toInt() else a.toInt() * b.toInt()
      assertEquals(expected, p.answer)
    }
  }

  @Test
  fun pattern_hasDistinctCellsInGrid() {
    val rnd = Random(1)
    repeat(100) {
      val p = ChallengeLogic.pattern(rnd)
      assertEquals(ChallengeLogic.PATTERN_LENGTH, p.size)
      assertEquals(p.size, p.toSet().size)
      assertTrue(p.all { it in 0..8 })
    }
  }

  @Test
  fun matchDeck_everySymbolTwice() {
    val deck = ChallengeLogic.matchDeck(Random(3))
    assertEquals(ChallengeLogic.MATCH_PAIRS * 2, deck.size)
    assertTrue(deck.groupingBy { it }.eachCount().values.all { it == 2 })
  }

  @Test
  fun shakeStrength_restingPhoneIsNearZero() {
    assertTrue(ChallengeLogic.shakeStrength(0f, 0f, 9.81f) < 0.01f)
    // About 2.5 g total: a clear shake.
    assertTrue(ChallengeLogic.shakeStrength(20f, 10f, 9.81f) > ChallengeLogic.SHAKE_THRESHOLD)
    // A gentle tilt must not count.
    assertTrue(ChallengeLogic.shakeStrength(5f, 3f, 9.81f) < ChallengeLogic.SHAKE_THRESHOLD)
  }
}
