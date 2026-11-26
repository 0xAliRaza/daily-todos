package com.aliraza.dailytodos.ui.focus

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aliraza.dailytodos.R
import com.aliraza.dailytodos.core.focus.FocusNames
import com.aliraza.dailytodos.core.focus.FocusPresets
import com.aliraza.dailytodos.core.focus.FocusRange
import com.aliraza.dailytodos.core.focus.FocusStats
import com.aliraza.dailytodos.core.focus.FocusTimer
import com.aliraza.dailytodos.core.model.NewTask
import com.aliraza.dailytodos.core.model.PlanProgress
import com.aliraza.dailytodos.core.model.Settings
import com.aliraza.dailytodos.core.model.Task
import com.aliraza.dailytodos.core.model.TimerSignal
import com.aliraza.dailytodos.data.ListRepository
import com.aliraza.dailytodos.data.SettingsRepository
import com.aliraza.dailytodos.data.TaskFocusTotal
import com.aliraza.dailytodos.data.TaskRepository
import com.aliraza.dailytodos.data.TimerRepository
import com.aliraza.dailytodos.ui.components.AppIcons
import com.aliraza.dailytodos.ui.components.phoneFirstDay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The focus timer of one task at a time, and the focus stats. The countdown on screen is only a display;
 * the scheduler ends the rounds and records them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FocusViewModel(
    private val timers: TimerRepository,
    private val tasks: TaskRepository,
    lists: ListRepository,
    private val settingsRepo: SettingsRepository,
    private val clock: Clock,
) : ViewModel() {
    val timer: StateFlow<FocusTimer> = timers.observe().stateIn(viewModelScope, SharingStarted.Eagerly, FocusTimer.Idle)

    val settings: StateFlow<Settings> = settingsRepo.observe().stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        Settings(),
    )

    /** The title of the task the timer is busy with, for the now-focusing bar; null while idle. */
    val activeTitle: StateFlow<String?> = timer.map { t -> t.taskId.takeIf { t.isActive } }
        .distinctUntilChanged()
        .flatMapLatest { id -> id?.let { tasks.observeTask(it).map { task -> task?.title } } ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val statsRange = MutableStateFlow(FocusRange.LAST_7_DAYS)

    /** What sessions are named by: the tasks and lists that still exist. */
    private val focusNames: Flow<FocusNames> =
        combine(tasks.observeNamedTasks(), lists.observe()) { kept, all ->
            FocusNames(kept, all.associate { it.id to it.name })
        }

    /** The week start as the stats count "this week": the setting, or the phone's own. */
    private val weekStart: Flow<DayOfWeek> =
        settings.map { it.weekStart.resolve(phoneFirstDay()) }.distinctUntilChanged()

    /** Focus stats for the picked range; see [pickStatsRange]. */
    val stats: StateFlow<FocusStats> =
        combine(timers.observeSessions(), focusNames, statsRange, weekStart) { sessions, names, range, firstDay ->
            FocusStats.from(sessions, names, range, LocalDate.now(clock), clock.zone, firstDay)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_MS),
            FocusStats.from(
                emptyList(),
                FocusNames(),
                statsRange.value,
                LocalDate.now(clock),
                clock.zone,
                DayOfWeek.MONDAY,
            ),
        )

    /** Shows the stats for [range]: the last 7 days, 30 days or all time. */
    fun pickStatsRange(range: FocusRange) {
        statsRange.value = range
    }

    fun now(): Instant = clock.instant()

    /** The device's zone, read each time, so the end times on screen follow a time-zone change. */
    val zone: ZoneId get() = clock.zone

    fun today(): LocalDate = LocalDate.now(clock)

    fun task(id: String): Flow<Task?> = tasks.observeTask(id)

    /**
     * What the Focus tab offers to focus on: today's open tasks (overdue ones included) while [query] is
     * blank, else the open tasks it matches.
     */
    fun suggestions(query: String): Flow<List<Task>> = if (query.isBlank()) {
        tasks.observeOpenDated().map { open -> open.filter { it.dueDate?.let { day -> day <= today() } == true } }
    } else {
        tasks.search(query).map { found -> found.filter { it.isOpen } }
    }

    /**
     * The task to focus on for a typed [title]: an open task going by it (ignoring case), so "do nothing"
     * typed again adds to the same task, else a new one, undated in the default list. Returns its id.
     */
    suspend fun focusOn(title: String): String {
        val name = title.trim()
        val matches = tasks.search(name).first()
        val same = matches.firstOrNull { it.isOpen && it.title.trim().equals(name, ignoreCase = true) }
        return same?.id ?: tasks.addTask(NewTask(name)).id
    }

    fun focused(taskId: String): Flow<TaskFocusTotal> = timers.observeTaskFocus(taskId)

    /** How far focus on the task has come towards its planned length; null with no plan. */
    fun plan(taskId: String): Flow<PlanProgress?> =
        tasks.observeTask(taskId).flatMapLatest { task -> task?.let(timers::observePlan) ?: flowOf(null) }

    /** Starts a round of [minutes] on [taskId]. */
    fun start(taskId: String, minutes: Int) = launch { timers.start(taskId, minutes) }

    fun startBreak() = launch { timers.startBreak() }

    fun skipBreak() = launch { timers.skipBreak() }

    fun pause() = launch { timers.pause() }

    fun resume() = launch { timers.resume() }

    fun stop() = launch { timers.stop() }

    /** Picks the focus length; one that is not a preset also becomes the fourth chip. */
    fun setFocusMinutes(minutes: Int) = launch {
        settingsRepo.update { s ->
            val picked = minutes.coerceIn(Settings.FOCUS_MINUTES_RANGE)
            s.copy(
                focusMinutes = picked,
                focusCustomMinutes = FocusPresets.customAfter(FocusPresets.FOCUS, s.focusCustomMinutes, picked),
            )
        }
    }

    /** Picks the break length; one that is not a preset also becomes the fourth chip. */
    fun setBreakMinutes(minutes: Int) = launch {
        settingsRepo.update { s ->
            val picked = minutes.coerceIn(Settings.BREAK_MINUTES_RANGE)
            s.copy(
                breakMinutes = picked,
                breakCustomMinutes = FocusPresets.customAfter(FocusPresets.BREAK, s.breakCustomMinutes, picked),
            )
        }
    }

    fun setSignal(signal: TimerSignal) = launch { settingsRepo.update { it.copy(timerSignal = signal) } }

    private val noticeEvents = MutableSharedFlow<FocusNotice>(extraBufferCapacity = 1)

    /** A short word on what a tap just did, for the app's snackbar. */
    val notices: SharedFlow<FocusNotice> = noticeEvents

    /** Flips keep-screen-on from the timer and says what it now does. */
    fun setKeepScreenOn(on: Boolean) = launch {
        settingsRepo.update { it.copy(keepScreenOn = on) }
        noticeEvents.emit(keepScreenOnNotice(on))
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private companion object {
        const val STOP_MS = 5_000L
    }
}

/** A word from the timer for the snackbar: a [title] and a [detail] line (string resources) by an [icon]. */
data class FocusNotice(@param:StringRes val title: Int, @param:StringRes val detail: Int, val icon: ImageVector)

/** What the timer's caffeinated toggle says once flipped [on] or off. */
internal fun keepScreenOnNotice(on: Boolean): FocusNotice = if (on) {
    FocusNotice(R.string.caffeinated_on_title, R.string.caffeinated_on_detail, AppIcons.CupFilled)
} else {
    FocusNotice(R.string.caffeinated_off_title, R.string.caffeinated_off_detail, AppIcons.Cup)
}
