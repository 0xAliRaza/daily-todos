package com.aliraza.dailytodos.core.focus

import com.aliraza.dailytodos.core.time.startOfWeek
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * One stretch of focus on a task, as recorded when it ended. [taskId] is null once the task was deleted
 * for good; its time still counts in the totals.
 */
data class FocusSession(val taskId: String?, val startedAt: Instant, val endedAt: Instant, val focused: Duration)

/** A task as Focus stats names it: its title and the list it is in. */
data class FocusTask(val title: String, val listId: String)

/**
 * What sessions are named by: the [tasks] that still exist and the [lists] that still exist (names by id).
 * A session of any other task, or of a task in any other list, counts as deleted.
 */
data class FocusNames(val tasks: Map<String, FocusTask> = emptyMap(), val lists: Map<String, String> = emptyMap())

/** The stretch of time Focus stats looks at; the days end today. [days] is null for all time. */
enum class FocusRange(val days: Long?) {
    LAST_7_DAYS(7),
    LAST_30_DAYS(30),
    ALL_TIME(null),
}

/** One bar of the chart: a day, or for all time the month starting on [start]. [current] is today or this month. */
data class FocusBar(val start: LocalDate, val focused: Duration, val current: Boolean)

/**
 * One row of "Where it went" or "By list": its [name], null for the deleted tasks together, the [focused]
 * time in the range, its [share] of the range's total (0 to 1) and the [sessions] that make it up.
 */
data class FocusShare(val name: String?, val focused: Duration, val share: Float, val sessions: Int)

/** What the Focus stats screen shows for one [range]. Plain totals: no points, no streaks. */
data class FocusStats(
    val range: FocusRange,
    /** Focus in the range: the headline, and what the comparison is made with. */
    val focused: Duration,
    /** Sessions in the range. */
    val sessions: Int,
    val today: Duration,
    val thisWeek: Duration,
    /** Oldest first: a bar per day for the day ranges, a bar per month (at most [MAX_MONTHS]) for all time. */
    val bars: List<FocusBar>,
    /** Every task with focus in the range, the most first; tasks with the same title share one row. */
    val tasks: List<FocusShare>,
    /** The same time by list, the most first. */
    val lists: List<FocusShare>,
    /** Whether any focus was ever recorded, so an empty range can tell "not lately" from "not yet". */
    val hasHistory: Boolean,
) {
    companion object {
        /** All time shows the last two years by month; older focus still counts in the totals. */
        const val MAX_MONTHS = 24

        /**
         * The stats for [range] from every recorded session, on [today] in [zone] for weeks starting on
         * [weekStart]. A session counts on the day it ended.
         */
        fun from(
            sessions: List<FocusSession>,
            names: FocusNames,
            range: FocusRange,
            today: LocalDate,
            zone: ZoneId,
            weekStart: DayOfWeek,
        ): FocusStats {
            val dated = sessions.map { DatedSession(it, it.endedAt.atZone(zone).toLocalDate()) }
            val inRange = range.days?.let { days ->
                val first = today.minusDays(days - 1)
                dated.filter { it.day in first..today }
            } ?: dated
            val focused = inRange.total()
            val weekFrom = today.startOfWeek(weekStart)
            return FocusStats(
                range = range,
                focused = focused,
                sessions = inRange.size,
                today = dated.filter { it.day == today }.total(),
                thisWeek = dated.filter { it.day in weekFrom..today }.total(),
                bars = bars(range, dated, today),
                tasks = shares(inRange, focused, names::titleKey) { own -> names.mostFocusedTitle(own) },
                lists = shares(inRange, focused, names::listKey) { own -> names.listName(own.first()) },
                hasHistory = sessions.isNotEmpty(),
            )
        }

        private fun bars(range: FocusRange, sessions: List<DatedSession>, today: LocalDate): List<FocusBar> {
            val days = range.days ?: return monthBars(sessions, today)
            val byDay = sessions.groupBy { it.day }.mapValues { (_, own) -> own.total() }
            return (days - 1 downTo 0).map { back ->
                val day = today.minusDays(back)
                FocusBar(day, byDay[day] ?: Duration.ZERO, current = day == today)
            }
        }

        /** From the first session's month to this one, at most [MAX_MONTHS] of them. */
        private fun monthBars(sessions: List<DatedSession>, today: LocalDate): List<FocusBar> {
            val thisMonth = YearMonth.from(today)
            val byMonth = sessions.groupBy { YearMonth.from(it.day) }.mapValues { (_, own) -> own.total() }
            val first = byMonth.keys.minOrNull()?.coerceAtMost(thisMonth) ?: thisMonth
            val start = maxOf(first, thisMonth.minusMonths(MAX_MONTHS - 1L))
            return generateSequence(start) { it.plusMonths(1) }.takeWhile { it <= thisMonth }
                .map { month ->
                    FocusBar(month.atDay(1), byMonth[month] ?: Duration.ZERO, current = month == thisMonth)
                }
                .toList()
        }

        /**
         * The [sessions] folded into rows by [key], a null key being the deleted row, each [named] from its
         * sessions; sorted by time, the deleted row after any row with the same time.
         */
        private fun shares(
            sessions: List<DatedSession>,
            total: Duration,
            key: (FocusSession) -> String?,
            named: (List<FocusSession>) -> String?,
        ): List<FocusShare> = sessions.map { it.session }.groupBy(key)
            .map { (rowKey, own) ->
                val focused = own.sumFocus()
                val share = if (total.isZero) 0f else focused.toMillis().toFloat() / total.toMillis()
                FocusShare(rowKey?.let { named(own) }, focused, share, own.size)
            }
            .sortedWith(compareByDescending<FocusShare> { it.focused }.thenBy { it.name == null }.thenBy { it.name })
    }
}

/** A session and the local day it ended on. */
private class DatedSession(val session: FocusSession, val day: LocalDate)

private fun List<DatedSession>.total(): Duration = map { it.session }.sumFocus()

private fun List<FocusSession>.sumFocus(): Duration = fold(Duration.ZERO) { sum, s -> sum.plus(s.focused) }

private fun FocusNames.task(session: FocusSession): FocusTask? =
    session.taskId?.let(tasks::get)?.takeIf { it.listId in lists }

/** Tasks fold by title, trimmed and ignoring case; null for a deleted task. */
private fun FocusNames.titleKey(session: FocusSession): String? = task(session)?.title?.trim()?.lowercase()

private fun FocusNames.listKey(session: FocusSession): String? = task(session)?.listId

private fun FocusNames.listName(session: FocusSession): String? = task(session)?.let { lists[it.listId] }

/** The spelling a folded row shows: the one with the most focus, then the first alphabetically. */
private fun FocusNames.mostFocusedTitle(sessions: List<FocusSession>): String? = sessions
    .mapNotNull { session -> task(session)?.let { it.title.trim() to session.focused } }
    .groupBy({ it.first }, { it.second })
    .mapValues { (_, spent) -> spent.fold(Duration.ZERO, Duration::plus) }
    .entries
    .sortedWith(compareByDescending<Map.Entry<String, Duration>> { it.value }.thenBy { it.key })
    .firstOrNull()?.key
