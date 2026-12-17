package app.wakora.ui.scrubber

/** What the digit keys change: the whole time (4 digits), only the hours or only the minutes (2 digits). */
enum class EntryTarget { ALL, HOURS, MINUTES }

/**
 * Typing a time on the inline keypad. Starts with the current time; the first digit replaces
 * the edited part, backspace edits the existing digits instead.
 */
data class TimeEntry(
  val target: EntryTarget,
  /** Time before typing, used for the part that is not edited and while nothing was typed. */
  val baseHours: Int,
  val baseMinutes: Int,
  val digits: String = "",
  val fresh: Boolean = true,
) {
  private val maxDigits get() = if (target == EntryTarget.ALL) 4 else 2

  private fun original(): String = when (target) {
    EntryTarget.ALL -> "%02d%02d".format(baseHours, baseMinutes)
    EntryTarget.HOURS -> "%02d".format(baseHours)
    EntryTarget.MINUTES -> "%02d".format(baseMinutes)
  }

  fun press(digit: Char): TimeEntry {
    require(digit in '0'..'9')
    val next = if (fresh) digit.toString() else (digits + digit).takeLast(maxDigits)
    return copy(digits = next, fresh = false)
  }

  fun backspace(): TimeEntry = copy(digits = (if (fresh) original() else digits).dropLast(1), fresh = false)

  /** Hours shown; null while the hour part is empty. */
  val hours: Int?
    get() = when {
      fresh -> baseHours
      target == EntryTarget.ALL -> digits.padStart(4, '0').take(2).toInt().takeIf { digits.isNotEmpty() }
      target == EntryTarget.HOURS -> digits.toIntOrNull()
      else -> baseHours
    }

  /** Minutes shown; null while the minute part is empty. */
  val minutes: Int?
    get() = when {
      fresh -> baseMinutes
      target == EntryTarget.ALL -> digits.padStart(4, '0').takeLast(2).toInt().takeIf { digits.isNotEmpty() }
      target == EntryTarget.MINUTES -> digits.toIntOrNull()
      else -> baseMinutes
    }

  /** Minutes of day, or null if the typed time is not valid. */
  val result: Int?
    get() {
      val h = hours ?: return null
      val m = minutes ?: return null
      return if (h in 0..23 && m in 0..59) h * 60 + m else null
    }

  /** Switches to editing another part, keeping what was typed so far if it is valid. */
  fun retarget(newTarget: EntryTarget): TimeEntry {
    val time = result ?: (baseHours * 60 + baseMinutes)
    return TimeEntry(newTarget, time / 60, time % 60)
  }

  /** Edits only [part]; if that part is already selected, goes back to editing the whole time. */
  fun toggle(part: EntryTarget): TimeEntry = retarget(if (target == part) EntryTarget.ALL else part)

  companion object {
    fun of(target: EntryTarget, minutesOfDay: Int): TimeEntry {
      val m = Math.floorMod(minutesOfDay, MINUTES_PER_DAY)
      return TimeEntry(target, m / 60, m % 60)
    }
  }
}
