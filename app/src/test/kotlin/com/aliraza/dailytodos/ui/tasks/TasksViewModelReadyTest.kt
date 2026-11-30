package com.aliraza.dailytodos.ui.tasks

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.MutableClock
import com.aliraza.dailytodos.TestViewModels
import com.aliraza.dailytodos.core.model.Accent
import com.aliraza.dailytodos.core.model.Settings
import com.aliraza.dailytodos.core.model.ThemeMode
import com.aliraza.dailytodos.data.ListRepository
import com.aliraza.dailytodos.data.SettingsRepository
import com.aliraza.dailytodos.data.SubtaskRepository
import com.aliraza.dailytodos.data.TaskRepository
import com.aliraza.dailytodos.data.db.AppDatabase
import com.aliraza.dailytodos.data.db.SettingsDao
import com.aliraza.dailytodos.data.db.SettingsEntity
import com.aliraza.dailytodos.data.db.toEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * The activity holds its first frame until [TasksViewModel.ready], so a cold start draws the user's theme,
 * accent and tasks straight away: ready waits for the stored settings and Today's first tasks, and gives
 * up waiting after a second so a read that never answers can't leave the app blank.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class TasksViewModelReadyTest {
    private val zone = ZoneId.of("Europe/Zurich")
    private val clock = MutableClock(
        LocalDateTime.of(LocalDate.of(2026, 11, 21), LocalTime.NOON).atZone(zone).toInstant(),
        zone,
    )

    /** Virtual time for the view model's own waits; the database still answers in real time. */
    private val scheduler = TestCoroutineScheduler()
    private val stored = Settings(theme = ThemeMode.DARK, accent = Accent.TEAL)
    private val settingsDao = HeldSettingsDao()

    private lateinit var db: AppDatabase
    private lateinit var viewModel: TasksViewModel
    private val viewModels = TestViewModels()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))
        db = AppDatabase.inMemory(ApplicationProvider.getApplicationContext())
        val tasks = TaskRepository(db, clock, SettingsRepository(db.settings()) {}) {}
        viewModel = viewModels.add {
            TasksViewModel(
                tasks,
                SubtaskRepository(db.subtasks()),
                ListRepository(db.lists(), clock),
                SettingsRepository(settingsDao) {},
                clock,
            )
        }
    }

    @After
    fun tearDown() {
        viewModels.clear()
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun readyWaitsForTheStoredSettings() = runBlocking {
        withTimeout(WAIT_MS) { viewModel.todaySections.filterNotNull().first() }
        assertFalse("ready before the settings arrived", viewModel.ready.value)

        settingsDao.answer(stored.toEntity())

        withTimeout(WAIT_MS) { viewModel.ready.first { it } }
        assertEquals("the first settings once ready are the stored ones", stored, viewModel.settings.value)
    }

    @Test
    fun readyGivesUpWaitingAfterASecond() {
        scheduler.advanceTimeBy(READY_TIMEOUT_MS - 1)
        scheduler.runCurrent()
        assertFalse(viewModel.ready.value)

        scheduler.advanceTimeBy(1)
        scheduler.runCurrent()
        assertTrue(viewModel.ready.value)
        assertEquals(Settings(), viewModel.settings.value)
    }

    /** A settings table that answers only when the test says so. */
    private class HeldSettingsDao : SettingsDao {
        private val row = MutableSharedFlow<SettingsEntity?>(replay = 1)

        fun answer(entity: SettingsEntity?) {
            check(row.tryEmit(entity))
        }

        override fun observe(): Flow<SettingsEntity?> = row

        override suspend fun get(): SettingsEntity? = row.replayCache.firstOrNull()

        override suspend fun upsert(settings: SettingsEntity) = answer(settings)
    }

    private companion object {
        const val READY_TIMEOUT_MS = 1_000L
        const val WAIT_MS = 5_000L
    }
}
