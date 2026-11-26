package com.aliraza.dailytodos.ui.settings

import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.MutableClock
import com.aliraza.dailytodos.R
import com.aliraza.dailytodos.TestViewModels
import com.aliraza.dailytodos.core.focus.FocusPhase
import com.aliraza.dailytodos.core.focus.Ringer
import com.aliraza.dailytodos.core.model.TimerSignal
import com.aliraza.dailytodos.data.BackupRepository
import com.aliraza.dailytodos.data.SettingsRepository
import com.aliraza.dailytodos.data.TaskRepository
import com.aliraza.dailytodos.data.db.AppDatabase
import com.aliraza.dailytodos.reminder.EndSignalPlayer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper
import java.time.Instant
import java.time.ZoneId

/** The end signal previews play what a real end plays, and the note under them follows the phone's sound mode. */
@RunWith(AndroidJUnit4::class)
class EndSignalPreviewTest {
    private val clock = MutableClock(Instant.parse("2026-11-18T11:00:00Z"), ZoneId.of("Europe/Zurich"))
    private val db = AppDatabase.inMemory(ApplicationProvider.getApplicationContext())
    private val settings = SettingsRepository(db.settings()) {}
    private val viewModels = TestViewModels()

    /** Records what it was asked to play; the ringer is whatever the test sets. */
    private class FakePlayer : EndSignalPlayer {
        val ringer = MutableStateFlow(Ringer.NORMAL)
        val played = mutableListOf<Triple<FocusPhase, TimerSignal, Boolean>>()

        override fun play(ended: FocusPhase, signal: TimerSignal, asAlarm: Boolean) {
            played += Triple(ended, signal, asAlarm)
        }

        override fun observeRinger(): Flow<Ringer> = ringer
    }

    private val player = FakePlayer()

    @After
    fun tearDown() {
        viewModels.clear()
        db.close()
    }

    private fun viewModel(): SettingsViewModel = viewModels.add {
        SettingsViewModel(
            settings,
            BackupRepository(db, settings, clock) {},
            TaskRepository(db, clock, settings) {},
            db.reminderLog(),
            clock,
            testReminder = {},
            endSignal = player,
        )
    }

    @Test
    fun theNoteSaysWhatTheSoundModeHoldsBack() {
        val vibrateNote = R.string.settings_signal_vibrate_note
        val silentNote = R.string.settings_signal_silent_note
        // (signal, ringer, DND override) to the note
        val table = mapOf(
            Triple(TimerSignal.SOUND, Ringer.NORMAL, false) to null,
            Triple(TimerSignal.BOTH, Ringer.NORMAL, false) to null,
            Triple(TimerSignal.SOUND, Ringer.VIBRATE, false) to vibrateNote,
            Triple(TimerSignal.BOTH, Ringer.VIBRATE, false) to vibrateNote,
            // Vibrate alone already is the buzz, so nothing is held back.
            Triple(TimerSignal.VIBRATE, Ringer.VIBRATE, false) to null,
            Triple(TimerSignal.SOUND, Ringer.SILENT, false) to silentNote,
            Triple(TimerSignal.VIBRATE, Ringer.SILENT, false) to silentNote,
            Triple(TimerSignal.BOTH, Ringer.SILENT, false) to silentNote,
            // The DND override plays as an alarm, whatever the sound mode.
            Triple(TimerSignal.SOUND, Ringer.SILENT, true) to null,
            Triple(TimerSignal.BOTH, Ringer.VIBRATE, true) to null,
        )
        table.forEach { (case, note) ->
            assertEquals("$case", note, ringerNote(case.first, case.second, case.third))
        }
    }

    @Test
    fun aPreviewPlaysThePickedSignalWithTheDndOverride() {
        val vm = viewModel()
        vm.update { it.copy(timerSignal = TimerSignal.BOTH, dndOverride = true) }
        settle { vm.settings.value.timerSignal == TimerSignal.BOTH && vm.settings.value.dndOverride }

        vm.previewEnd(FocusPhase.FOCUS)
        vm.previewEnd(FocusPhase.BREAK)

        assertEquals(
            listOf(
                Triple(FocusPhase.FOCUS, TimerSignal.BOTH, true),
                Triple(FocusPhase.BREAK, TimerSignal.BOTH, true),
            ),
            player.played,
        )
    }

    @Test
    fun theNoteFollowsTheRingerAsItChanges() {
        val vm = viewModel()
        // The note is only worked out while someone watches it, as the settings screen does.
        val watching = vm.viewModelScope.launch { vm.signalNote.collect {} }
        settle { vm.settings.value.timerSignal == TimerSignal.SOUND }
        assertEquals(null, vm.signalNote.value)

        player.ringer.value = Ringer.SILENT
        settle { vm.signalNote.value != null }
        assertEquals(R.string.settings_signal_silent_note, vm.signalNote.value)

        player.ringer.value = Ringer.VIBRATE
        settle { vm.signalNote.value == R.string.settings_signal_vibrate_note }
        assertEquals(R.string.settings_signal_vibrate_note, vm.signalNote.value)
        watching.cancel()
    }

    /** Runs the ViewModel's work until [done] or a time limit passes. */
    private fun settle(done: () -> Boolean) {
        val deadline = System.nanoTime() + SETTLE_NANOS
        while (!done() && System.nanoTime() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(POLL_MS)
        }
    }

    private companion object {
        const val SETTLE_NANOS = 2_000_000_000L
        const val POLL_MS = 10L
    }
}
