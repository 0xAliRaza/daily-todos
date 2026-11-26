package com.aliraza.dailytodos.ui.settings

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aliraza.dailytodos.R
import com.aliraza.dailytodos.core.backup.BackupContent
import com.aliraza.dailytodos.core.backup.BackupReadResult
import com.aliraza.dailytodos.core.focus.EndPlan
import com.aliraza.dailytodos.core.focus.FocusPhase
import com.aliraza.dailytodos.core.focus.Ringer
import com.aliraza.dailytodos.core.model.Settings
import com.aliraza.dailytodos.core.model.TimerSignal
import com.aliraza.dailytodos.data.BackupRepository
import com.aliraza.dailytodos.data.SettingsRepository
import com.aliraza.dailytodos.data.TaskRepository
import com.aliraza.dailytodos.data.db.ReminderLogDao
import com.aliraza.dailytodos.data.db.toDomain
import com.aliraza.dailytodos.reminder.EndSignalPlayer
import com.aliraza.dailytodos.reminder.TestReminder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock

/**
 * Why the phone's [ringer] changes what a round's end plays for [signal], as a string resource, or null
 * when it plays as picked. Read off [EndPlan] so the note says what a real end does.
 */
@StringRes
internal fun ringerNote(signal: TimerSignal, ringer: Ringer, asAlarm: Boolean): Int? {
    val plan = EndPlan.of(signal, ringer, asAlarm)
    return when {
        plan == EndPlan.of(signal, Ringer.NORMAL, asAlarm) -> null
        plan.sound || plan.buzz != null -> R.string.settings_signal_vibrate_note
        else -> R.string.settings_signal_silent_note
    }
}

/** Settings, backups and the reminder health screen. */
class SettingsViewModel(
    private val settingsRepo: SettingsRepository,
    private val backup: BackupRepository,
    private val tasks: TaskRepository,
    reminderLog: ReminderLogDao,
    private val clock: Clock,
    private val testReminder: TestReminder,
    private val endSignal: EndSignalPlayer = EndSignalPlayer.None,
) : ViewModel() {
    val settings: StateFlow<Settings> = settingsRepo.observe().stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        Settings(),
    )

    /**
     * The newest reminders first, each with its task's title looked up live by id: the log itself keeps
     * no titles, so a renamed task shows its new name and a deleted one shows as deleted.
     */
    val history: StateFlow<List<HistoryItem>> =
        combine(reminderLog.observeAll(), tasks.observeNamedTasks()) { rows, named ->
            historyItems(rows.take(HISTORY_SHOWN).map { it.toDomain() }, named.mapValues { (_, task) -> task.title })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    /**
     * The quiet line under the end signal previews, as a string resource: what the phone's sound mode
     * holds back from the picked signal, or null when it plays as picked.
     */
    val signalNote: StateFlow<Int?> = combine(settings, endSignal.observeRinger()) { s, ringer ->
        ringerNote(s.timerSignal, ringer, s.dndOverride)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    /** A checked backup waiting for the user to confirm the replace. */
    val pendingImport = MutableStateFlow<BackupContent?>(null)

    private val messages = MutableSharedFlow<Int>(extraBufferCapacity = 1)

    /** Short messages to show, as string resources; one may name the app as its only argument. */
    val message: SharedFlow<Int> = messages

    val zone: java.time.ZoneId get() = clock.zone

    fun backupFileName(): String = "daily-todos-backup-${java.time.LocalDate.now(clock)}.json"

    fun update(change: (Settings) -> Settings) {
        viewModelScope.launch { settingsRepo.update(change) }
    }

    /** Writes a backup through the stream the system file picker gave. */
    fun export(open: () -> OutputStream?) {
        viewModelScope.launch {
            val file = backup.export()
            val written = withContext(Dispatchers.IO) {
                try {
                    open()?.use { it.write(file.text.toByteArray(Charsets.UTF_8)) } != null
                } catch (_: IOException) {
                    false
                }
            }
            if (written) backup.markBackedUp(file.at)
            say(if (written) R.string.backup_saved else R.string.backup_failed)
        }
    }

    /** Reads and checks a picked file; nothing changes until [confirmImport]. */
    fun readImport(open: () -> InputStream?) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    open()?.use { backup.read(it) }
                } catch (_: IOException) {
                    null
                }
            }
            when (result) {
                is BackupReadResult.Accepted -> pendingImport.value = result.content
                else -> say(R.string.backup_rejected)
            }
        }
    }

    fun confirmImport() {
        val content = pendingImport.value ?: return
        pendingImport.value = null
        viewModelScope.launch {
            backup.restore(content)
            say(R.string.backup_restored)
        }
    }

    /**
     * A test reminder a minute from now. It waits on the same alarm as every task's reminder and adds no
     * task; see [TestReminder].
     */
    fun sendTestReminder() {
        viewModelScope.launch {
            testReminder.send()
            say(R.string.health_test_sent)
        }
    }

    /** Plays exactly what the end of a round of [ended] plays now, with the picked signal and DND override. */
    fun previewEnd(ended: FocusPhase) {
        val s = settings.value
        endSignal.play(ended, s.timerSignal, asAlarm = s.dndOverride)
    }

    private fun say(@StringRes text: Int) {
        messages.tryEmit(text)
    }

    private companion object {
        const val HISTORY_SHOWN = 30
        const val STOP_MS = 5_000L
    }
}
