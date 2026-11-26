package com.aliraza.dailytodos.core.backup

import com.aliraza.dailytodos.core.model.Accent
import com.aliraza.dailytodos.core.model.ClockFormat
import com.aliraza.dailytodos.core.model.Settings
import com.aliraza.dailytodos.core.model.WeekStart
import kotlinx.serialization.Serializable

/*
 * The backup file, version 3: one JSON document. Dates are ISO dates (2026-12-25), times are HH:mm wall
 * clock values, instants are ISO-8601 UTC timestamps (2026-11-18T09:30:00Z). The format is documented
 * in docs/backup-format.md. A new optional field with a default keeps the version, since older files still
 * read; removing or changing the meaning of a field needs a new version and an upgrade path.
 */

@Serializable
data class BackupFile(
    val format: String,
    val version: Int,
    val exportedAt: String,
    val settings: BackupSettings,
    val lists: List<BackupList>,
    val tasks: List<BackupTask>,
    val subtasks: List<BackupSubtask>,
    val reminderHistory: List<BackupReminder>,
    val focusSessions: List<BackupFocusSession>,
)

@Serializable
data class BackupSettings(
    val defaultReminderTime: String,
    val dateOnlyGetsReminder: Boolean,
    val headsUpMinutes: Long,
    val overdueReminders: Boolean,
    val overdueReminderTime: String,
    val dndOverride: Boolean,
    val focusMinutes: Int,
    val breakMinutes: Int,
    val focusCustomMinutes: Int = Settings.DEFAULT_FOCUS_CUSTOM_MINUTES,
    val breakCustomMinutes: Int = Settings.DEFAULT_BREAK_CUSTOM_MINUTES,
    val timerSignal: String,
    val theme: String,
    val accent: String = Accent.INK_BLUE.name,
    val blackBackground: Boolean = false,
    val clockFormat: String = ClockFormat.H12.name,
    val weekStart: String = WeekStart.PHONE.name,
    val haptics: Boolean = true,
    val keepScreenOn: Boolean = false,
    val lastBackupAt: String?,
)

@Serializable
data class BackupList(val id: String, val name: String, val position: Long, val isDefault: Boolean)

@Serializable
data class BackupTask(
    val id: String,
    val listId: String,
    val title: String,
    val notes: String,
    val priority: Int,
    val dueDate: String?,
    val dueTime: String?,
    /** The repeat in its storage form ([com.aliraza.dailytodos.core.model.Repeat.encode]); null repeats never. */
    val repeat: String? = null,
    /** The planned length in minutes, 1 to 1440; null when none is planned. */
    val durationMinutes: Int? = null,
    val position: Long,
    val snoozedUntil: String?,
    val notifiedFor: String?,
    val completedAt: String?,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class BackupSubtask(val id: String, val taskId: String, val title: String, val done: Boolean, val position: Long)

@Serializable
data class BackupReminder(val taskId: String, val dueAt: String, val firedAt: String, val firedBy: String)

/** One stretch of focus. [taskId] is null for time spent on a task that has since been deleted. */
@Serializable
data class BackupFocusSession(val taskId: String?, val startedAt: String, val endedAt: String, val focusedMs: Long)
