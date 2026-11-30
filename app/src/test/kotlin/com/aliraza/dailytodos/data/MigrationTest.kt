package com.aliraza.dailytodos.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.core.model.Accent
import com.aliraza.dailytodos.core.model.ClockFormat
import com.aliraza.dailytodos.core.model.HeadsUp
import com.aliraza.dailytodos.core.model.Priority
import com.aliraza.dailytodos.core.model.Settings
import com.aliraza.dailytodos.core.model.Task
import com.aliraza.dailytodos.core.model.ThemeMode
import com.aliraza.dailytodos.core.model.WeekStart
import com.aliraza.dailytodos.data.db.AppDatabase
import com.aliraza.dailytodos.data.db.Migrations
import com.aliraza.dailytodos.data.db.SettingsEntity
import com.aliraza.dailytodos.data.db.toDomain
import com.aliraza.dailytodos.data.db.toEntity
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * Upgrading the app keeps every list, task and setting. The old database is built from its exported
 * schema; opening it with the current Room version runs the migration and checks the result against the
 * current schema, table by table.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "migration-test.db"

    @After
    fun tearDown() {
        context.deleteDatabase(name)
    }

    /** Creates the database exactly as version [version] of the app did, then fills it with [fill]. */
    private fun createVersion(version: Int, fill: (SupportSQLiteDatabase) -> Unit) {
        val schema = JSONObject(File(SCHEMAS, "$version.json").readText()).getJSONObject("database")
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val entities = schema.getJSONArray("entities")
                    for (i in 0 until entities.length()) {
                        val entity = entities.getJSONObject(i)
                        val table = entity.getString("tableName")
                        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                        val indices = entity.optJSONArray("indices") ?: continue
                        for (j in 0 until indices.length()) {
                            db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                        }
                    }
                    val setup = schema.getJSONArray("setupQueries")
                    for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase.use(fill)
    }

    /** Version 1 runs every migration up to the current schema. */
    @Test
    fun versionOneUpgradesWithEverythingKept() = runTest {
        createVersion(1) { db ->
            db.execSQL("INSERT INTO lists (id, name, position, is_default) VALUES ('default', 'Daily', 0, 1)")
            db.execSQL(
                "INSERT INTO tasks (id, list_id, title, notes, priority, position, created_at, updated_at) " +
                    "VALUES ('t1', 'default', 'Call bank', '', 1, 0, 0, 0)",
            )
            db.execSQL(
                "INSERT INTO settings VALUES (1, '08:30', 0, 1, 10, 1, '07:00', 1, 50, 10, 0, 'VIBRATE', 'DARK', NULL)",
            )
            db.execSQL("INSERT INTO timer_state VALUES (1, 'WAITING', NULL, NULL, NULL, 3)")
        }
        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*Migrations.ALL).build()
        try {
            assertEquals("Call bank", room.tasks().get("t1")?.title)
            val settings = room.settings().get()!!
            assertEquals(LocalTime.of(8, 30), settings.defaultReminderTime)
            assertEquals("DARK", settings.theme)
            assertAddedSettingsAtDefaults(settings)
            assertFocusTablesGone(room)
        } finally {
            room.close()
        }
    }

    @Test
    fun versionTwoUpgradesWithEverythingKept() = runTest {
        createVersion(2) { db ->
            db.execSQL("INSERT INTO lists (id, name, position, is_default) VALUES ('default', 'Daily', 0, 1)")
            db.execSQL(
                "INSERT INTO tasks (id, list_id, title, notes, priority, position, created_at, updated_at) " +
                    "VALUES ('t1', 'default', 'Call bank', '', 1, 0, 0, 0)",
            )
            db.execSQL(
                "INSERT INTO settings VALUES (1, '08:30', 0, 1, 10, 1, '07:00', 1, 50, 10, 'VIBRATE', 'DARK', NULL)",
            )
            db.execSQL("INSERT INTO timer_state VALUES (1, 'FOCUS', 1500000, 't1', NULL, 1500000)")
            db.execSQL(
                "INSERT INTO focus_sessions (task_id, started_at, ended_at, focused_ms) " +
                    "VALUES ('t1', 0, 1500000, 1500000)",
            )
        }
        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*Migrations.ALL).build()
        try {
            assertEquals("Call bank", room.tasks().get("t1")?.title)
            val settings = room.settings().get()!!
            assertEquals(LocalTime.of(8, 30), settings.defaultReminderTime)
            assertEquals("DARK", settings.theme)
            assertFocusTablesGone(room)
        } finally {
            room.close()
        }
    }

    @Test
    fun versionThreeUpgradesWithEverythingKept() = runTest {
        createVersion(3) { db ->
            db.execSQL("INSERT INTO lists (id, name, position, is_default) VALUES ('default', 'Daily', 0, 1)")
            db.execSQL(
                "INSERT INTO settings VALUES " +
                    "(1, '08:30', 0, 1, 10, 1, '07:00', 1, 50, 10, 40, 7, 'VIBRATE', 'DARK', NULL)",
            )
        }
        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*Migrations.ALL).build()
        try {
            val settings = room.settings().get()!!
            assertEquals(LocalTime.of(8, 30), settings.defaultReminderTime)
            assertEquals("DARK", settings.theme)
            assertAddedSettingsAtDefaults(settings)
        } finally {
            room.close()
        }
    }

    @Test
    fun versionFourUpgradesWithEverythingKept() = runTest {
        createVersion(4) { db ->
            db.execSQL("INSERT INTO lists (id, name, position, is_default) VALUES ('default', 'Daily', 0, 1)")
            db.execSQL(
                "INSERT INTO settings VALUES " +
                    "(1, '08:30', 0, 1, 10, 1, '07:00', 1, 50, 10, 40, 7, 'VIBRATE', 'DARK', 'H24', 'MONDAY', 0, NULL)",
            )
        }
        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*Migrations.ALL).build()
        try {
            val domain = room.settings().get()!!.toDomain()
            assertEquals(LocalTime.of(8, 30), domain.defaultReminderTime)
            assertEquals(ClockFormat.H24, domain.clockFormat)
            assertEquals(WeekStart.MONDAY, domain.weekStart)
            assertFalse(domain.haptics)
            assertEquals(Accent.INK_BLUE, domain.accent)
            assertFalse(domain.blackBackground)
        } finally {
            room.close()
        }
    }

    @Test
    fun versionFiveUpgradesWithEverythingKept() = runTest {
        createVersion(5) { db ->
            db.execSQL("INSERT INTO lists (id, name, position, is_default) VALUES ('default', 'Daily', 0, 1)")
            db.execSQL(
                "INSERT INTO settings VALUES " +
                    "(1, '08:30', 0, 1, 10, 1, '07:00', 1, 50, 10, 40, 7, 'VIBRATE', 'DARK', 'H24', 'MONDAY', 0, 1, " +
                    "NULL)",
            )
        }
        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*Migrations.ALL).build()
        try {
            val domain = room.settings().get()!!.toDomain()
            assertEquals(LocalTime.of(8, 30), domain.defaultReminderTime)
            assertEquals(WeekStart.MONDAY, domain.weekStart)
            assertFalse(domain.haptics)
            assertEquals(Accent.INK_BLUE, domain.accent)
            assertFalse(domain.blackBackground)
        } finally {
            room.close()
        }
    }

    /** Version 6 settings, every one away from its default, in the column order of that schema. */
    private val versionSixSettings = "(1, '08:30', 0, 0, 30, 0, '07:00', 1, 50, 10, 40, 7, 'VIBRATE', 'DARK', " +
        "'TEAL', 1, 'H24', 'MONDAY', 0, 1, 1763460000000)"

    /**
     * Version 7 keeps every setting but the dropped "undated gets tomorrow" and every task, with no repeat
     * and no planned length.
     */
    @Test
    fun versionSixUpgradesWithEverythingKeptAndTheDefaultListRenamed() = runTest {
        createVersion(6) { db ->
            db.execSQL("INSERT INTO lists (id, name, position, is_default) VALUES ('default', 'Daily', 0, 1)")
            // Only the default list is renamed, not another that happens to share its old name.
            db.execSQL("INSERT INTO lists (id, name, position, is_default) VALUES ('other', 'Daily', 1, 0)")
            db.execSQL(
                "INSERT INTO tasks (id, list_id, title, notes, priority, due_date, due_time, position, " +
                    "snoozed_until, notified_for, completed_at, created_at, updated_at) VALUES " +
                    "('t1', 'default', 'Call bank', 'Ask about fees', 2, '2026-11-19', '16:00', 3, 5, 4, NULL, 1, 2)",
            )
            db.execSQL("INSERT INTO settings VALUES $versionSixSettings")
        }
        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*Migrations.ALL).build()
        try {
            val expected = Settings(
                defaultReminderTime = LocalTime.of(8, 30),
                dateOnlyGetsReminder = false,
                headsUp = HeadsUp.THIRTY,
                overdueReminders = false,
                overdueReminderTime = LocalTime.of(7, 0),
                theme = ThemeMode.DARK,
                accent = Accent.TEAL,
                blackBackground = true,
                clockFormat = ClockFormat.H24,
                weekStart = WeekStart.MONDAY,
                haptics = false,
                lastBackupAt = Instant.ofEpochMilli(1_763_460_000_000),
            )
            assertEquals(expected, room.settings().get()!!.toDomain())

            val task = room.tasks().get("t1")!!.toDomain()
            val kept = Task(
                id = "t1",
                listId = "default",
                title = "Call bank",
                notes = "Ask about fees",
                priority = Priority.P2,
                dueDate = LocalDate.of(2026, 11, 19),
                dueTime = LocalTime.of(16, 0),
                repeat = null,
                position = 3,
                snoozedUntil = Instant.ofEpochMilli(5),
                notifiedFor = Instant.ofEpochMilli(4),
                createdAt = Instant.ofEpochMilli(1),
                updatedAt = Instant.ofEpochMilli(2),
            )
            assertEquals(kept, task)
            // The planned length column comes in empty and takes a plan.
            room.tasks().update(listOf(task.copy(duration = Duration.ofMinutes(90)).toEntity()))
            assertEquals(90, room.tasks().get("t1")!!.durationMinutes)

            val names = room.lists().all().associate { it.id to it.name }
            assertEquals(mapOf("default" to "Inbox", "other" to "Daily"), names)
        } finally {
            room.close()
        }
    }

    /**
     * Version 8 drops the Do Not Disturb override and everything of the focus timer: its settings, its
     * running timer and the focus recorded on tasks. Every task, list, sub-task, reminder log row and
     * remaining setting is kept.
     */
    @Test
    fun versionSevenUpgradesWithoutTheDndOverrideAndTheFocusTimer() = runTest {
        createVersion(7) { db ->
            db.execSQL("INSERT INTO lists (id, name, position, is_default) VALUES ('default', 'Inbox', 0, 1)")
            db.execSQL(
                "INSERT INTO tasks (id, list_id, title, notes, priority, position, created_at, updated_at) " +
                    "VALUES ('t1', 'default', 'Call bank', '', 1, 0, 0, 0)",
            )
            db.execSQL("INSERT INTO subtasks (id, task_id, title, done, position) VALUES ('s1', 't1', 'Fees', 1, 0)")
            db.execSQL(
                "INSERT INTO reminder_log (task_id, due_at, fired_at, fired_by) VALUES ('t1', 10, 12, 'ALARM')",
            )
            db.execSQL(
                "INSERT INTO settings (id, default_reminder_time, date_only_gets_reminder, heads_up_minutes, " +
                    "overdue_reminders, overdue_reminder_time, dnd_override, focus_minutes, break_minutes, " +
                    "focus_custom_minutes, break_custom_minutes, timer_signal, theme, accent, black_background, " +
                    "clock_format, week_start, haptics, keep_screen_on, last_backup_at) VALUES " +
                    "(1, '08:30', 0, 30, 0, '07:00', 1, 50, 10, 40, 7, 'VIBRATE', 'DARK', 'TEAL', 1, 'H24', " +
                    "'MONDAY', 0, 1, 1763460000000)",
            )
            db.execSQL("INSERT INTO timer_state VALUES (1, 'FOCUS', 1500000, 't1', NULL, 1500000)")
            db.execSQL(
                "INSERT INTO focus_sessions (task_id, started_at, ended_at, focused_ms) " +
                    "VALUES ('t1', 0, 1500000, 1500000)",
            )
        }
        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*Migrations.ALL).build()
        try {
            val expected = Settings(
                defaultReminderTime = LocalTime.of(8, 30),
                dateOnlyGetsReminder = false,
                headsUp = HeadsUp.THIRTY,
                overdueReminders = false,
                overdueReminderTime = LocalTime.of(7, 0),
                theme = ThemeMode.DARK,
                accent = Accent.TEAL,
                blackBackground = true,
                clockFormat = ClockFormat.H24,
                weekStart = WeekStart.MONDAY,
                haptics = false,
                lastBackupAt = Instant.ofEpochMilli(1_763_460_000_000),
            )
            assertEquals(expected, room.settings().get()!!.toDomain())
            assertEquals("Call bank", room.tasks().get("t1")?.title)
            assertEquals(1, count(room, "subtasks"))
            assertEquals(1, count(room, "reminder_log"))
            assertFocusTablesGone(room)
        } finally {
            room.close()
        }
    }

    /** A default list the user renamed keeps its name. */
    @Test
    fun versionSixKeepsARenamedDefaultList() = runTest {
        createVersion(6) { db ->
            db.execSQL("INSERT INTO lists (id, name, position, is_default) VALUES ('default', 'Errands', 0, 1)")
        }
        val room = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*Migrations.ALL).build()
        try {
            assertEquals(listOf("Errands"), room.lists().all().map { it.name })
        } finally {
            room.close()
        }
    }

    /** The settings added after version 3, the display settings, start at the defaults. */
    private fun assertAddedSettingsAtDefaults(settings: SettingsEntity) {
        val domain = settings.toDomain()
        val defaults = Settings()
        assertEquals(defaults.clockFormat, domain.clockFormat)
        assertEquals(defaults.weekStart, domain.weekStart)
        assertEquals(defaults.haptics, domain.haptics)
        assertEquals(defaults.accent, domain.accent)
        assertEquals(defaults.blackBackground, domain.blackBackground)
    }

    private fun count(room: AppDatabase, table: String): Int =
        room.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use {
            it.moveToFirst()
            it.getInt(0)
        }

    /** The focus timer's tables are gone after the upgrade. */
    private fun assertFocusTablesGone(room: AppDatabase) {
        val tables = room.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'")
            .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
        assertFalse("timer_state" in tables)
        assertFalse("focus_sessions" in tables)
    }

    private companion object {
        /** Unit tests run in the module directory. */
        val SCHEMAS = File("schemas/com.aliraza.dailytodos.data.db.AppDatabase")
    }
}
