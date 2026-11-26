package com.aliraza.dailytodos.core.parse

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.Month
import java.time.temporal.ChronoUnit

/** The words the parser knows. English only. */
internal object Vocabulary {
    val fullWeekdays: Map<String, DayOfWeek> = DayOfWeek.entries.associateBy { it.name.lowercase() }

    /** Short forms are easy to confuse with ordinary words ("sat"), so they need context to count. */
    val shortWeekdays: Map<String, DayOfWeek> = mapOf(
        "mon" to DayOfWeek.MONDAY,
        "tue" to DayOfWeek.TUESDAY,
        "tues" to DayOfWeek.TUESDAY,
        "wed" to DayOfWeek.WEDNESDAY,
        "thu" to DayOfWeek.THURSDAY,
        "thur" to DayOfWeek.THURSDAY,
        "thurs" to DayOfWeek.THURSDAY,
        "fri" to DayOfWeek.FRIDAY,
        "sat" to DayOfWeek.SATURDAY,
        "sun" to DayOfWeek.SUNDAY,
    )

    val months: Map<String, Month> = buildMap {
        Month.entries.forEach { month ->
            val name = month.name.lowercase()
            put(name, month)
            put(name.take(3), month)
        }
        put("sept", Month.SEPTEMBER)
    }

    /** Relative days that are always recognised (unless capitalised mid-sentence). */
    val relativeDays: Map<String, Long> = mapOf("yesterday" to -1, "today" to 0, "tomorrow" to 1, "tmrw" to 1)

    /** "next week": the day the next week starts on. */
    val NEXT_WEEK = listOf("next", "week")

    /** Short relative days; like short weekdays they need context ("Call tom" stays a name). */
    val shortRelativeDays: Map<String, Long> = mapOf("tod" to 0, "tom" to 1)

    const val TONIGHT = "tonight"
    val tonightTime: LocalTime = LocalTime.of(20, 0)

    val dayParts: Map<String, LocalTime> = mapOf(
        "morning" to LocalTime.of(9, 0),
        "afternoon" to LocalTime.of(14, 0),
        "evening" to LocalTime.of(18, 0),
        "night" to LocalTime.of(21, 0),
    )

    val namedTimes: Map<String, LocalTime> = mapOf("noon" to LocalTime.NOON, "midnight" to LocalTime.MIDNIGHT)

    /** Words that may introduce a date and are consumed with it. */
    val datePrefixes = setOf("on", "by")

    /** Words that may introduce a weekday. "next" means strictly after today. */
    val weekdayPrefixes = setOf("on", "by", "this", "next")

    val minuteUnits = setOf("m", "min", "mins", "minute", "minutes")
    val hourUnits = setOf("h", "hr", "hrs", "hour", "hours")
    val dayUnits = setOf("d", "day", "days")
    val weekUnits = setOf("w", "wk", "wks", "week", "weeks")
    val monthUnits = setOf("mo", "mos", "month", "months")
    val yearUnits = setOf("y", "yr", "yrs", "year", "years")

    /** Starts a repeat: "every day", "every 2 weeks", "every mon wed". */
    const val EVERY = "every"

    /** "every other week" is every 2 weeks. */
    const val OTHER = "other"

    /** "every weekday" is Monday to Friday. */
    const val WEEKDAY = "weekday"

    /** Joins weekdays in a repeat: "every monday and thursday". */
    const val AND = "and"

    /** The unit right after "every" with no number: "every day", "every month". */
    val repeatUnits: Map<String, ChronoUnit> = mapOf(
        "day" to ChronoUnit.DAYS,
        "week" to ChronoUnit.WEEKS,
        "month" to ChronoUnit.MONTHS,
        "year" to ChronoUnit.YEARS,
    )

    /** One-word repeats, which need context to count ("Daily standup notes" stays a title). */
    val repeatWords: Map<String, ChronoUnit> = mapOf(
        "daily" to ChronoUnit.DAYS,
        "weekly" to ChronoUnit.WEEKS,
        "monthly" to ChronoUnit.MONTHS,
        "yearly" to ChronoUnit.YEARS,
    )

    val priorities = mapOf("p1" to 1, "p2" to 2, "p3" to 3)
}
