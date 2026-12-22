package app.wakora.reliability

import org.junit.Assert.assertEquals
import org.junit.Test

class VisibleChecksTest {

  private val ok = CheckResult(Check.entries[0], Status.OK)
  private val problem = CheckResult(Check.entries[1], Status.PROBLEM)
  private val unknown = CheckResult(Check.entries[2], Status.UNKNOWN)

  @Test
  fun foldedShowsOnlyWhatIsNotInOrder() {
    assertEquals(listOf(problem, unknown), visibleChecks(listOf(ok, problem, unknown), open = false))
  }

  @Test
  fun openShowsEverythingInOrder() {
    assertEquals(listOf(ok, problem, unknown), visibleChecks(listOf(ok, problem, unknown), open = true))
  }

  @Test
  fun foldedWithAllInOrderShowsNothing() {
    assertEquals(emptyList<CheckResult>(), visibleChecks(listOf(ok, ok), open = false))
  }
}
