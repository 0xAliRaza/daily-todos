package com.aliraza.dailytodos.ui.focus

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.MutableClock
import com.aliraza.dailytodos.TestViewModels
import com.aliraza.dailytodos.core.focus.FocusPhase
import com.aliraza.dailytodos.core.focus.FocusTimer
import com.aliraza.dailytodos.core.model.NewTask
import com.aliraza.dailytodos.data.ListRepository
import com.aliraza.dailytodos.data.SettingsRepository
import com.aliraza.dailytodos.data.TaskRepository
import com.aliraza.dailytodos.data.TimerRepository
import com.aliraza.dailytodos.data.db.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** A task's planned length on its timer: what is left, a round cut to it, and Complete once reached. */
@RunWith(AndroidJUnit4::class)
class FocusPlanTest {
    @get:Rule
    val compose = createComposeRule()

    private val clock = MutableClock(Instant.parse("2026-11-18T11:00:00Z"), ZoneId.of("Europe/Zurich"))
    private val db = AppDatabase.inMemory(ApplicationProvider.getApplicationContext())
    private val settings = SettingsRepository(db.settings()) {}
    private val tasks = TaskRepository(db, clock, settings) {}
    private val timers = TimerRepository(db.timer(), db.focusSessions(), db.tasks(), settings, clock) {}
    private val viewModels = TestViewModels()
    private var completed = 0

    @After
    fun tearDown() {
        viewModels.clear()
        db.close()
    }

    private fun show(minutes: Long, focusedBefore: Long = 0): String {
        val id = runBlocking {
            val task = tasks.addTask(NewTask("Write report", duration = Duration.ofMinutes(minutes)))
            if (focusedBefore > 0) timers.record(task.id, Duration.ofMinutes(focusedBefore), clock.instant())
            task.id
        }
        val vm = viewModels.add { FocusViewModel(timers, tasks, ListRepository(db.lists(), clock), settings, clock) }
        compose.setContent { FocusScreen(vm, id, PaddingValues(), onComplete = { completed++ }, onGone = {}) }
        return id
    }

    private fun waitForText(text: String) =
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun aPlanWithNoFocusYetIsNamedAndTheRoundIsCutToIt() {
        show(minutes = 20)
        waitForText("Planned 20 min")
        waitForText("20:00")
    }

    @Test
    fun focusSoFarShowsWhatIsLeftAndTheRoundCoversJustThat() {
        val id = show(minutes = 60, focusedBefore = 50)
        waitForText("50 min of 1 h · 10 min left")
        waitForText("10:00")
        compose.onNodeWithText("Start focus").performScrollTo().performClick()
        waitForText("Pause")
        val timer = runBlocking { timers.current() }
        assertEquals(id to Duration.ofMinutes(10), timer.taskId to timer.roundLength)
    }

    @Test
    fun aPickedLengthStillWinsForTheRound() {
        show(minutes = 60, focusedBefore = 50)
        waitForText("10:00")
        compose.onNodeWithText("50 min").performClick()
        waitForText("50:00")
    }

    @Test
    fun theBreakAfterReachingThePlanLeadsWithComplete() {
        val id = show(minutes = 20, focusedBefore = 20)
        runBlocking { timers.save(FocusTimer(FocusPhase.BREAK_DUE, id)) }
        waitForText("Planned time reached")
        waitForText("Skip break")
        compose.onNodeWithText("Complete task").performScrollTo().performClick()
        assertEquals(1, completed)
    }

    @Test
    fun aBreakShortOfThePlanOffersNoComplete() {
        val id = show(minutes = 60, focusedBefore = 20)
        runBlocking { timers.save(FocusTimer(FocusPhase.BREAK_DUE, id)) }
        waitForText("Round done · take a break")
        compose.onNodeWithText("Complete task").assertDoesNotExist()
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
