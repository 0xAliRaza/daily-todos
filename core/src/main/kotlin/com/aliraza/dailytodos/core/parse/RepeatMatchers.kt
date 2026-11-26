package com.aliraza.dailytodos.core.parse

import com.aliraza.dailytodos.core.model.Repeat
import java.time.DayOfWeek
import java.time.Month
import java.time.temporal.ChronoUnit

/**
 * Repeat phrases.
 *
 * - "every" and a unit: "every day", "every week", "every month", "every year", "every weekday".
 * - "every", an amount and a unit, in the offset forms: "every 3 days", "every 2w", "every 6 months";
 *   "every other week" is every 2 weeks. The amount runs from 1 to [Repeat.MAX_INTERVAL].
 * - "every" and weekdays, full or short, joined by spaces, commas or "and": "every mon wed",
 *   "every monday and thursday", "every tue, thu".
 * - After a week, month or year unit, an optional day: "every 2 weeks on mon wed", "every month on the
 *   5th", "every year on 29 feb" or "on feb 29". Without one the day comes from the task's date
 *   ([RepeatValue]).
 * - One word: "daily", "weekly", "monthly", "yearly", with the same optional day. Like a short weekday it
 *   needs context: a day after it, a time or date right after it, or being the last word (tags aside).
 *   "Daily standup notes" stays a title; "Water plants daily" and "Standup daily 9am" repeat.
 *
 * Like a relative day, a capitalised "Every" or "Daily" in the middle of the line is a name ("Read Every
 * Day book", "Buy The Daily"). At the start of the line it counts, as "Tomorrow" does: the parser cannot
 * tell "Every day counts" from "Every monday call mum", so the first reads as a daily "counts" and one tap
 * un-recognises it. "everyday" in one word is never a repeat; it is the adjective in "everyday carry".
 * "every so often" and "every time" name no unit and stay text.
 */
internal object RepeatMatchers {
    val all: List<Matcher> = listOf(Matcher(::every), Matcher(::oneWord))

    private class Hit(val end: Int, val value: RepeatValue)

    private fun every(ctx: ParseContext, index: Int): Candidate? {
        val token = ctx.tokens[index]
        if (token.word != Vocabulary.EVERY || (index > 0 && token.isCapitalised)) return null
        val hit = weekdays(ctx, index + 1, interval = 1) ?: units(ctx, index + 1) ?: return null
        return Candidate(SpanKind.REPEAT, index, hit.end, repeat = hit.value)
    }

    private fun oneWord(ctx: ParseContext, index: Int): Candidate? {
        val token = ctx.tokens[index]
        val unit = Vocabulary.repeatWords[token.word] ?: return null
        if (index > 0 && token.isCapitalised) return null
        val hit = withDay(ctx, unit, interval = 1, at = index + 1)
        val counts = hit.end > index + 1 || ctx.isLastWord(index) || whenStartsAt(ctx, index + 1)
        return if (counts) Candidate(SpanKind.REPEAT, index, hit.end, repeat = hit.value) else null
    }

    /** A date or a time starts at [at], as in "daily 9am" or "weekly friday". */
    private fun whenStartsAt(ctx: ParseContext, at: Int): Boolean {
        if (at >= ctx.tokens.size) return false
        val matchers = TimeMatchers.combined + DateMatchers.all
        return TimeMatchers.startsAt(ctx, at) || matchers.any { it.match(ctx, at) != null }
    }

    /** "weekday", or a unit with an optional amount and day. */
    private fun units(ctx: ParseContext, at: Int): Hit? {
        if (ctx.word(at) == Vocabulary.WEEKDAY) return Hit(at + 1) { Repeat.Weekdays }
        val (interval, unit, end) = intervalAndUnit(ctx, at) ?: return null
        return withDay(ctx, unit, interval, end)
    }

    /** "day", "other week", "3 days", "2w": the interval, the unit and where it ends. */
    private fun intervalAndUnit(ctx: ParseContext, at: Int): Triple<Int, ChronoUnit, Int>? {
        val word = ctx.word(at)
        Vocabulary.repeatUnits[word]?.let { return Triple(1, it, at + 1) }
        return if (word == Vocabulary.OTHER) {
            Vocabulary.repeatUnits[ctx.word(at + 1)]?.let { Triple(2, it, at + 2) }
        } else {
            counted(ctx, at)
        }
    }

