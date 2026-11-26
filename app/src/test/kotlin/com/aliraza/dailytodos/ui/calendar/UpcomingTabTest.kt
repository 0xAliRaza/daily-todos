package com.aliraza.dailytodos.ui.calendar

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.MutableClock
import com.aliraza.dailytodos.TestViewModels
import com.aliraza.dailytodos.data.ListRepository
import com.aliraza.dailytodos.data.SettingsRepository
import com.aliraza.dailytodos.data.SubtaskRepository
import com.aliraza.dailytodos.data.TaskRepository
import com.aliraza.dailytodos.data.db.AppDatabase
import com.aliraza.dailytodos.ui.tasks.Selection
import com.aliraza.dailytodos.ui.tasks.TasksViewModel
import com.aliraza.dailytodos.ui.tasks.UpcomingState
import com.aliraza.dailytodos.ui.tasks.rememberRowContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Upcoming's one view pill: the picked day carries between the list and the calendar views. */
@RunWith(AndroidJUnit4::class)
class UpcomingTabTest {
    private val zone = ZoneId.of("Europe/Zurich")

    /** Thursday 26 November 2026; the list starts with it. */
    private val today = LocalDate.of(2026, 11, 26)

    @get:Rule
    val compose = createComposeRule()
    private val viewModels = TestViewModels()
    private var db: AppDatabase? = null

    private fun tab(): UpcomingTabState {
        var view by mutableStateOf(UpcomingView.LIST)
        return UpcomingTabState(UpcomingState(today, DayOfWeek.MONDAY), CalendarState(today), { view }) { view = it }
    }

    @After
    fun tearDown() {
        viewModels.clear()
        db?.close()
    }

    @Test
    fun theListsPickedDayCarriesIntoTheCalendarAndBack() {
        val state = tab()
        val monday = LocalDate.of(2026, 11, 30)
        state.list.follow(monday)

        state.show(UpcomingView.WEEK, today)
        assertEquals(CalendarMode.WEEK, state.calendar.mode)
        assertEquals(monday, state.calendar.anchor)
        assertEquals(monday, state.day)

        state.calendar.anchor = LocalDate.of(2026, 12, 9)
        state.show(UpcomingView.LIST, today)
        assertEquals(LocalDate.of(2026, 12, 9), state.list.selected)
        assertEquals(LocalDate.of(2026, 12, 9), state.day)
    }

    @Test
    fun aPastDayGoesBackToTheListsStartAndTodayStays() {
        val state = tab()
        state.show(UpcomingView.MONTH, today)
        state.calendar.anchor = today.minusDays(3)
        state.show(UpcomingView.LIST, today)
        assertEquals(today, state.list.selected)

        state.show(UpcomingView.DAY, today)
        state.calendar.anchor = today
        state.show(UpcomingView.LIST, today)
        assertEquals(today, state.list.selected)
    }

    @Test
    fun aCalendarViewShowsOneViewSwitcher() {
        val database = AppDatabase.inMemory(ApplicationProvider.getApplicationContext()).also { db = it }
        val clock = MutableClock(LocalDateTime.of(today, LocalTime.NOON).atZone(zone).toInstant(), zone)
        val settings = SettingsRepository(database.settings()) {}
        val viewModel = viewModels.add {
            TasksViewModel(
                TaskRepository(database, clock, settings) {},
                SubtaskRepository(database.subtasks()),
                ListRepository(database.lists(), clock),
                settings,
                clock,
            )
        }
        val state = tab().apply { show(UpcomingView.WEEK, today) }
        compose.setContent {
            val ctx = rememberRowContext(viewModel, Selection(), onReschedule = {}, onFocus = {}, open = {})
            UpcomingTab(viewModel, ctx, state, PaddingValues())
        }
        compose.waitForIdle()
        compose.onAllNodesWithText("Week").assertCountEquals(1)
        compose.onAllNodesWithText("Month").assertCountEquals(1)
    }
}
