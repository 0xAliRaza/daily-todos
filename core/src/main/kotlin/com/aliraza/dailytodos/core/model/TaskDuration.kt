package com.aliraza.dailytodos.core.model

import java.time.Duration

/** The rules for a task's planned length ([Task.duration]). */
object TaskDuration {
    val MIN: Duration = Duration.ofMinutes(1)

    /** A day: a longer plan is not one sitting. */
    val MAX: Duration = Duration.ofHours(24)

    fun isValid(duration: Duration): Boolean = duration >= MIN && duration <= MAX
}

/**
 * How far focus on a task has come towards its [planned] length: [focused] is the focus that counts
 * towards it ([of]).
 */
data class PlanProgress(val planned: Duration, val focused: Duration) {
    val left: Duration get() = (planned - focused).coerceAtLeast(Duration.ZERO)

    val reached: Boolean get() = focused >= planned

    /** The share done, 0 to 1, for a progress ring. */
    val fraction: Float get() = (focused.toMillis().toFloat() / planned.toMillis()).coerceIn(0f, 1f)

    /**
     * The length of the next focus round: the [picked] one, cut to what is left of the plan (in whole
     * minutes, rounded up) so the round ends on it. Once the plan is reached the picked length stands.
     */
    fun roundMinutes(picked: Int): Int {
        if (reached) return picked
        val leftMinutes = (left.seconds + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE
        return minOf(picked.toLong(), leftMinutes.coerceAtLeast(1)).toInt()
    }

    companion object {
        private const val SECONDS_PER_MINUTE = 60L

        /**
         * The progress of [task], or null with no plan. A one-off task counts all its focus; a repeating
         * one only [focusedToday], since its focus stays with it from one occurrence to the next.
         */
        fun of(task: Task, focusedAll: Duration, focusedToday: Duration): PlanProgress? {
            val planned = task.duration ?: return null
            return PlanProgress(planned, if (task.repeat != null) focusedToday else focusedAll)
        }
    }
}
