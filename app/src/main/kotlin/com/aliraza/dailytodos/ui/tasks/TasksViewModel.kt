package com.aliraza.dailytodos.ui.tasks

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aliraza.dailytodos.R
import com.aliraza.dailytodos.core.model.DoneDay
import com.aliraza.dailytodos.core.model.NewTask
import com.aliraza.dailytodos.core.model.Settings
import com.aliraza.dailytodos.core.model.Subtask
import com.aliraza.dailytodos.core.model.Task
import com.aliraza.dailytodos.core.model.TaskList
import com.aliraza.dailytodos.core.parse.ParseResult
import com.aliraza.dailytodos.core.parse.QuickAddInput
import com.aliraza.dailytodos.core.parse.QuickAddParser
import com.aliraza.dailytodos.core.sort.TaskOrdering
import com.aliraza.dailytodos.core.sort.TodaySections
import com.aliraza.dailytodos.data.ListRepository
import com.aliraza.dailytodos.data.SettingsRepository
import com.aliraza.dailytodos.data.SubtaskProgress
import com.aliraza.dailytodos.data.SubtaskRepository
import com.aliraza.dailytodos.data.TaskRepository
import com.aliraza.dailytodos.ui.components.phoneFirstDay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What an undoable action did, in words: [many] counts the tasks, [one] names the single one. */
enum class UndoAction(@param:PluralsRes val many: Int, @param:StringRes val one: Int?) {
    COMPLETED(R.plurals.undo_completed, R.string.undo_completed_named),
    REOPENED(R.plurals.undo_reopened, R.string.undo_reopened_named),
    DELETED(R.plurals.undo_deleted, R.string.undo_deleted_named),
    RESCHEDULED(R.plurals.undo_rescheduled, R.string.undo_rescheduled_named),
    MOVED(R.plurals.undo_moved, R.string.undo_moved_named),
    REORDERED(R.plurals.undo_reordered, null),
    LIST_DELETED(R.plurals.undo_list_deleted, R.string.undo_deleted_named),
}

/**
 * Something just done that the snackbar offers to undo: [count] tasks, the [title] of the one task (or
 * list) when only one was touched, and the list they went to ([target]) for a move.
 */
data class UndoEvent(
    val action: UndoAction,
    val count: Int,
    val title: String? = null,
    val target: String? = null,
    val where: Placement? = null,
    val undo: () -> Unit,
) {
    /** The snackbar's words: "“Call bank” completed" for one named task, "3 tasks completed" otherwise. */
    fun text(resources: Resources): String {
        val one = action.one
        return if (title != null && one != null) {
            resources.getString(one, title, target)
        } else {
            resources.getQuantityString(action.many, count, count, target)
        }
    }
}

/**
 * Where a task ended up after adding or rescheduling: on [date], or undated in its list. The snackbar
 * names it, so a task that leaves the screen in front never vanishes without a word.
 */
data class Placement(val title: String, val date: LocalDate?, val listId: String, val listName: String)

/** One day in Upcoming; [tasks] is empty for a free day. */
data class UpcomingDay(val date: LocalDate, val tasks: List<Task>)

