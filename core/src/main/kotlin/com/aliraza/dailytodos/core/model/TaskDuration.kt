package com.aliraza.dailytodos.core.model

import java.time.Duration

/** The rules for a task's planned length ([Task.duration]). */
object TaskDuration {
    val MIN: Duration = Duration.ofMinutes(1)

    /** A day: a longer plan is not one sitting. */
    val MAX: Duration = Duration.ofHours(24)

    fun isValid(duration: Duration): Boolean = duration >= MIN && duration <= MAX
}
