package com.aliraza.dailytodos.core.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.EnumSet
import java.util.Locale

/**
 * How a task repeats. Completing a repeating task moves it to [next] instead of closing it.
 *
 * A repeat is a rule only: the task's due date is its current occurrence, and cadences of more than one
 * week, month or year count from that date, never from today.
 *
 * Storage form ([encode], [decode]), compact and stable because it lives in the database and in backups:
 *
 * | Kind | Form | Example |
 * | --- | --- | --- |
 * | [Daily] | `d/N` | `d/1` every day, `d/3` every 3 days |
 * | [Weekdays] | `wd` | Monday to Friday |
 * | [Weekly] | `w/N/DAYS`, two-letter days Monday first, comma-separated | `w/2/MO,WE` |
 * | [Monthly] | `m/N/DAY`, the day of the month 1 to 31 | `m/1/31` |
 * | [Yearly] | `y/N/MM-DD` | `y/1/02-29` |
 *
 * N is the interval, 1 to [MAX_INTERVAL], with no leading zeros.
 */
sealed interface Repeat {
    /** Every this many days, weeks, months or years; always 1 for [Weekdays]. */
    val interval: Int

    /**
     * The first occurrence strictly after the later of [due] and [today]. An overdue task done today
     * moves past today; one done early skips its own occurrence.
     */
    fun next(due: LocalDate, today: LocalDate): LocalDate

    /** The first occurrence on or after [onOrAfter], for a repeat that has no date yet. */
    fun first(onOrAfter: LocalDate): LocalDate

    /** The storage form; [decode] reads it back. */
    fun encode(): String

    /** Quick-add words that the parser reads back as this repeat: "every 2 weeks on mon wed". */
    fun words(): String

    /** Every [interval] days. */
    data class Daily(override val interval: Int = 1) : Repeat {
        init {
            requireInterval(interval)
        }

        override fun next(due: LocalDate, today: LocalDate): LocalDate {
            val after = maxOf(due, today)
            val steps = ChronoUnit.DAYS.between(due, after) / interval + 1
            return due.plusDays(steps * interval)
        }

        override fun first(onOrAfter: LocalDate): LocalDate = onOrAfter

        override fun encode() = "d/$interval"

        override fun words() = if (interval == 1) "every day" else "every $interval days"
    }

    /** Monday to Friday. */
    data object Weekdays : Repeat {
        override val interval = 1

        override fun next(due: LocalDate, today: LocalDate): LocalDate = first(maxOf(due, today).plusDays(1))

        override fun first(onOrAfter: LocalDate): LocalDate =
            generateSequence(onOrAfter) { it.plusDays(1) }.first { it.dayOfWeek in WORK_DAYS }

        override fun encode() = WEEKDAYS_CODE

        override fun words() = "every weekday"
    }

    /**
     * On each of [days], every [interval] weeks. Weeks run Monday to Sunday, so with an interval above 1
     * the weeks that count are those a whole number of intervals from the due date's week.
     */
    data class Weekly(override val interval: Int, val days: Set<DayOfWeek>) : Repeat {
        init {
            requireInterval(interval)
            require(days.isNotEmpty()) { "A weekly repeat needs at least one day" }
        }

        private val ordered = days.sorted()

        override fun next(due: LocalDate, today: LocalDate): LocalDate {
            val after = maxOf(due, today)
            val anchor = mondayOf(due)
            val weeks = Math.floorDiv(ChronoUnit.WEEKS.between(anchor, mondayOf(after)), interval.toLong())
            return generateSequence(anchor.plusWeeks(weeks * interval)) { it.plusWeeks(interval.toLong()) }
                .firstNotNullOf { monday -> dayIn(monday, after) }
        }

        override fun first(onOrAfter: LocalDate): LocalDate =
            generateSequence(onOrAfter) { it.plusDays(1) }.first { it.dayOfWeek in days }

        /** The first of [days] in the week starting [monday] that falls after [after]. */
        private fun dayIn(monday: LocalDate, after: LocalDate): LocalDate? =
            ordered.map { monday.plusDays(it.ordinal.toLong()) }.firstOrNull { it.isAfter(after) }

        override fun encode() = "w/$interval/" + ordered.joinToString(",", transform = ::dayCode)

        override fun words(): String {
            val names = ordered.joinToString(" ", transform = ::shortName)
            return if (interval == 1) "every $names" else "every $interval weeks on $names"
        }
    }

    /**
     * On [dayOfMonth] every [interval] months. A month too short for it uses its last day, and the day is
     * kept: 31 is 30 April, then 31 May.
     */
    data class Monthly(override val interval: Int, val dayOfMonth: Int) : Repeat {
        init {
            requireInterval(interval)
            require(dayOfMonth in 1..LAST_DAY) { "Day of month $dayOfMonth" }
        }

        override fun next(due: LocalDate, today: LocalDate): LocalDate =
            nextInMonths(YearMonth.from(due), interval.toLong(), dayOfMonth, maxOf(due, today))

