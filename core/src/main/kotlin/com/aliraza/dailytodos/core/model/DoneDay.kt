package com.aliraza.dailytodos.core.model

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** A task ticked off on some day, [at] that wall-clock time. */
data class DoneTask(val task: Task, val at: LocalTime)

/** The tasks ticked off on one day, in the order they were ticked. */
data class DoneDay(val tasks: List<DoneTask>) {
    companion object {
        val None = DoneDay(emptyList())
    }
}

/** What was done on [day] in [zone]: the [tasks] completed that day, in completion order. */
fun doneOn(day: LocalDate, zone: ZoneId, tasks: List<Task>): DoneDay = DoneDay(
    tasks.mapNotNull { task ->
        val at = task.completedAt?.atZone(zone)?.takeIf { it.toLocalDate() == day } ?: return@mapNotNull null
        DoneTask(task, at.toLocalTime())
    }.sortedBy { it.task.completedAt },
)

/** [doneOn] for every day on which one of [tasks] was completed, by day. */
fun doneByDay(zone: ZoneId, tasks: List<Task>): Map<LocalDate, DoneDay> =
    tasks.mapNotNull { it.completedAt?.atZone(zone)?.toLocalDate() }.distinct()
        .associateWith { day -> doneOn(day, zone, tasks) }
