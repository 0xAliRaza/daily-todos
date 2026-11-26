package com.aliraza.dailytodos.core.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class FocusStatsTest {
    private val zone = ZoneId.of("Europe/Zurich")

    /** Thursday. */
    private val today = LocalDate.of(2026, 11, 19)

    private fun session(task: String?, day: LocalDate, minutes: Long, at: LocalTime = LocalTime.NOON): FocusSession {
        val ended = day.atTime(at).atZone(zone).toInstant()
        return FocusSession(task, ended.minus(Duration.ofMinutes(minutes)), ended, Duration.ofMinutes(minutes))
    }

    private val sessions = listOf(
        session("a", today, 25),
        session("a", today, 25),
        session("b", today.minusDays(1), 50),
        // Sunday: in the seven days, in this week only when weeks start on Sunday.
        session("b", today.minusDays(4), 15),
        session("gone", today.minusDays(2), 10),
        session(null, today.minusDays(20), 30),
    )
    private val names = FocusNames(
        tasks = mapOf("a" to FocusTask("Write report", "work"), "b" to FocusTask("Plan trip", "home")),
        lists = mapOf("work" to "Work", "home" to "Home"),
    )

    private fun stats(
        range: FocusRange = FocusRange.LAST_7_DAYS,
        all: List<FocusSession> = sessions,
        named: FocusNames = names,
        weekStart: DayOfWeek = DayOfWeek.MONDAY,
    ) = FocusStats.from(all, named, range, today, zone, weekStart)

    private fun minutes(n: Long) = Duration.ofMinutes(n)

    @Test
    fun eachRangeCountsItsOwnDays() {
        // range to (focus in minutes, sessions)
        val table = mapOf(
            FocusRange.LAST_7_DAYS to (125L to 5),
            FocusRange.LAST_30_DAYS to (155L to 6),
            FocusRange.ALL_TIME to (155L to 6),
        )
        table.forEach { (range, expected) ->
            val stats = stats(range)
            assertEquals("$range focus", minutes(expected.first), stats.focused)
            assertEquals("$range sessions", expected.second, stats.sessions)
        }
    }

    @Test
    fun rangeEdgesIncludeTheFirstDayAndLeaveOutTheDayBefore() {
        // range to (the oldest day it covers, the day before it)
        val table = mapOf(
            FocusRange.LAST_7_DAYS to (today.minusDays(6) to today.minusDays(7)),
            FocusRange.LAST_30_DAYS to (today.minusDays(29) to today.minusDays(30)),
        )
        table.forEach { (range, edge) ->
            val all = listOf(session("a", edge.first, 10, LocalTime.MIN), session("a", edge.second, 20, LocalTime.MAX))
            assertEquals("$range", minutes(10), stats(range, all).focused)
        }
    }

    @Test
    fun todayAndThisWeekDoNotDependOnTheRange() {
        FocusRange.entries.forEach { range ->
            val stats = stats(range)
            assertEquals(minutes(50), stats.today)
            assertEquals(minutes(110), stats.thisWeek)
        }
    }

    @Test
    fun thisWeekFollowsTheWeekStart() {
        // week start to this week's focus, with today a Thursday
        val table = mapOf(DayOfWeek.MONDAY to 110L, DayOfWeek.SUNDAY to 125L, DayOfWeek.THURSDAY to 50L)
        table.forEach { (start, expected) ->
            assertEquals("$start", minutes(expected), stats(weekStart = start).thisWeek)
        }
    }

    @Test
    fun aSessionCountsOnTheLocalDayItEnded() {
        val lateNight = session("a", today.minusDays(1), 10, LocalTime.of(23, 55))
        val stats = stats(all = listOf(lateNight))
        assertEquals(Duration.ZERO, stats.today)
        assertEquals(minutes(10), stats.bars[5].focused)
    }

    @Test
    fun dayRangesHaveABarPerDayEndingToday() {
        val week = stats(FocusRange.LAST_7_DAYS).bars
        assertEquals((6L downTo 0).map { today.minusDays(it) }, week.map { it.start })
        assertEquals(listOf(0L, 0L, 15L, 0L, 10L, 50L, 50L), week.map { it.focused.toMinutes() })
        assertEquals(listOf(today), week.filter { it.current }.map { it.start })

        val month = stats(FocusRange.LAST_30_DAYS).bars
        assertEquals(30, month.size)
        assertEquals(today.minusDays(29), month.first().start)
        assertEquals(minutes(30), month[9].focused)
        assertTrue(month.last().current)
    }

    @Test
    fun allTimeHasABarPerMonthFromTheFirstSession() {
        val all = listOf(
            session("a", LocalDate.of(2026, 8, 31), 40),
            session("a", LocalDate.of(2026, 10, 1), 15),
            session("b", LocalDate.of(2026, 10, 31), 20),
            session("b", today, 5),
        )
        val bars = stats(FocusRange.ALL_TIME, all).bars
        assertEquals((8..11).map { LocalDate.of(2026, it, 1) }, bars.map { it.start })
        assertEquals(listOf(40L, 0L, 35L, 5L), bars.map { it.focused.toMinutes() })
        assertEquals(listOf(false, false, false, true), bars.map { it.current })
    }

    @Test
    fun allTimeShowsAtMostTwoYearsOfMonthsButCountsEverything() {
        val all = listOf(session("a", today.minusYears(3), 60), session("a", today, 10))
        val stats = stats(FocusRange.ALL_TIME, all)
        assertEquals(FocusStats.MAX_MONTHS, stats.bars.size)
        assertEquals(LocalDate.of(2024, 12, 1), stats.bars.first().start)
        assertEquals(minutes(70), stats.focused)
    }

    @Test
    fun allTimeWithNothingYetIsThisMonthAlone() {
        val bars = stats(FocusRange.ALL_TIME, emptyList()).bars
        assertEquals(listOf(FocusBar(LocalDate.of(2026, 11, 1), Duration.ZERO, current = true)), bars)
    }

    @Test
    fun whereItWentListsEveryTaskWithDeletedOnesTogether() {
        val rows = stats(FocusRange.ALL_TIME).tasks
        assertEquals(listOf("Plan trip", "Write report", null), rows.map { it.name })
        assertEquals(listOf(65L, 50L, 40L), rows.map { it.focused.toMinutes() })
        assertEquals(listOf(2, 2, 2), rows.map { it.sessions })
        assertEquals(listOf(65f / 155, 50f / 155, 40f / 155), rows.map { it.share })
    }

    @Test
    fun whereItWentIsNotCutShort() {
        val many = (1..8).map { session("t$it", today, it.toLong()) }
        val named = FocusNames((1..8).associate { "t$it" to FocusTask("Task $it", "work") }, mapOf("work" to "Work"))
        assertEquals((8 downTo 1).map { "Task $it" }, stats(all = many, named = named).tasks.map { it.name })
    }

    @Test
    fun tasksWithTheSameTitleShareARow() {
        val named = FocusNames(
            tasks = mapOf(
                "x" to FocusTask("Gym", "home"),
                "y" to FocusTask("  gym ", "work"),
                "z" to FocusTask("GYM", "home"),
                "w" to FocusTask("Gym class", "home"),
            ),
            lists = mapOf("home" to "Home", "work" to "Work"),
        )
        val all = listOf(
            session("x", today, 10),
            session("y", today, 30),
            session("z", today, 5),
            session("w", today, 1),
        )
        val rows = stats(all = all, named = named).tasks
        // The spelling with the most focus names the row.
        assertEquals(
            listOf(FocusShare("gym", minutes(45), 45f / 46, 3), FocusShare("Gym class", minutes(1), 1f / 46, 1)),
            rows,
        )
    }

    @Test
    fun aTaskInAListThatIsGoneCountsAsDeleted() {
        val named = names.copy(lists = mapOf("work" to "Work"))
        val rows = stats(FocusRange.ALL_TIME, named = named).tasks
        assertEquals(listOf(null, "Write report"), rows.map { it.name })
        assertEquals(minutes(105), rows.first().focused)
    }

    @Test
    fun byListSumsEachListWithDeletedTasksTogether() {
        val all = sessions + session("c", today, 5)
        val named = names.copy(tasks = names.tasks + ("c" to FocusTask("Email", "work")))
        val rows = stats(FocusRange.ALL_TIME, all, named).lists
        assertEquals(
            listOf(
                FocusShare("Home", minutes(65), 65f / 160, 2),
                FocusShare("Work", minutes(55), 55f / 160, 3),
                FocusShare(null, minutes(40), 40f / 160, 2),
            ),
            rows,
        )
    }

    @Test
    fun aDeletedRowWithTheSameTimeComesLast() {
        val all = listOf(session(null, today, 20), session("a", today, 20))
        assertEquals(listOf("Write report", null), stats(all = all).tasks.map { it.name })
    }

    @Test
    fun anEmptyRangeStillKnowsThereIsHistory() {
        val stats = stats(all = listOf(session("a", today.minusDays(10), 30)))
        assertEquals(Duration.ZERO, stats.focused)
        assertEquals(emptyList<FocusShare>(), stats.tasks)
        assertEquals(emptyList<FocusShare>(), stats.lists)
        assertTrue(stats.hasHistory)
    }

    @Test
    fun nothingRecordedYet() {
        val stats = stats(all = emptyList())
        assertEquals(Duration.ZERO, stats.focused)
        assertEquals(7, stats.bars.size)
        assertFalse(stats.hasHistory)
    }
}
