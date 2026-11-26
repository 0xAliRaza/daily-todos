package com.aliraza.dailytodos.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.MutableClock
import com.aliraza.dailytodos.core.model.HeadsUp
import com.aliraza.dailytodos.core.model.NewTask
import com.aliraza.dailytodos.core.model.Priority
import com.aliraza.dailytodos.core.model.Repeat
import com.aliraza.dailytodos.core.model.Settings
import com.aliraza.dailytodos.data.db.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class TaskRepositoryTest {
    private val zone = ZoneId.of("Europe/Zurich")
    private val today = LocalDate.of(2026, 11, 18)
    private val noon: Instant = LocalDateTime.of(today, LocalTime.NOON).atZone(zone).toInstant()
    private val clock = MutableClock(noon, zone)

    private lateinit var db: AppDatabase
    private lateinit var repository: TaskRepository
    private lateinit var subtasks: SubtaskRepository
    private lateinit var lists: ListRepository
    private lateinit var settings: SettingsRepository
    private var scheduleRuns = 0

    @Before
    fun setUp() {
        db = AppDatabase.inMemory(ApplicationProvider.getApplicationContext())
        val onScheduleChanged: suspend () -> Unit = { scheduleRuns++ }
        settings = SettingsRepository(db.settings(), onScheduleChanged)
        lists = ListRepository(db.lists(), clock, onScheduleChanged)
        repository = TaskRepository(db, clock, settings, onScheduleChanged)
        subtasks = SubtaskRepository(db.subtasks())
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun freshDatabaseHasOnlyTheDefaultInbox() = runTest {
        val lists = lists.observe().first()
        assertEquals(1, lists.size)
        assertEquals("Inbox", lists.single().name)
        assertTrue(lists.single().isDefault)
    }

    @Test
    fun aTaskAddedWithoutADateStaysUndatedInEveryList() = runTest {
        val inbox = repository.addTask(NewTask("Do nothing"))
        assertNull(inbox.dueDate)
        assertNull(inbox.dueTime)

        val groceries = lists.create("Groceries")
        val milk = repository.addTask(NewTask("Milk", listId = groceries.id))
        assertNull(milk.dueDate)
        assertEquals(groceries.id, milk.listId)
    }

    @Test
    fun doneTodayHoldsWhatTodayShowedAndWasTickedSinceMidnight() = runTest {
        val dueToday = repository.addTask(NewTask("Stretch", dueDate = today))
        val overdue = repository.addTask(NewTask("Pay rent", dueDate = today.minusDays(2)))
        val later = repository.addTask(NewTask("Dentist", dueDate = today.plusDays(3)))
        val groceries = lists.create("Groceries")
        val milk = repository.addTask(NewTask("Milk", listId = groceries.id))
        repository.completions.complete(listOf(dueToday.id, later.id, milk.id))
        clock.advance(Duration.ofMinutes(5))
        repository.completions.complete(listOf(overdue.id))

        assertEquals(
            listOf("Pay rent", "Stretch"),
            repository.observeCompletedOn(today).first().map { it.title },
        )
        clock.advance(Duration.ofDays(1))
        assertTrue(repository.observeCompletedOn(today.plusDays(1)).first().isEmpty())
    }

    @Test
    fun aListsDoneTasksAreNewestFirstAndLeaveWhenReopened() = runTest {
        val groceries = lists.create("Groceries")
        val milk = repository.addTask(NewTask("Milk", listId = groceries.id))
        val eggs = repository.addTask(NewTask("Eggs", listId = groceries.id))
        repository.completions.complete(listOf(milk.id))
        clock.advance(Duration.ofMinutes(1))
        repository.completions.complete(listOf(eggs.id))
        assertEquals(listOf("Eggs", "Milk"), repository.observeCompletedInList(groceries.id).first().map { it.title })

        repository.completions.reopen(listOf(eggs.id))
        assertEquals(listOf("Milk"), repository.observeCompletedInList(groceries.id).first().map { it.title })
    }

    /** Several tasks moved together land at the bottom of the new list one after another, in their order. */
    @Test
    fun tasksMovedTogetherKeepTheirOrderAtTheBottom() = runTest {
        val groceries = lists.create("Groceries")
        repository.addTask(NewTask("Bread", listId = groceries.id))
        val milk = repository.addTask(NewTask("Milk"))
        val eggs = repository.addTask(NewTask("Eggs"))
        repository.updateTasks(listOf(eggs.id, milk.id)) { it.copy(listId = groceries.id) }
        val moved = repository.observeOpenInList(groceries.id).first()
        assertEquals(listOf("Bread", "Milk", "Eggs"), moved.map { it.title })
        assertEquals(moved.size, moved.map { it.position }.toSet().size)
    }

    @Test
    fun subtaskProgressCountsTickedAndTotalPerTask() = runTest {
        val trip = repository.addTask(NewTask("Trip"))
        val plain = repository.addTask(NewTask("Plain"))
        subtasks.add(trip.id, "Pack").let { subtasks.update(it.copy(done = true)) }
        subtasks.add(trip.id, "Book taxi")
        subtasks.add(trip.id, "Water plants")
        val progress = subtasks.observeProgress().first()
        assertEquals(mapOf(trip.id to SubtaskProgress(done = 1, total = 3)), progress)
        assertNull(progress[plain.id])
    }

    @Test
    fun openCountsLeaveOutDoneAndDeletedTasks() = runTest {
        val groceries = lists.create("Groceries")
        val milk = repository.addTask(NewTask("Milk", listId = groceries.id))
        repository.addTask(NewTask("Eggs", listId = groceries.id))
        val bread = repository.addTask(NewTask("Bread", listId = groceries.id))
        repository.completions.complete(listOf(milk.id))
        repository.setDeleted(listOf(bread.id), true)
        assertEquals(1, repository.observeOpenCounts().first()[groceries.id])
    }

    @Test
    fun aDeletedListHidesItsTasksStopsTheirRemindersAndComesBackOnUndo() = runTest {
        val trip = lists.create("Trip")
        repository.addTask(NewTask("Pack", listId = trip.id, dueDate = today))
        val runsBefore = scheduleRuns
        lists.setDeleted(trip.id, deleted = true)
        assertTrue(repository.openDated().isEmpty())
        assertTrue(lists.observe().first().none { it.id == trip.id })
        assertTrue(scheduleRuns > runsBefore)

        lists.setDeleted(trip.id, deleted = false)
        assertEquals(listOf("Pack"), repository.openDated().map { it.title })
    }

    @Test
    fun theDefaultListCannotBeDeleted() = runTest {
        val daily = lists.observe().first().single { it.isDefault }
        lists.setDeleted(daily.id, deleted = true)
        assertTrue(lists.observe().first().any { it.id == daily.id })
    }

    @Test
    fun purgingADeletedListTakesItsTasksWithIt() = runTest {
        val trip = lists.create("Trip")
        val pack = repository.addTask(NewTask("Pack", listId = trip.id))
        lists.setDeleted(trip.id, deleted = true)
        clock.advance(TaskRepository.UNDO_WINDOW.plusMinutes(1))
        repository.purgeDeleted()
        assertNull(repository.task(pack.id))
    }

    @Test
    fun newTasksGoToTheBottomOfTheirList() = runTest {
        val first = repository.addTask(NewTask("One"))
        val second = repository.addTask(NewTask("Two"))
        assertEquals(first.position + 1, second.position)
    }

    @Test
    fun unknownListFallsBackToTheDefaultList() = runTest {
        val task = repository.addTask(NewTask("Orphan", listId = "missing"))
        assertEquals(AppDatabase.DEFAULT_LIST_ID, task.listId)
    }

    @Test
    fun taskTypedForAnEarlierTimeTodayDoesNotPingAtOnce() = runTest {
        val task = repository.addTask(NewTask("Gym", dueDate = today, dueTime = LocalTime.of(8, 0)))
        assertNotNull(task.notifiedFor)
        assertEquals(task, repository.task(task.id))
    }

    @Test
    fun changingTheTimeClearsReminderMarksButOtherEditsKeepThem() = runTest {
        val task = repository.addTask(NewTask("Gym", dueDate = today, dueTime = LocalTime.of(8, 0)))
        repository.updateTask(task.id) { it.copy(priority = Priority.P1, snoozedUntil = noon) }
        val renamed = repository.task(task.id)!!
        assertEquals(task.notifiedFor, renamed.notifiedFor)
        assertEquals(noon, renamed.snoozedUntil)

        repository.updateTask(task.id) { it.copy(dueTime = LocalTime.of(18, 0)) }
        val moved = repository.task(task.id)!!
        assertNull(moved.notifiedFor)
        assertNull(moved.snoozedUntil)
    }

    @Test
    fun movingToAnotherListPutsTheTaskAtTheBottom() = runTest {
        val groceries = lists.create("Groceries")
        repository.addTask(NewTask("Milk", listId = groceries.id))
        val bread = repository.addTask(NewTask("Bread"))
        repository.updateTask(bread.id) { it.copy(listId = groceries.id) }
        assertEquals(1L, repository.task(bread.id)!!.position)
    }

    @Test
    fun completeAndDeleteHideTasksAndUndoBringsThemBack() = runTest {
        val task = repository.addTask(NewTask("Call bank", dueDate = today))
        repository.completions.complete(listOf(task.id))
        assertTrue(repository.observeOpenDated().first().isEmpty())
        repository.completions.reopen(listOf(task.id))
        assertEquals(listOf(task.id), repository.observeOpenDated().first().map { it.id })

        repository.setDeleted(listOf(task.id), true)
        assertTrue(repository.openDated().isEmpty())
        repository.setDeleted(listOf(task.id), false)
        assertEquals(listOf(task.id), repository.openDated().map { it.id })
    }

    @Test
    fun purgeRemovesOnlyWhatIsOlderThanTheUndoWindow() = runTest {
        val old = repository.addTask(NewTask("Old"))
        subtasks.add(old.id, "Step")
        repository.setDeleted(listOf(old.id), true)

        clock.advance(Duration.ofDays(2))
        val recent = repository.addTask(NewTask("Recent"))
        repository.setDeleted(listOf(recent.id), true)

        repository.purgeDeleted()
        assertNull(repository.task(old.id))
        assertTrue(subtasks.observe(old.id).first().isEmpty())
        assertNotNull(repository.task(recent.id))
    }

    @Test
    fun searchFindsATaskByItsSubTask() = runTest {
        val trip = repository.addTask(NewTask("Plan the trip"))
        subtasks.add(trip.id, "Book the ferry")
        repository.addTask(NewTask("Water the plants"))
        assertEquals(listOf("Plan the trip"), repository.search("ferry").first().map { it.title })
    }

    @Test
    fun searchMatchesTitleAndNotesAndTreatsWildcardsLiterally() = runTest {
        repository.addTask(NewTask("Pay 50% deposit"))
        repository.addTask(NewTask("Call", notes = "ask about the deposit"))
        repository.addTask(NewTask("Unrelated"))
        assertEquals(2, repository.search("deposit").first().size)
        assertEquals(listOf("Pay 50% deposit"), repository.search("50%").first().map { it.title })
        assertEquals(1, repository.search("%").first().size)
    }

    @Test
    fun settingsStartAtDefaultsAndPersistChanges() = runTest {
        assertEquals(Settings(), settings.current())
        settings.update { it.copy(headsUp = HeadsUp.THIRTY, defaultReminderTime = LocalTime.of(8, 15)) }
        val stored = settings.observe().first()
        assertEquals(HeadsUp.THIRTY, stored.headsUp)
        assertEquals(LocalTime.of(8, 15), stored.defaultReminderTime)
    }

    @Test
    fun reorderStoresTheManualOrder() = runTest {
        val a = repository.addTask(NewTask("A"))
        val b = repository.addTask(NewTask("B"))
        val c = repository.addTask(NewTask("C"))
        repository.reorder(listOf(c.id, a.id, b.id))
        val positions = listOf(c, a, b).map { repository.task(it.id)!!.position }
        assertEquals(listOf(0L, 1L, 2L), positions)
    }

    @Test
    fun everyWriteThatCanMoveAReminderRerunsTheScheduler() = runTest {
        val task = repository.addTask(NewTask("A"))
        repository.updateTask(task.id) { it.copy(title = "B") }
        repository.completions.complete(listOf(task.id))
        repository.setDeleted(listOf(task.id), true)
        settings.update { it }
        assertEquals(5, scheduleRuns)
    }

    private suspend fun daily(title: String, due: LocalDate = today, time: LocalTime? = LocalTime.of(8, 0)) =
        repository.addTask(NewTask(title, dueDate = due, dueTime = time, repeat = Repeat.Daily()))

    @Test
    fun tickingADailyTaskMovesItToTomorrowAndLeavesADoneCopyInToday() = runTest {
        val stretch = daily("Stretch")
        val runs = scheduleRuns
        val completion = repository.completions.complete(listOf(stretch.id))
        assertEquals(runs + 1, scheduleRuns)

        val rolled = repository.task(stretch.id)!!
        assertTrue(rolled.isOpen)
        assertEquals(today.plusDays(1), rolled.dueDate)
        assertEquals(LocalTime.of(8, 0), rolled.dueTime)
        assertEquals(Repeat.Daily(), rolled.repeat)

        val done = repository.observeCompletedOn(today).first().single()
        assertNotEquals(stretch.id, done.id)
        assertEquals(listOf(Rolled(stretch, done.id)), completion.rolled)
        assertTrue(completion.closed.isEmpty())
        assertEquals(
            listOf(stretch.listId, "Stretch", today, LocalTime.of(8, 0), null, noon),
            listOf(done.listId, done.title, done.dueDate, done.dueTime, done.repeat, done.completedAt),
        )
        assertTrue(done.position > rolled.position)
    }

    @Test
    fun anOverdueDailyTaskTickedTodayMovesToTomorrow() = runTest {
        val plants = daily("Water plants", due = today.minusDays(3))
        repository.completions.complete(listOf(plants.id))
        assertEquals(today.plusDays(1), repository.task(plants.id)!!.dueDate)
    }

    @Test
    fun aMondayAndWednesdayTaskTickedOnMondayMovesToWednesday() = runTest {
        val monday = today.minusDays(2)
        assertEquals(DayOfWeek.MONDAY, monday.dayOfWeek)
        clock.now = LocalDateTime.of(monday, LocalTime.NOON).atZone(zone).toInstant()
        val gym = repository.addTask(
            NewTask("Gym", dueDate = monday, repeat = Repeat.Weekly(1, setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))),
        )
        repository.completions.complete(listOf(gym.id))
        assertEquals(today, repository.task(gym.id)!!.dueDate)
    }

    @Test
    fun theRolledTaskStartsItsRemindersAfresh() = runTest {
        // 8:00 has passed at noon, so the task counts as reminded; then it is snoozed.
        val stretch = daily("Stretch")
        repository.snooze(stretch.id, noon.plus(Duration.ofMinutes(10)))
        val before = repository.task(stretch.id)!!
        assertNotNull(before.notifiedFor)
        assertNotNull(before.snoozedUntil)

        repository.completions.complete(listOf(stretch.id))
        val rolled = repository.task(stretch.id)!!
        assertNull(rolled.notifiedFor)
        assertNull(rolled.snoozedUntil)
    }

    @Test
    fun undoPutsARolledTaskBackExactlyAndRemovesItsCopy() = runTest {
        val stretch = daily("Stretch")
        repository.snooze(stretch.id, noon.plus(Duration.ofMinutes(10)))
        val plain = repository.addTask(NewTask("Call bank", dueDate = today))
        val before = repository.task(stretch.id)!!

        val completion = repository.completions.complete(listOf(stretch.id, plain.id))
        assertEquals(listOf(plain.id), completion.closed)
        val copyId = completion.rolled.single().doneCopyId
        clock.advance(Duration.ofMinutes(1))
        val runs = scheduleRuns
        repository.completions.undo(completion)
        assertEquals(runs + 1, scheduleRuns)

        val after = repository.task(stretch.id)!!
        assertEquals(before, after.copy(updatedAt = before.updatedAt))
        assertNull(repository.task(copyId))
        assertTrue(repository.task(plain.id)!!.isOpen)
        assertTrue(repository.observeCompletedOn(today).first().isEmpty())
    }

    @Test
    fun aTaskWithoutARepeatIsSimplyCompleted() = runTest {
        val call = repository.addTask(NewTask("Call bank", dueDate = today))
        val completion = repository.completions.complete(listOf(call.id))
        assertEquals(Completion(closed = listOf(call.id), rolled = emptyList()), completion)
        assertEquals(noon, repository.task(call.id)!!.completedAt)
        assertEquals(today, repository.task(call.id)!!.dueDate)
    }

    @Test
    fun aRepeatingTaskWithNoDateIsSimplyCompleted() = runTest {
        val read = repository.addTask(NewTask("Read", repeat = Repeat.Daily()))
        val completion = repository.completions.complete(listOf(read.id))
        assertEquals(listOf(read.id), completion.closed)
        assertFalse(repository.task(read.id)!!.isOpen)
    }

    @Test
    fun aTaskAlreadyDoneIsLeftAloneAndUndoDoesNotReopenIt() = runTest {
        val call = repository.addTask(NewTask("Call bank", dueDate = today))
        repository.completions.complete(listOf(call.id))
        clock.advance(Duration.ofMinutes(5))
        val again = repository.completions.complete(listOf(call.id))
        assertTrue(again.closed.isEmpty())
        repository.completions.undo(again)
        assertEquals(noon, repository.task(call.id)!!.completedAt)
    }

    @Test
    fun anEditKeepsTheRepeatItSets() = runTest {
        val call = repository.addTask(NewTask("Call bank", dueDate = today))
        assertNull(call.repeat)
        repository.updateTask(call.id) { it.copy(repeat = Repeat.Weekdays) }
        assertEquals(Repeat.Weekdays, repository.task(call.id)!!.repeat)
        repository.updateTask(call.id) { it.copy(repeat = null) }
        assertNull(repository.task(call.id)!!.repeat)
    }

    @Test
    fun subtasksKeepTheirOrder() = runTest {
        val task = repository.addTask(NewTask("Trip"))
        val pack = subtasks.add(task.id, "Pack")
        subtasks.add(task.id, "Book taxi")
        subtasks.update(pack.copy(done = true))
        val steps = subtasks.observe(task.id).first()
        assertEquals(listOf("Pack" to true, "Book taxi" to false), steps.map { it.title to it.done })
    }
}
