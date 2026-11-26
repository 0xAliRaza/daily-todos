package com.aliraza.dailytodos.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class TaskDurationTest {
    private val all = Duration.ofMinutes(200)
    private val today = Duration.ofMinutes(20)
    private val hour = Duration.ofHours(1)
    private val task = Task(
        id = "t",
        listId = "l",
        title = "Write report",
        duration = hour,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
    )

    @Test
    fun aOneOffTaskCountsAllItsFocus() {
        assertEquals(PlanProgress(hour, all), PlanProgress.of(task, all, today))
    }

    @Test
    fun aRepeatingTaskCountsTodaysFocusOnly() {
        val daily = task.copy(repeat = Repeat.Daily(1))
        assertEquals(PlanProgress(hour, today), PlanProgress.of(daily, all, today))
    }

    @Test
    fun aTaskWithNoPlanHasNoProgress() {
        assertNull(PlanProgress.of(task.copy(duration = null), all, today))
    }

    @Test
    fun whatIsLeftStopsAtZero() {
        assertEquals(Duration.ofMinutes(40), PlanProgress(hour, today).left)
        assertEquals(Duration.ZERO, PlanProgress(hour, all).left)
        assertTrue(PlanProgress(hour, hour).reached)
        assertFalse(PlanProgress(hour, today).reached)
        assertEquals(1f, PlanProgress(hour, all).fraction)
    }

    @Test
    fun theNextRoundEndsOnThePlan() {
        assertEquals(25, PlanProgress(hour, today).roundMinutes(25))
        assertEquals(40, PlanProgress(hour, today).roundMinutes(50))
        // 19.5 minutes left round up, so the round still covers them.
        assertEquals(20, PlanProgress(hour, Duration.ofSeconds(40 * 60 + 30)).roundMinutes(50))
        assertEquals(1, PlanProgress(hour, Duration.ofSeconds(59 * 60 + 50)).roundMinutes(50))
        assertEquals(50, PlanProgress(hour, hour).roundMinutes(50))
    }

    @Test
    fun aLengthRunsFromAMinuteToADay() {
        assertTrue(TaskDuration.isValid(Duration.ofMinutes(1)))
        assertTrue(TaskDuration.isValid(Duration.ofHours(24)))
        assertFalse(TaskDuration.isValid(Duration.ZERO))
        assertFalse(TaskDuration.isValid(Duration.ofMinutes(1441)))
    }
}
