package com.aliraza.dailytodos.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration

class TaskDurationTest {
    @Test
    fun aLengthRunsFromAMinuteToADay() {
        assertTrue(TaskDuration.isValid(Duration.ofMinutes(1)))
        assertTrue(TaskDuration.isValid(Duration.ofHours(24)))
        assertFalse(TaskDuration.isValid(Duration.ZERO))
        assertFalse(TaskDuration.isValid(Duration.ofMinutes(1441)))
    }
}