    /** "3 days", "2w", "6 months". */
    private fun counted(ctx: ParseContext, at: Int): Triple<Int, ChronoUnit, Int>? {
        val (amount, unitWord, end) = Offsets.amountAndUnit(ctx, at) ?: return null
        val unit = unitOf(unitWord) ?: return null
        return if (amount in 1..Repeat.MAX_INTERVAL) Triple(amount.toInt(), unit, end) else null
    }

    private fun unitOf(word: String?): ChronoUnit? = when (word) {
        in Vocabulary.dayUnits -> ChronoUnit.DAYS
        in Vocabulary.weekUnits -> ChronoUnit.WEEKS
        in Vocabulary.monthUnits -> ChronoUnit.MONTHS
        in Vocabulary.yearUnits -> ChronoUnit.YEARS
        else -> null
    }

    /** The unit's own day if one follows at [at] ("on mon wed", "on the 5th"), else the anchored repeat. */
    private fun withDay(ctx: ParseContext, unit: ChronoUnit, interval: Int, at: Int): Hit {
        val named = if (ctx.word(at) != ON) {
            null
        } else {
            when (unit) {
                ChronoUnit.WEEKS -> weekdays(ctx, at + 1, interval)
                ChronoUnit.MONTHS -> dayOfMonth(ctx, at + 1, interval)
                ChronoUnit.YEARS -> dayOfYear(ctx, at + 1, interval)
                else -> null
            }
        }
        return named ?: Hit(at, anchored(unit, interval))
    }

    private fun anchored(unit: ChronoUnit, interval: Int): RepeatValue = when (unit) {
        ChronoUnit.DAYS -> RepeatValue { Repeat.Daily(interval) }
        ChronoUnit.WEEKS -> RepeatValue { Repeat.Weekly(interval, setOf(it.dayOfWeek)) }
        ChronoUnit.MONTHS -> RepeatValue { Repeat.Monthly(interval, it.dayOfMonth) }
        else -> RepeatValue { Repeat.Yearly(interval, it.month, it.dayOfMonth) }
    }

    /** "mon wed", "monday and thursday", "tue, thu". Short forms count here: "every" is their context. */
    private fun weekdays(ctx: ParseContext, at: Int, interval: Int): Hit? {
        val days = mutableSetOf<DayOfWeek>()
        var end = at
        while (true) {
            val dayAt = if (days.isNotEmpty() && ctx.word(end) == Vocabulary.AND) end + 1 else end
            val word = ctx.word(dayAt)
            val day = Vocabulary.fullWeekdays[word] ?: Vocabulary.shortWeekdays[word] ?: break
            days += day
            end = dayAt + 1
        }
        return if (days.isEmpty()) null else Hit(end) { Repeat.Weekly(interval, days) }
    }

    /** "the 5th", "5th", "5"; not "5 dec" or "5th of dec", which name a date. */
    private fun dayOfMonth(ctx: ParseContext, at: Int, interval: Int): Hit? {
        val dayAt = if (ctx.word(at) == THE) at + 1 else at
        val day = DateMatchers.dayOf(ctx.word(dayAt)) ?: return null
        val after = ctx.word(dayAt + 1)
        if (after == OF || after in Vocabulary.months) return null
        return Hit(dayAt + 1) { Repeat.Monthly(interval, day) }
    }

    /** "29 feb", "the 29th of feb", "feb 29". */
    private fun dayOfYear(ctx: ParseContext, at: Int, interval: Int): Hit? {
        val start = if (ctx.word(at) == THE) at + 1 else at
        val (month, day, end) = dayThenMonth(ctx, start) ?: monthThenDay(ctx, at) ?: return null
        return if (day <= month.maxLength()) Hit(end) { Repeat.Yearly(interval, month, day) } else null
    }

    private fun dayThenMonth(ctx: ParseContext, at: Int): Triple<Month, Int, Int>? {
        val day = DateMatchers.dayOf(ctx.word(at)) ?: return null
        val monthAt = if (ctx.word(at + 1) == OF) at + 2 else at + 1
        val month = Vocabulary.months[ctx.word(monthAt)] ?: return null
        return Triple(month, day, monthAt + 1)
    }

    private fun monthThenDay(ctx: ParseContext, at: Int): Triple<Month, Int, Int>? {
        val month = Vocabulary.months[ctx.word(at)] ?: return null
        val day = DateMatchers.dayOf(ctx.word(at + 1)) ?: return null
        return Triple(month, day, at + 2)
    }

    private const val ON = "on"
    private const val THE = "the"
    private const val OF = "of"
}