/**
 * Every task screen: Today, Upcoming, a list, Search, the task sheet and multi-select. One view model,
 * because the screens share the same streams and the same undo.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class TasksViewModel(
    private val tasks: TaskRepository,
    private val subtasks: SubtaskRepository,
    private val listRepo: ListRepository,
    settingsRepo: SettingsRepository,
    private val clock: Clock,
) : ViewModel() {

    /** The wall-clock minute, so "late" times and the date roll over while the app is open. */
    val now: StateFlow<LocalDateTime> = flow {
        while (true) {
            emit(LocalDateTime.now(clock).withSecond(0).withNano(0))
            delay(Duration.ofSeconds(TICK_SECONDS).toMillis())
        }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, LocalDateTime.now(clock))

    /** The lists as stored; null until the database first answers. */
    private val storedLists: StateFlow<List<TaskList>?> = listRepo.observe().loading(SharingStarted.Eagerly)

    val lists: StateFlow<List<TaskList>> = storedLists.filterNotNull()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The settings as stored; null until the database first answers. */
    private val storedSettings: StateFlow<Settings?> = settingsRepo.observe().loading(SharingStarted.Eagerly)

    /** The settings, at their defaults until the stored ones arrive (see [ready]). */
    val settings: StateFlow<Settings> = storedSettings.filterNotNull()
        .stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    /** How tasks sort, from the stored lists: none before they load, so the first tasks shown are in order. */
    private val ordering = storedLists.filterNotNull().map { all ->
        TaskOrdering(all.associate { it.id to it.position })
    }

    private val openDated = tasks.observeOpenDated()

    private val today = now.map { it.toLocalDate() }.distinctUntilChanged()

    val todaySections: StateFlow<TodaySections?> = combine(openDated, ordering, today) { open, order, date ->
        order.today(open, date)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    /** Every open task dated after today, grouped by day in time order. */
    val upcoming: StateFlow<Map<LocalDate, List<Task>>?> = combine(openDated, ordering, today) { open, order, date ->
        order.day(open.filter { it.dueDate?.isAfter(date) == true }).groupBy { it.dueDate!! }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    /** Every open dated task, past days included, grouped by day in time order: the calendar's data. */
    val byDay: StateFlow<Map<LocalDate, List<Task>>?> = combine(openDated, ordering) { open, order ->
        order.day(open).groupBy { it.dueDate!! }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    /** Today's done tasks as stored; null until the database first answers. */
    private val storedDoneToday: StateFlow<List<Task>?> = today.flatMapLatest { tasks.observeCompletedOn(it) }
        .loading(SharingStarted.WhileSubscribed(STOP_MS))

    /** Today's done tasks, for the folded section under Today. */
    val completedToday: StateFlow<List<Task>> = storedDoneToday.filterNotNull()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    /**
     * True once the screen the app opens on has its first real data: the stored settings, so the theme and
     * accent are the user's, and Today's open and done tasks. The activity holds its first frame until
     * then, so a cold start never shows the default look or an empty Today before snapping to the real
     * one. A read slower than [READY_TIMEOUT_MS] ends the wait, so the app is never left blank.
     */
    val ready: StateFlow<Boolean> = flow {
        withTimeoutOrNull(READY_TIMEOUT_MS) {
            combine(storedSettings, todaySections, storedDoneToday) { stored, open, done ->
                stored != null && open != null && done != null
            }.first { it }
        }
        emit(true)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun completedInList(listId: String): Flow<List<Task>> = tasks.observeCompletedInList(listId)

    /** What was done on each day from [first] to [last], for the calendar's month. */
    fun doneBetween(first: LocalDate, last: LocalDate): Flow<Map<LocalDate, DoneDay>> =
        tasks.done.observeBetween(first, last)

    /** Open tasks per list id, for the Lists screen. */
    val listCounts: StateFlow<Map<String, Int>> = tasks.observeOpenCounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyMap())

    fun listTasks(listId: String): Flow<List<Task>> =
        combine(tasks.observeOpenInList(listId), ordering) { open, order -> order.list(open) }

    val query = MutableStateFlow("")

    val results: StateFlow<List<Task>> = query
        .debounce(SEARCH_DEBOUNCE_MS)
        .flatMapLatest { q -> if (q.isBlank()) flowOf(emptyList()) else tasks.search(q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    private val undoEvents = MutableSharedFlow<UndoEvent>(extraBufferCapacity = 1)
    val undo: SharedFlow<UndoEvent> = undoEvents

    // Quick add

    /** Reads [text] in the add bar, leaving the [excluded] words as title. */
    fun parse(text: String, excluded: Set<IntRange> = emptySet()): ParseResult = QuickAddParser.parse(
        QuickAddInput(
            text,
            LocalDateTime.now(clock),
            listNames = lists.value.map { it.name },
            excluded = excluded,
            weekStart = settings.value.weekStart.resolve(phoneFirstDay()),
        ),
    )

    /**
     * The list a new task goes to: the one [ParseResult.listName] names (a typed tag, or the add bar's list
     * chip), else the default one. Null for a list a tag asks to create, which isn't there yet.
     */
    private fun targetList(parsed: ParseResult): TaskList? {
        if (parsed.newList) return null
        val all = lists.value
        return all.firstOrNull { it.name == parsed.listName } ?: all.firstOrNull { it.isDefault }
    }

    private val addedEvents = MutableSharedFlow<Placement>(extraBufferCapacity = 1)

    /** Each task just added, with where it went; the shell says so when that is off the screen in front. */
    val added: SharedFlow<Placement> = addedEvents

    /** Adds the task the line reads as: its date and time, repeat, length, priority and list, and nothing else. */
    fun add(parsed: ParseResult) {
        if (parsed.title.isBlank()) return
        viewModelScope.launch {
            // "#name" that matched no list makes it now; the repository reuses one of that name made meanwhile.
            val created = parsed.listName?.takeIf { parsed.newList }?.let { listRepo.create(it) }
            val task = tasks.addTask(
                NewTask(
                    title = parsed.title,
                    listId = created?.id ?: targetList(parsed)?.id,
                    priority = parsed.priority,
                    dueDate = parsed.date,
                    dueTime = parsed.time,
                    repeat = parsed.repeat,
                    duration = parsed.duration,
                ),
            )
            addedEvents.tryEmit(placementOf(task))
        }
    }

    /** Where [task] sits now. A list made a moment ago may not be in [lists] yet, so it's read if missing. */
    private suspend fun placementOf(task: Task): Placement {
        val list =
            lists.value.firstOrNull { it.id == task.listId } ?: listRepo.all().firstOrNull { it.id == task.listId }
        return Placement(task.title, task.dueDate, task.listId, list?.name.orEmpty())
    }

    // Task actions, each with undo

    fun setDone(ids: Collection<String>, done: Boolean) {
        if (ids.isEmpty()) return
        val batch = ids.toList()
        val completions = tasks.completions
        viewModelScope.launch {
            val title = titleOfOne(batch)
            val event = if (done) {
                // Undo also takes back a repeating task's roll: the done copy goes, the task returns.
                val completion = completions.complete(batch)
                UndoEvent(UndoAction.COMPLETED, batch.size, title) {
                    viewModelScope.launch { completions.undo(completion) }
                }
            } else {
                completions.reopen(batch)
                UndoEvent(UndoAction.REOPENED, batch.size, title) {
                    viewModelScope.launch { completions.complete(batch) }
                }
            }
            undoEvents.tryEmit(event)
        }
    }

    fun delete(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val batch = ids.toList()
        viewModelScope.launch {
            val title = titleOfOne(batch)
            tasks.setDeleted(batch, deleted = true)
            undoEvents.tryEmit(
                UndoEvent(UndoAction.DELETED, batch.size, title) {
                    viewModelScope.launch { tasks.setDeleted(batch, false) }
                },
            )
        }
    }

    fun reorder(before: List<String>, after: List<String>) {
        if (before == after) return
        viewModelScope.launch {
            tasks.reorder(after)
            undoEvents.tryEmit(
                UndoEvent(UndoAction.REORDERED, 1) { viewModelScope.launch { tasks.reorder(before) } },
            )
        }
    }

    /** Moves [ids] to [date] (null for no date) keeping their times; undo puts each back where it was. */
    fun reschedule(ids: List<String>, date: LocalDate?) {
        if (ids.isEmpty()) return
        redate(ids) { it.movedTo(date) }
    }

    /** Sets one task's [date] and [time] together, as the task sheet does, with the same undo. */
    fun setWhen(id: String, date: LocalDate?, time: LocalTime?) {
        redate(listOf(id)) { it.copy(dueDate = date, dueTime = if (date == null) null else time) }
    }

    /**
     * Applies a date change to [ids] and offers undo, naming where the task went (or where several went,
     * when they share a day). Undo restores each task's date and time.
     */
    private fun redate(ids: List<String>, change: (Task) -> Task) {
        viewModelScope.launch {
            val before = tasks.updateTasks(ids, change).associateBy { it.id }
            if (before.isEmpty()) return@launch
            val after = before.values.map(change)
            val where = after.singleOrNull()?.let { placementOf(it) }
                ?: after.map { it.dueDate }.distinct().singleOrNull()?.let { Placement("", it, "", "") }
            undoEvents.tryEmit(
                UndoEvent(UndoAction.RESCHEDULED, before.size, before.values.singleOrNull()?.title, where = where) {
                    viewModelScope.launch {
                        tasks.updateTasks(before.keys) { now ->
                            val was = before.getValue(now.id)
                            now.copy(dueDate = was.dueDate, dueTime = was.dueTime)
                        }
                    }
                },
            )
        }
    }

    /**
     * Moves [ids] to the list [listId], each to the bottom there; undo puts each back in its own list at
     * its old place. Tasks already in that list stay as they are and aren't counted.
     */
    fun moveToList(ids: Collection<String>, listId: String) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val moved = tasks.updateTasks(ids) { it.copy(listId = listId) }.filter { it.listId != listId }
            if (moved.isEmpty()) return@launch
            val target = lists.value.firstOrNull { it.id == listId }?.name.orEmpty()
            undoEvents.tryEmit(
                UndoEvent(UndoAction.MOVED, moved.size, moved.singleOrNull()?.title, target) {
                    viewModelScope.launch { moveBack(moved) }
                },
            )
        }
    }

    /** Puts each of [before] back in its list, then at its old position, which the move back reset. */
    private suspend fun moveBack(before: List<Task>) {
        val was = before.associateBy { it.id }
        tasks.updateTasks(was.keys) { it.copy(listId = was.getValue(it.id).listId) }
        tasks.updateTasks(was.keys) { it.copy(position = was.getValue(it.id).position) }
    }

    /** The title of the one task in [ids], to name it in the snackbar; null for several. */
    private suspend fun titleOfOne(ids: List<String>): String? = ids.singleOrNull()?.let { tasks.task(it)?.title }

    fun update(id: String, change: (Task) -> Task) {
        viewModelScope.launch { tasks.updateTask(id, change) }
    }

    // Task sheet

    fun observeTask(id: String): Flow<Task?> = tasks.observeTask(id)

    fun observeSubtasks(taskId: String): Flow<List<Subtask>> = subtasks.observe(taskId)

    /** Sub-task counts for every task that has some, so rows can show "1/3". */
    val subtaskProgress: StateFlow<Map<String, SubtaskProgress>> = subtasks.observeProgress()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyMap())

    fun addSubtask(taskId: String, title: String) {
        if (title.isBlank()) return
        viewModelScope.launch { subtasks.add(taskId, title.trim()) }
    }

    fun setSubtaskDone(subtask: Subtask, done: Boolean) {
        viewModelScope.launch { subtasks.update(subtask.copy(done = done)) }
    }

    /** Deletes [subtask], with undo putting it back in its place. */
    fun deleteSubtask(subtask: Subtask) {
        viewModelScope.launch {
            subtasks.delete(subtask.id)
            undoEvents.tryEmit(
                UndoEvent(UndoAction.DELETED, 1, subtask.title) { viewModelScope.launch { subtasks.update(subtask) } },
            )
        }
    }

    // Lists

    fun createList(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { listRepo.create(name) }
    }

    /** Deletes a list and its tasks, with undo. The default list is refused further down. */
    fun deleteList(id: String) {
        viewModelScope.launch {
            val name = lists.value.firstOrNull { it.id == id }?.name
            listRepo.setDeleted(id, deleted = true)
            undoEvents.tryEmit(
                UndoEvent(
                    UndoAction.LIST_DELETED,
                    1,
                    name,
                ) { viewModelScope.launch { listRepo.setDeleted(id, false) } },
            )
        }
    }

    fun renameList(id: String, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { listRepo.rename(id, name) }
    }

    /** This flow, shared while [started], as a state that is null until its first value. */
    private fun <T : Any> Flow<T>.loading(started: SharingStarted): StateFlow<T?> =
        stateIn(viewModelScope, started, null)

    private companion object {
        const val STOP_MS = 5_000L
        const val READY_TIMEOUT_MS = 1_000L
        const val TICK_SECONDS = 15L
        const val SEARCH_DEBOUNCE_MS = 120L
    }
}
