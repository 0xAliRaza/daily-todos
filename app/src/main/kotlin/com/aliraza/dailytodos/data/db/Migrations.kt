package com.aliraza.dailytodos.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Schema upgrades. Each one keeps every task, list and setting; schemas/ holds every version. */
object Migrations {
    /**
     * Version 2: focus belongs to a task. Adds the focus sessions, drops the "breaks" switch from settings
     * and gives the timer its round length. A timer running during the upgrade is dropped: SQLite before
     * Android 12 cannot drop a column, and a lost countdown costs one tap.
     */
    val V1_TO_V2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `focus_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`task_id` TEXT, `started_at` INTEGER NOT NULL, `ended_at` INTEGER NOT NULL, " +
                    "`focused_ms` INTEGER NOT NULL, FOREIGN KEY(`task_id`) REFERENCES `tasks`(`id`) " +
                    "ON UPDATE NO ACTION ON DELETE SET NULL )",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_focus_sessions_task_id` ON `focus_sessions` (`task_id`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_focus_sessions_ended_at` ON `focus_sessions` (`ended_at`)")

            val kept = "`id`, `default_reminder_time`, `undated_gets_tomorrow`, `date_only_gets_reminder`, " +
                "`heads_up_minutes`, `overdue_reminders`, `overdue_reminder_time`, `dnd_override`, " +
                "`focus_minutes`, `break_minutes`, `timer_signal`, `theme`, `last_backup_at`"
            db.execSQL(
                "CREATE TABLE `settings_new` (`id` INTEGER NOT NULL, `default_reminder_time` TEXT NOT NULL, " +
                    "`undated_gets_tomorrow` INTEGER NOT NULL, `date_only_gets_reminder` INTEGER NOT NULL, " +
                    "`heads_up_minutes` INTEGER NOT NULL, `overdue_reminders` INTEGER NOT NULL, " +
                    "`overdue_reminder_time` TEXT NOT NULL, `dnd_override` INTEGER NOT NULL, " +
                    "`focus_minutes` INTEGER NOT NULL, `break_minutes` INTEGER NOT NULL, " +
                    "`timer_signal` TEXT NOT NULL, `theme` TEXT NOT NULL, `last_backup_at` INTEGER, " +
                    "PRIMARY KEY(`id`))",
            )
            db.execSQL("INSERT INTO `settings_new` ($kept) SELECT $kept FROM `settings`")
            db.execSQL("DROP TABLE `settings`")
            db.execSQL("ALTER TABLE `settings_new` RENAME TO `settings`")

            db.execSQL("DROP TABLE `timer_state`")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `timer_state` (`id` INTEGER NOT NULL, `phase` TEXT NOT NULL, " +
                    "`ends_at` INTEGER, `task_id` TEXT, `paused_remaining_ms` INTEGER, `round_ms` INTEGER, " +
                    "PRIMARY KEY(`id`))",
            )
        }
    }

    /** Version 3: the timer's fourth chip, the last focus and break lengths picked by hand. */
    val V2_TO_V3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `settings` ADD COLUMN `focus_custom_minutes` INTEGER NOT NULL DEFAULT 90")
            db.execSQL("ALTER TABLE `settings` ADD COLUMN `break_custom_minutes` INTEGER NOT NULL DEFAULT 20")
        }
    }

    /** Version 4: the display settings, clock format, first day of the week and haptics. */
    val V3_TO_V4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `settings` ADD COLUMN `clock_format` TEXT NOT NULL DEFAULT 'H12'")
            db.execSQL("ALTER TABLE `settings` ADD COLUMN `week_start` TEXT NOT NULL DEFAULT 'PHONE'")
            db.execSQL("ALTER TABLE `settings` ADD COLUMN `haptics` INTEGER NOT NULL DEFAULT 1")
        }
    }

    /** Version 5: keep the screen on while a focus round or break counts down. */
    val V4_TO_V5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `settings` ADD COLUMN `keep_screen_on` INTEGER NOT NULL DEFAULT 0")
        }
    }

    /** Version 6: the accent colour and the black background for the dark theme. */
    val V5_TO_V6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `settings` ADD COLUMN `accent` TEXT NOT NULL DEFAULT 'INK_BLUE'")
            db.execSQL("ALTER TABLE `settings` ADD COLUMN `black_background` INTEGER NOT NULL DEFAULT 0")
        }
    }

    /**
     * Version 7: repeating tasks, planned lengths and the Inbox. Tasks gain a nullable repeat and a
     * nullable length in minutes; the "undated tasks get
     * tomorrow" switch leaves settings, which SQLite before Android 12 can only do by rebuilding the table;
     * and the default list is renamed from "Daily" to "Inbox", unless the user already gave it a name.
     */
    val V6_TO_V7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `repeat` TEXT")
            db.execSQL("ALTER TABLE `tasks` ADD COLUMN `duration_min` INTEGER")
            dropUndatedGetsTomorrow(db)
            db.execSQL("UPDATE `lists` SET `name` = 'Inbox' WHERE `is_default` = 1 AND `name` = 'Daily'")
        }

        private fun dropUndatedGetsTomorrow(db: SupportSQLiteDatabase) {
            val kept = "`id`, `default_reminder_time`, `date_only_gets_reminder`, `heads_up_minutes`, " +
                "`overdue_reminders`, `overdue_reminder_time`, `dnd_override`, `focus_minutes`, `break_minutes`, " +
                "`focus_custom_minutes`, `break_custom_minutes`, `timer_signal`, `theme`, `accent`, " +
                "`black_background`, `clock_format`, `week_start`, `haptics`, `keep_screen_on`, `last_backup_at`"
            db.execSQL(
                "CREATE TABLE `settings_new` (`id` INTEGER NOT NULL, `default_reminder_time` TEXT NOT NULL, " +
                    "`date_only_gets_reminder` INTEGER NOT NULL, `heads_up_minutes` INTEGER NOT NULL, " +
                    "`overdue_reminders` INTEGER NOT NULL, `overdue_reminder_time` TEXT NOT NULL, " +
                    "`dnd_override` INTEGER NOT NULL, `focus_minutes` INTEGER NOT NULL, " +
                    "`break_minutes` INTEGER NOT NULL, `focus_custom_minutes` INTEGER NOT NULL DEFAULT 90, " +
                    "`break_custom_minutes` INTEGER NOT NULL DEFAULT 20, `timer_signal` TEXT NOT NULL, " +
                    "`theme` TEXT NOT NULL, `accent` TEXT NOT NULL DEFAULT 'INK_BLUE', " +
                    "`black_background` INTEGER NOT NULL DEFAULT 0, `clock_format` TEXT NOT NULL DEFAULT 'H12', " +
                    "`week_start` TEXT NOT NULL DEFAULT 'PHONE', `haptics` INTEGER NOT NULL DEFAULT 1, " +
                    "`keep_screen_on` INTEGER NOT NULL DEFAULT 0, `last_backup_at` INTEGER, PRIMARY KEY(`id`))",
            )
            db.execSQL("INSERT INTO `settings_new` ($kept) SELECT $kept FROM `settings`")
            db.execSQL("DROP TABLE `settings`")
            db.execSQL("ALTER TABLE `settings_new` RENAME TO `settings`")
        }
    }

    /**
     * Version 8: the focus timer is gone. Its stored state and recorded sessions are dropped, and settings
     * lose its columns and the Do Not Disturb override (reminders use the standard channel), which SQLite
     * before Android 12 can only do by rebuilding the table.
     */
    val V7_TO_V8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            val kept = "`id`, `default_reminder_time`, `date_only_gets_reminder`, `heads_up_minutes`, " +
                "`overdue_reminders`, `overdue_reminder_time`, `theme`, `accent`, `black_background`, " +
                "`clock_format`, `week_start`, `haptics`, `last_backup_at`"
            db.execSQL(
                "CREATE TABLE `settings_new` (`id` INTEGER NOT NULL, `default_reminder_time` TEXT NOT NULL, " +
                    "`date_only_gets_reminder` INTEGER NOT NULL, `heads_up_minutes` INTEGER NOT NULL, " +
                    "`overdue_reminders` INTEGER NOT NULL, `overdue_reminder_time` TEXT NOT NULL, " +
                    "`theme` TEXT NOT NULL, `accent` TEXT NOT NULL DEFAULT 'INK_BLUE', " +
                    "`black_background` INTEGER NOT NULL DEFAULT 0, `clock_format` TEXT NOT NULL DEFAULT 'H12', " +
                    "`week_start` TEXT NOT NULL DEFAULT 'PHONE', `haptics` INTEGER NOT NULL DEFAULT 1, " +
                    "`last_backup_at` INTEGER, PRIMARY KEY(`id`))",
            )
            db.execSQL("INSERT INTO `settings_new` ($kept) SELECT $kept FROM `settings`")
            db.execSQL("DROP TABLE `settings`")
            db.execSQL("ALTER TABLE `settings_new` RENAME TO `settings`")
            db.execSQL("DROP TABLE IF EXISTS `timer_state`")
            db.execSQL("DROP TABLE IF EXISTS `focus_sessions`")
        }
    }

    val ALL = arrayOf(V1_TO_V2, V2_TO_V3, V3_TO_V4, V4_TO_V5, V5_TO_V6, V6_TO_V7, V7_TO_V8)
}
