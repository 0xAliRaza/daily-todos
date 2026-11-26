package com.aliraza.dailytodos.ui.focus

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.MutableClock
import com.aliraza.dailytodos.TestViewModels
import com.aliraza.dailytodos.core.model.NewTask
import com.aliraza.dailytodos.data.ListRepository
import com.aliraza.dailytodos.data.SettingsRepository
import com.aliraza.dailytodos.data.TaskRepository
import com.aliraza.dailytodos.data.TimerRepository
import com.aliraza.dailytodos.data.db.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Focus stats switch between their ranges and say plainly when a range holds no focus. */
@RunWith(AndroidJUnit4::class)
class FocusStatsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val clock = MutableClock(Instant.parse("2026-11-18T11:00:00Z"), ZoneId.of("Europe/Zurich"))
    private val db = AppDatabase.inMemory(ApplicationProvider.getApplicationContext())
    private val settings = SettingsRepository(db.settings()) {}
    private val lists = ListRepository(db.lists(), clock)
    private val tasks = TaskRepository(db, clock, settings) {}
    private val timers = TimerRepository(db.timer(), db.focusSessions(), db.tasks(), settings, clock) {}
    private val viewModels = TestViewModels()

    /** The ViewModel's reads stop before the database closes under them. */
    @After
    fun tearDown() {
        viewModels.clear()
        db.close()
    }

    private fun show() {
        val vm = viewModels.add { FocusViewModel(timers, tasks, lists, settings, clock) }
        compose.setContent { FocusStatsScreen(vm, PaddingValues()) }
    }

    /** Records [minutes] of focus on a new task called [title], ended [daysAgo] days before now. */
    private fun focus(title: String, minutes: Long, daysAgo: Long, listId: String? = null) = runBlocking {
        val task = tasks.addTask(NewTask(title = title, listId = listId))
        timers.record(task.id, Duration.ofMinutes(minutes), clock.instant().minus(Duration.ofDays(daysAgo)))
    }

    private fun waitForText(text: String) =
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun nothingRecordedShowsTheFirstTimeEmptyState() {
        show()
        waitForText("No focus yet")
    }

    @Test
    fun anEmptyRangeSaysSoAndALongerOneShowsWhereTheTimeWent() {
        focus("Write report", minutes = 25, daysAgo = 10)
        show()
        waitForText("No focus in the last 7 days")
        compose.onNodeWithText("7 days").assertIsSelected()

        compose.onNodeWithText("30 days").performClick()

        waitForText("Write report")
        compose.onNodeWithText("30 days").assertIsSelected()
        compose.onNodeWithText("Where it went", ignoreCase = true).assertExists()
        compose.onNodeWithText("1 session · 100%").assertExists()
    }

    @Test
    fun allTimeCountsEveryMonthAndByListShowsOnceThereAreTwoLists() {
        val work = runBlocking { lists.create("Work") }
        focus("Write report", minutes = 30, daysAgo = 1)
        focus("Plan sprint", minutes = 90, daysAgo = 60, listId = work.id)
        show()
        waitForText("Write report")
        compose.onAllNodesWithText("Plan sprint").assertCountEquals(0)

        compose.onNodeWithText("All time").performClick()

        waitForText("Plan sprint")
        compose.onNodeWithText("By list", ignoreCase = true).assertExists()
        compose.onNodeWithText("Work").assertExists()
        // Plan sprint holds 90 of the 120 minutes, and it is all of Work.
        compose.onAllNodesWithText("1 session · 75%").assertCountEquals(2)
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
