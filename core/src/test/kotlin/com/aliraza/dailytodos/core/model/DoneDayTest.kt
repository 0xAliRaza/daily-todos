package com.aliraza.dailytodos.core.model

import com.aliraza.dailytodos.core.task
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class DoneDayTest {
    private val zone = ZoneId.of("Europe/Zurich")
    private val day = LocalDate.of(2026, 11, 19)

    private fun on(date: LocalDate, hour: Int, minute: Int = 0): Instant =
        date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant()

    private val report = task("report", completedAt = on(day, 15, 12))
    private val call = task("call", completedAt = on(day, 9, 30))
    private val yesterday = task("old", completedAt = on(day.minusDays(1), 23, 59))
    private val open = task("open")

    @Test
    fun theDaysDoneTasksInTheOrderTheyWereTicked() {
        val done = doneOn(day, zone, listOf(report, yesterday, call, open))
        assertEquals(listOf("call", "report"), done.tasks.map { it.task.id })
        assertEquals(listOf(LocalTime.of(9, 30), LocalTime.of(15, 12)), done.tasks.map { it.at })
    }

    @Test
    fun theDayFollowsTheZone() {
        val lateEvening = task("late", completedAt = on(day, 23, 30))
        val inTokyo = doneOn(day.plusDays(1), ZoneId.of("Asia/Tokyo"), listOf(lateEvening))
        assertEquals(listOf("late"), inTokyo.tasks.map { it.task.id })
        assertEquals(DoneDay.None, doneOn(day.plusDays(1), zone, listOf(lateEvening)))
    }

    @Test
    fun byDayKeysEveryDayWithSomethingDone() {
        val byDay = doneByDay(zone, listOf(report, yesterday, call, open))
        assertEquals(setOf(day, day.minusDays(1)), byDay.keys)
        assertEquals(listOf("call", "report"), byDay.getValue(day).tasks.map { it.task.id })
    }
}
