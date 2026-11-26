package com.aliraza.dailytodos.data

import androidx.room.withTransaction
import com.aliraza.dailytodos.core.model.Settings
import com.aliraza.dailytodos.core.model.Task
import com.aliraza.dailytodos.core.reminder.ReminderRules
import com.aliraza.dailytodos.data.db.AppDatabase
import com.aliraza.dailytodos.data.db.toDomain
import com.aliraza.dailytodos.data.db.toEntity
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * Ticking tasks off and reopening them: the one way a task is completed, from a row, the sheet,
 * multi-select, the focus timer or a notification. Reached through [TaskRepository.completions].
 *
 * A repeating task with a date is not closed: a done copy of it stays behind at the bottom of its list,
 * so the day's done list shows it, and the task itself moves to its next occurrence with its reminders
 * starting afresh. Every write calls [onScheduleChanged] once afterwards.
 */
class TaskCompletions internal constructor(
    private val db: AppDatabase,
    private val clock: Clock,
    private val settings: SettingsRepository,
    private val onScheduleChanged: suspend () -> Unit,
) {
    private val tasks = db.tasks()

    /** Completes [ids] in one transaction; tasks already done or deleted are left alone. Returns what changed. */
    suspend fun complete(ids: Collection<String>): Completion {
        val completion = db.withTransaction {
            val now = clock.instant()
            val today = now.atZone(clock.zone).toLocalDate()
            val open = tasks.getMany(ids).map { it.toDomain() }.filter { it.isOpen }.sortedBy { it.position }
            val nextOf = open.associateWith { it.nextOccurrence(today) }
            val closed = nextOf.filterValues { it == null }.keys.map { it.id }
            tasks.setCompleted(closed, now, now)
            val current = settings.current()
            val bottom = BottomPositions(tasks)
            val rolled = nextOf.mapNotNull { (task, next) -> next?.let { roll(task, it, current, now, bottom) } }
            Completion(closed, rolled)
        }
        onScheduleChanged()
        return completion
    }

    /**
     * Takes back a [complete]: closed tasks reopen, done copies go, and each rolled task returns to the
     * date, time and reminder state it had. Other edits made since are kept.
     */
    suspend fun undo(completion: Completion) {
        db.withTransaction {
            val now = clock.instant()
            tasks.setCompleted(completion.closed, null, now)
            tasks.deleteMany(completion.rolled.map { it.doneCopyId })
            val rows = tasks.getMany(completion.rolled.map { it.before.id }).associateBy { it.id }
            val restored = completion.rolled.mapNotNull { rolled ->
                val before = rolled.before
                rows[before.id]?.copy(
                    dueDate = before.dueDate,
                    dueTime = before.dueTime,
                    notifiedFor = before.notifiedFor,
                    snoozedUntil = before.snoozedUntil,
                    updatedAt = now,
                )
            }
            tasks.update(restored)
        }
        onScheduleChanged()
    }

    /** Reopens done tasks; undoing it is a [complete]. */
    suspend fun reopen(ids: Collection<String>) {
        val now = clock.instant()
        tasks.setCompleted(ids, null, now)
        onScheduleChanged()
    }

    /** Leaves a done copy of [task] behind and moves the task itself to [next], keeping its time. */
    private suspend fun roll(
        task: Task,
        next: LocalDate,
        rules: Settings,
        now: Instant,
        bottom: BottomPositions,
    ): Rolled {
        val copy = task.copy(
            id = UUID.randomUUID().toString(),
            repeat = null,
            position = bottom.take(task.listId),
            snoozedUntil = null,
            notifiedFor = null,
            completedAt = now,
            createdAt = now,
            updatedAt = now,
        )
        tasks.insert(copy.toEntity())
        val moved = ReminderRules.rescheduled(task.copy(dueDate = next, updatedAt = now), rules, now, clock.zone)
        tasks.update(listOf(moved.toEntity()))
        return Rolled(before = task, doneCopyId = copy.id)
    }

    /** The date a repeating task moves to when ticked on [today]; null when it simply closes. */
    private fun Task.nextOccurrence(today: LocalDate): LocalDate? {
        val due = dueDate ?: return null
        return repeat?.next(due, today)
    }
}

/**
 * What [TaskCompletions.complete] changed, so [TaskCompletions.undo] can put it back exactly.
 *
 * @property closed the tasks it marked done.
 * @property rolled the repeating tasks it moved on to their next occurrence instead.
 */
data class Completion(val closed: List<String>, val rolled: List<Rolled>)

/** A repeating task as it was before it rolled on, and the done copy left in its place. */
data class Rolled(val before: Task, val doneCopyId: String)
