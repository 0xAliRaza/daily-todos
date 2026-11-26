package com.aliraza.dailytodos.core.parse

import com.aliraza.dailytodos.core.model.TaskDuration
import java.time.Duration
import kotlin.math.abs

/**
 * How long a task is planned to take, always after "for" and always with a unit:
 *
 * - an amount and a unit: "for 30 min", "for 2 hrs", "for an hour", "for 1.5 hours";
 * - one compact word: "for 90m", "for 2h", "for 1.5h", "for 1h30", "for 1h30m";
 * - hours then minutes: "for 1 hour 30 min", "for 1h 30m", "for an hour and a half";
 * - "for half an hour", "for half hour".
 *
 * Without "for" nothing is read ("Read 2 hours of notes"), and a number with no unit, days, weeks or
 * anything but minutes and hours stays text: "Table for 2", "for 45", "for 3 days", "for 2 people".
 * The length runs from one minute to [TaskDuration.MAX]. A capitalised "For" mid-line is a name, as for
 * dates.
 */
internal object DurationMatchers {
    val all: List<Matcher> = listOf(Matcher(::planned))

    private const val FOR = "for"
    private const val MINUTES_PER_HOUR = 60.0
    private const val HALF_HOUR = MINUTES_PER_HOUR / 2
    private const val WHOLE = 1e-6

    /** "and a half" takes three words. */
    private const val AND_A_HALF = 3

    /** "1h30", "1h30m", "1.5h", "90m", "2hrs". */
    private val compact = Regex("^(\\d{1,4}(?:\\.\\d)?)([a-z]+)(?:(\\d{1,2})(?:m|min|mins)?)?$")
    private val amount = Regex("^\\d{1,4}(?:\\.\\d)?$")
    private val wordAmounts = mapOf("a" to 1.0, "an" to 1.0, "one" to 1.0)

    private class Part(val minutes: Double, val end: Int)

    private fun planned(ctx: ParseContext, index: Int): Candidate? {
        val token = ctx.tokens[index]
        if (token.word != FOR || (index > 0 && token.isCapitalised)) return null
        val total = (halfAnHour(ctx, index + 1) ?: part(ctx, index + 1))?.withRest(ctx) ?: return null
        val duration = wholeMinutes(total.minutes)?.takeIf(TaskDuration::isValid) ?: return null
        return Candidate(SpanKind.DURATION, index, total.end, duration = duration)
    }

    /** "1.1 hours" is 66 minutes; "0.5 min" is not a whole minute and stays text. */
    private fun wholeMinutes(minutes: Double): Duration? {
        val whole = Math.round(minutes)
        return if (abs(minutes - whole) > WHOLE) null else Duration.ofMinutes(whole)
    }

    /** "and a half" or a minute part after whole hours: "an hour and a half", "1 hour 30 min". */
    private fun Part.withRest(ctx: ParseContext): Part {
        val hoursOnly = minutes % MINUTES_PER_HOUR == 0.0
        if (!hoursOnly) return this
        if (ctx.word(end) == "and" && ctx.word(end + 1) == "a" && ctx.word(end + 2) == "half") {
            return Part(minutes + HALF_HOUR, end + AND_A_HALF)
        }
        val rest = part(ctx, end)?.takeIf { it.minutes < MINUTES_PER_HOUR } ?: return this
        return Part(minutes + rest.minutes, rest.end)
    }

    /** "half an hour", "half hour". */
    private fun halfAnHour(ctx: ParseContext, at: Int): Part? {
        if (ctx.word(at) != "half") return null
        val unitAt = if (ctx.word(at + 1) == "an") at + 2 else at + 1
        return if (ctx.word(unitAt) in Vocabulary.hourUnits) Part(HALF_HOUR, unitAt + 1) else null
    }

    /** One amount with its unit, in either the compact or the spaced form. */
    private fun part(ctx: ParseContext, at: Int): Part? {
        val word = ctx.word(at) ?: return null
        val compactMatch = compact.matchEntire(word)?.destructured
        if (compactMatch != null) {
            val (number, unit, extra) = compactMatch
            return compactPart(number.toDouble(), unit, extra, at + 1)
        }
        val value = wordAmounts[word] ?: word.takeIf { amount.matches(it) }?.toDouble()
        val perUnit = perUnit(ctx.word(at + 1))
        return if (value != null && perUnit != null) Part(value * perUnit, at + 2) else null
    }

    /** "90m", "2h", "1h30": a trailing number only after hours. */
    private fun compactPart(value: Double, unit: String, extra: String, end: Int): Part? {
        val perUnit = perUnit(unit) ?: return null
        if (extra.isEmpty()) return Part(value * perUnit, end)
        val wholeHours = perUnit == MINUTES_PER_HOUR && value == Math.rint(value)
        val rest = extra.toDouble()
        return if (wholeHours && rest < MINUTES_PER_HOUR) Part(value * perUnit + rest, end) else null
    }

    private fun perUnit(word: String?): Double? = when (word) {
        in Vocabulary.minuteUnits -> 1.0
        in Vocabulary.hourUnits -> MINUTES_PER_HOUR
        else -> null
    }
}