        override fun first(onOrAfter: LocalDate): LocalDate =
            nextInMonths(YearMonth.from(onOrAfter), 1, dayOfMonth, onOrAfter.minusDays(1))

        override fun encode() = "m/$interval/$dayOfMonth"

        override fun words(): String {
            val every = if (interval == 1) "every month" else "every $interval months"
            return "$every on the ${ordinal(dayOfMonth)}"
        }
    }

    /** On [day] of [month] every [interval] years; 29 February is 28 February in other years. */
    data class Yearly(override val interval: Int, val month: Month, val day: Int) : Repeat {
        init {
            requireInterval(interval)
            require(day in 1..month.maxLength()) { "Day $day of $month" }
        }

        override fun next(due: LocalDate, today: LocalDate): LocalDate =
            nextInMonths(YearMonth.of(due.year, month), interval * MONTHS_IN_YEAR, day, maxOf(due, today))

        override fun first(onOrAfter: LocalDate): LocalDate =
            nextInMonths(YearMonth.of(onOrAfter.year, month), MONTHS_IN_YEAR, day, onOrAfter.minusDays(1))

        override fun encode() = "y/$interval/%02d-%02d".format(Locale.ROOT, month.value, day)

        override fun words(): String {
            val every = if (interval == 1) "every year" else "every $interval years"
            return "$every on $day ${shortName(month)}"
        }
    }

    companion object {
        /** The largest interval: every 365 days, weeks, months or years. */
        const val MAX_INTERVAL = 365

        private const val MAX_ENCODED = 32
        private const val LAST_DAY = 31
        private const val MONTHS_IN_YEAR = 12L
        private const val SHORT_NAME = 3
        private const val DAY_CODE_LENGTH = 2
        private val WORK_DAYS: Set<DayOfWeek> = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)

        private const val N = "([1-9]\\d{0,2})"
        private const val DAY_CODE = "(?:MO|TU|WE|TH|FR|SA|SU)"
        private const val WEEKDAYS_CODE = "wd"

        /** Each storage form and how to build a repeat from its captured groups. */
        private val decoders: List<Pair<Regex, (List<String>) -> Repeat?>> = listOf(
            Regex("d/$N") to { (n) -> Daily(n.toInt()) },
            Regex("w/$N/($DAY_CODE(?:,$DAY_CODE){0,6})") to { (n, days) -> weekly(n.toInt(), days) },
            Regex("m/$N/([1-9]|[12]\\d|3[01])") to { (n, day) -> Monthly(n.toInt(), day.toInt()) },
            Regex("y/$N/(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])") to { (n, month, day) ->
                Yearly(n.toInt(), Month.of(month.toInt()), day.toInt())
            },
        )

        /**
         * Reads a storage form. Anything else, including a valid form with an out-of-range value, a repeated
         * day or surrounding spaces, gives null: the text may come from a hostile backup file.
         */
        fun decode(s: String): Repeat? {
            if (s.length > MAX_ENCODED) return null
            if (s == WEEKDAYS_CODE) return Weekdays
            return try {
                decoders.firstNotNullOfOrNull { (regex, build) ->
                    regex.matchEntire(s)?.let { build(it.groupValues.drop(1)) }
                }
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private fun weekly(interval: Int, codes: String): Weekly? {
            val list = codes.split(',').map { code -> DayOfWeek.entries.first { dayCode(it) == code } }
            return if (list.toSet().size == list.size) Weekly(interval, list.toSet()) else null
        }

        private fun requireInterval(interval: Int) =
            require(interval in 1..MAX_INTERVAL) { "Interval $interval is outside 1..$MAX_INTERVAL" }

        private fun mondayOf(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

        /**
         * The first date after [after] that falls on [day] (clamped to the month's length) of [start] or of a
         * month a whole number of [step]s from it.
         */
        private fun nextInMonths(start: YearMonth, step: Long, day: Int, after: LocalDate): LocalDate {
            val steps = Math.floorDiv(ChronoUnit.MONTHS.between(start, YearMonth.from(after)), step)
            return generateSequence(maxOf(steps, 0L)) { it + 1 }
                .map { start.plusMonths(it * step).let { month -> month.atDay(minOf(day, month.lengthOfMonth())) } }
                .first { it.isAfter(after) }
        }

        private fun shortName(day: DayOfWeek) = day.name.take(SHORT_NAME).lowercase()

        private fun shortName(month: Month) = month.name.take(SHORT_NAME).lowercase()

        private fun dayCode(day: DayOfWeek) = day.name.take(DAY_CODE_LENGTH)

        private val SUFFIXES = listOf("th", "st", "nd", "rd")
        private val TEENS = 11..13
        private const val TEN = 10
        private const val HUNDRED = 100

        /** "1st", "2nd", "11th", "23rd". */
        private fun ordinal(n: Int): String {
            val last = n % TEN
            val suffix = if (n % HUNDRED in TEENS || last >= SUFFIXES.size) "th" else SUFFIXES[last]
            return "$n$suffix"
        }
    }
}
