package app.wakora.challenge

import kotlin.math.sqrt
import kotlin.random.Random

/** A math task with a single integer answer. */
data class MathProblem(val text: String, val answer: Int)

object ChallengeLogic {

  /** Number of math problems to solve in a row. */
  const val MATH_ROUNDS = 3
  /** Shakes needed to dismiss. */
  const val SHAKES_NEEDED = 25
  /** Acceleration (m/s², gravity removed) that counts as one shake. */
  const val SHAKE_THRESHOLD = 12f
  /** Points in the pattern to repeat (grid is 3x3). */
  const val PATTERN_LENGTH = 5
  /** Card pairs in the matching game. */
  const val MATCH_PAIRS = 6

  /** Addition or multiplication, sized to be doable while half asleep. */
  fun mathProblem(random: Random = Random.Default): MathProblem =
    if (random.nextBoolean()) {
      val a = random.nextInt(12, 90)
      val b = random.nextInt(12, 90)
      MathProblem("$a + $b", a + b)
    } else {
      val a = random.nextInt(3, 13)
      val b = random.nextInt(3, 13)
      MathProblem("$a × $b", a * b)
    }

  /** Distinct cells 0..8 of a 3x3 grid, in the order to tap. */
  fun pattern(random: Random = Random.Default, length: Int = PATTERN_LENGTH): List<Int> =
    (0 until 9).shuffled(random).take(length)

  /** Shuffled deck of symbol ids where every id appears exactly twice. */
  fun matchDeck(random: Random = Random.Default, pairs: Int = MATCH_PAIRS): List<Int> =
    (0 until pairs).flatMap { listOf(it, it) }.shuffled(random)

  /** Linear acceleration magnitude without gravity. */
  fun shakeStrength(x: Float, y: Float, z: Float): Float = sqrt(x * x + y * y + z * z) - 9.81f
}
