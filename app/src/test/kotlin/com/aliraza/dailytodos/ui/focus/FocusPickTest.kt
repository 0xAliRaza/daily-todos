package com.aliraza.dailytodos.ui.focus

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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The Focus tab's picker: a typed title reuses the open task going by it, else makes an undated one. */
@RunWith(AndroidJUnit4::class)
class FocusPickTest {
    private val clock = MutableClock(Instant.parse("2026-11-18T11:00:00Z"), ZoneId.of("Europe/Zurich"))
    private val today = LocalDate.of(2026, 11, 18)
    private val db = AppDatabase.inMemory(ApplicationProvider.getApplicationContext())
    private val settings = SettingsRepository(db.settings()) {}
    private val tasks = TaskRepository(db, clock, settings) {}
    private val timers = TimerRepository(db.timer(), db.focusSessions(), db.tasks(), settings, clock) {}
    private val lists = ListRepository(db.lists(), clock)
    private val viewModels = TestViewModels()
    private val vm = viewModels.add { FocusViewModel(timers, tasks, lists, settings, clock) }

    @After
    fun tearDown() {
        viewModels.clear()
        db.close()
    }

    @Test
    fun aNewTitleBecomesAnUndatedTaskAndTypingItAgainReusesIt() = runBlocking {
        val first = vm.focusOn("Do nothing")
        val made = tasks.task(first)
        assertEquals("Do nothing", made?.title)
        assertNull(made?.dueDate)
        assertEquals(first, vm.focusOn("  do NOTHING "))
    }

    @Test
    fun aDoneTaskIsNotReusedSoANewOneStartsFresh() = runBlocking {
        val old = vm.focusOn("Deep work")
        tasks.completions.complete(listOf(old))
        assertNotEquals(old, vm.focusOn("Deep work"))
    }

    @Test
    fun withNothingTypedTodaysOpenTasksAreOffered() = runBlocking {
        tasks.addTask(NewTask("Pay rent", dueDate = today.minusDays(1)))
        tasks.addTask(NewTask("Stretch", dueDate = today))
        tasks.addTask(NewTask("Dentist", dueDate = today.plusDays(2)))
        tasks.addTask(NewTask("Milk"))
        assertEquals(setOf("Pay rent", "Stretch"), vm.suggestions("").first().map { it.title }.toSet())
        assertEquals(listOf("Milk"), vm.suggestions("mil").first().map { it.title })
    }
}
