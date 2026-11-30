package com.aliraza.dailytodos.core.backup

import com.aliraza.dailytodos.core.model.Accent
import com.aliraza.dailytodos.core.model.ClockFormat
import com.aliraza.dailytodos.core.model.FiredBy
import com.aliraza.dailytodos.core.model.HeadsUp
import com.aliraza.dailytodos.core.model.Priority
import com.aliraza.dailytodos.core.model.ReminderLogEntry
import com.aliraza.dailytodos.core.model.Repeat
import com.aliraza.dailytodos.core.model.Settings
import com.aliraza.dailytodos.core.model.Subtask
import com.aliraza.dailytodos.core.model.Task
import com.aliraza.dailytodos.core.model.TaskList
import com.aliraza.dailytodos.core.model.ThemeMode
import com.aliraza.dailytodos.core.model.WeekStart
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class BackupCodecTest {
    private val exportedAt = Instant.parse("2026-11-18T12:00:00Z")
    private val json = Json { prettyPrint = true }

    private val sample = BackupContent(
        settings = Settings(
            defaultReminderTime = LocalTime.of(8, 30),
            headsUp = HeadsUp.THIRTY,
            overdueReminderTime = LocalTime.of(7, 0),
            theme = ThemeMode.DARK,
            accent = Accent.TEAL,
            blackBackground = true,
            clockFormat = ClockFormat.H24,
            weekStart = WeekStart.SUNDAY,
            haptics = false,
            lastBackupAt = Instant.parse("2026-11-01T08:00:00Z"),
        ),
        lists = listOf(TaskList("default", "Daily", 0, true), TaskList("g", "Groceries", 1, false)),
        tasks = listOf(
            Task(
                id = "t1",
                listId = "default",
                title = "Call bank \"about\" the loan — ünïcødé ✓",
                notes = "line one\nline two",
                priority = Priority.P1,
                dueDate = LocalDate.of(2026, 11, 19),
                dueTime = LocalTime.of(16, 0),
                position = 3,
                snoozedUntil = Instant.parse("2026-11-19T15:10:00Z"),
                notifiedFor = Instant.parse("2026-11-19T15:00:00Z"),
                completedAt = Instant.parse("2026-11-19T16:30:00.123Z"),
                createdAt = Instant.parse("2026-11-18T09:00:00Z"),
                updatedAt = Instant.parse("2026-11-19T16:30:00.123Z"),
            ),
            Task(
                id = "t2",
                listId = "g",
                title = "Milk",
                createdAt = Instant.parse("2026-11-18T09:01:00Z"),
                updatedAt = Instant.parse("2026-11-18T09:01:00Z"),
            ),
            Task(
                id = "t3",
                listId = "default",
                title = "Water the plants",
                dueDate = LocalDate.of(2026, 11, 23),
                dueTime = LocalTime.of(8, 0),
                repeat = Repeat.Weekly(2, setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)),
                duration = Duration.ofMinutes(45),
                position = 4,
                createdAt = Instant.parse("2026-11-18T09:02:00Z"),
                updatedAt = Instant.parse("2026-11-18T09:02:00Z"),
            ),
        ),
        subtasks = listOf(Subtask("s1", "t1", "Find account number", true, 0)),
        reminderHistory = listOf(
            ReminderLogEntry(
                "t1",
                Instant.parse("2026-11-19T15:00:00Z"),
                Instant.parse("2026-11-19T15:00:02Z"),
                FiredBy.BEFORE_UNLOCK,
            ),
        ),
    )

    private fun valid(): String = BackupCodec.encode(sample, exportedAt)

    /** The sample file with [change] applied to its JSON tree. */
    private fun edited(change: (JsonObject) -> JsonObject): String =
        json.encodeToString(JsonObject.serializer(), change(json.parseToJsonElement(valid()).jsonObject))

    private fun file(change: (BackupFile) -> BackupFile): String {
        val original = json.decodeFromString(BackupFile.serializer(), valid())
        return json.encodeToString(BackupFile.serializer(), change(original))
    }

    private fun assertRejected(reason: RejectReason, text: String) {
        val result = BackupCodec.decode(text)
        assertEquals(result.toString(), reason, (result as? BackupReadResult.Rejected)?.reason)
    }

    @Test
    fun everythingSurvivesARoundTrip() {
        assertEquals(BackupReadResult.Accepted(sample), BackupCodec.decode(valid()))
    }

    @Test
    fun fileIsReadableJsonWithItsFormatAndVersion() {
        val root = json.parseToJsonElement(valid()).jsonObject
        assertEquals(JsonPrimitive("daily-todos-backup"), root["format"])
        assertEquals(JsonPrimitive(4), root["version"])
        assertTrue(valid().contains("\"repeat\": \"w/2/MO,WE\""))
        assertTrue(valid().contains("\"durationMinutes\": 45"))
        assertTrue(valid().contains("\"dueTime\": \"16:00\""))
        assertTrue(valid().contains("\"dueDate\": \"2026-11-19\""))
    }

    @Test
    fun aBackupFromBeforeTheRenameStillImports() {
        val legacy = edited { JsonObject(it + ("format" to JsonPrimitive("daily-tasks-backup"))) }
        assertEquals(BackupReadResult.Accepted(sample), BackupCodec.decode(legacy))
    }

    @Test
    fun refusesWhatIsNotOurFile() {
        assertRejected(RejectReason.MALFORMED, "not json at all")
        assertRejected(RejectReason.NOT_A_BACKUP, "[1, 2, 3]")
        assertRejected(RejectReason.NOT_A_BACKUP, """{"hello": "world"}""")
        assertRejected(RejectReason.NOT_A_BACKUP, edited { JsonObject(it + ("format" to JsonPrimitive("other"))) })
    }

    /** What a file from before version 3 holds: the sample without repeats and lengths, which those lack. */
    private val sampleWithoutRepeats = sample.copy(tasks = sample.tasks.map { it.copy(repeat = null, duration = null) })

    /** The focus timer's settings and the Do Not Disturb override, as versions 1 to 3 wrote them. */
    private val focusSettings = mapOf(
        "dndOverride" to JsonPrimitive(true),
        "focusMinutes" to JsonPrimitive(50),
        "breakMinutes" to JsonPrimitive(10),
        "focusCustomMinutes" to JsonPrimitive(40),
        "breakCustomMinutes" to JsonPrimitive(7),
        "timerSignal" to JsonPrimitive("VIBRATE"),
        "keepScreenOn" to JsonPrimitive(true),
    )

    /** Focus recorded on a task and on one deleted since, as versions 2 and 3 wrote it. */
    private val focusSessions = JsonArray(
        listOf(
            session("t1", "2026-11-19T09:00:00Z", "2026-11-19T09:30:00Z", 1_500_000),
            session(null, "2026-11-18T09:00:00Z", "2026-11-18T09:12:30Z", 750_000),
        ),
    )

    private fun session(taskId: String?, startedAt: String, endedAt: String, focusedMs: Long) = JsonObject(
        mapOf(
            "taskId" to JsonPrimitive(taskId),
            "startedAt" to JsonPrimitive(startedAt),
            "endedAt" to JsonPrimitive(endedAt),
            "focusedMs" to JsonPrimitive(focusedMs),
        ),
    )

    /**
     * The sample as version [version] (1 to 3) wrote it: settings carry the focus timer's and the Do Not
     * Disturb override, plus [settings]; the file carries focus sessions. [change] makes it older still.
     */
    private fun beforeVersionFour(
        version: Int,
        settings: Map<String, JsonElement> = emptyMap(),
        change: (JsonObject) -> JsonObject = { it },
    ): String = edited { root ->
        val old = root.getValue("settings").jsonObject + focusSettings + settings
        change(
            JsonObject(
                root + mapOf(
                    "version" to JsonPrimitive(version),
                    "settings" to JsonObject(old),
                    "focusSessions" to focusSessions,
                ),
            ),
        )
    }

    /** Before version 3 settings carry the "undated tasks get tomorrow" switch and tasks have no repeat. */
    private fun beforeVersionThree(
        version: Int,
        settings: Map<String, JsonElement> = emptyMap(),
        change: (JsonObject) -> JsonObject = { it },
    ): String = beforeVersionFour(version, settings + ("undatedGetsTomorrow" to JsonPrimitive(false))) { root ->
        val tasks = root.getValue("tasks").jsonArray.map { JsonObject(it.jsonObject - "repeat" - "durationMinutes") }
        change(JsonObject(root + ("tasks" to JsonArray(tasks))))
    }

    /** A version 1 file, as 0.1 builds before focus sessions wrote it: a "breaks" switch, no sessions. */
    private fun versionOne(): String {
        val file = beforeVersionThree(1, mapOf("breaksEnabled" to JsonPrimitive(false)))
        val root = json.parseToJsonElement(file).jsonObject
        return json.encodeToString(JsonObject.serializer(), JsonObject(root - "focusSessions"))
    }

    @Test
    fun aVersionOneFileStillImports() {
        assertEquals(BackupReadResult.Accepted(sampleWithoutRepeats), BackupCodec.decode(versionOne()))
    }

    /** Version 3 dropped the "undated tasks get tomorrow" switch; a version 2 file still imports. */
    @Test
    fun aVersionTwoFileWithTheUndatedSwitchStillImports() {
        assertEquals(BackupReadResult.Accepted(sampleWithoutRepeats), BackupCodec.decode(beforeVersionThree(2)))
    }

    /** A version 2 file written before the fourth timer chip and keep screen on still imports. */
    @Test
    fun aVersionTwoFileWithoutTheLaterTimerSettingsStillImports() {
        val older = beforeVersionThree(2) { root: JsonObject ->
            val settings = root.getValue("settings").jsonObject
            val trimmed = settings - "focusCustomMinutes" - "breakCustomMinutes" - "keepScreenOn"
            JsonObject(root + ("settings" to JsonObject(trimmed)))
        }
        assertEquals(BackupReadResult.Accepted(sampleWithoutRepeats), BackupCodec.decode(older))
    }

    /**
     * Version 4 dropped the focus timer and the Do Not Disturb override; a version 3 file with its focus
     * settings and sessions still imports, without them.
     */
    @Test
    fun aVersionThreeFileWithFocusDataStillImports() {
        assertEquals(BackupReadResult.Accepted(sample), BackupCodec.decode(beforeVersionFour(3)))
    }

    /** From version 4 on, a file that still has focus data or the override is not one this app wrote. */
    @Test
    fun aVersionFourFileWithFocusDataIsRefused() {
        focusSettings.forEach { (key, value) ->
            val stale = edited { root ->
                val settings = root.getValue("settings").jsonObject
                JsonObject(root + ("settings" to JsonObject(settings + (key to value))))
            }
            assertRejected(RejectReason.MALFORMED, stale)
        }
        assertRejected(RejectReason.MALFORMED, edited { JsonObject(it + ("focusSessions" to focusSessions)) })
    }

    /** The switch is gone from version 3 on: a current file that still has it is not one this app wrote. */
    @Test
    fun aVersionThreeFileWithTheUndatedSwitchIsRefused() {
        val stale = edited { root ->
            val settings = root.getValue("settings").jsonObject
            JsonObject(root + ("settings" to JsonObject(settings + ("undatedGetsTomorrow" to JsonPrimitive(true)))))
        }
        assertRejected(RejectReason.MALFORMED, stale)
    }

    @Test
    fun aTaskWithoutARepeatFieldNeverRepeats() {
        val older = edited { root ->
            val tasks = root.getValue("tasks").jsonArray.map { JsonObject(it.jsonObject - "repeat") }
            JsonObject(root + ("tasks" to JsonArray(tasks)))
        }
        val expected = sample.copy(tasks = sample.tasks.map { it.copy(repeat = null) })
        assertEquals(BackupReadResult.Accepted(expected), BackupCodec.decode(older))
    }

    @Test
    fun aTaskWithoutADurationFieldHasNoPlannedLength() {
        val older = edited { root ->
            val tasks = root.getValue("tasks").jsonArray.map { JsonObject(it.jsonObject - "durationMinutes") }
            JsonObject(root + ("tasks" to JsonArray(tasks)))
        }
        val expected = sample.copy(tasks = sample.tasks.map { it.copy(duration = null) })
        assertEquals(BackupReadResult.Accepted(expected), BackupCodec.decode(older))
    }

    @Test
    fun refusesLengthsThisAppNeverWrites() {
        listOf(0, -30, 1441, Int.MAX_VALUE).forEach { minutes ->
            val bad = file { f -> f.copy(tasks = f.tasks.map { it.copy(durationMinutes = minutes) }) }
            assertRejected(RejectReason.INVALID, bad)
        }
    }

    @Test
    fun refusesRepeatsThisAppNeverWrites() {
        val hostile = listOf(
            "",
            " ",
            "d/0",
            "d/366",
            "d/01",
            " d/1",
            "d/1\u0000",
            "w/1/MO,MO",
            "w/1/",
            "m/1/32",
            "y/1/02-30",
            "every day",
            "w/1/" + "MO,".repeat(Limits.MAX_REPEAT_LENGTH),
            "x".repeat(100_000),
        )
        hostile.forEach { repeat ->
            assertRejected(RejectReason.INVALID, file { f -> f.copy(tasks = f.tasks.map { it.copy(repeat = repeat) }) })
        }
    }

    /** A version 2 file written before the display settings: no clock, week start or haptics. */
    @Test
    fun aVersionTwoFileWithoutDisplaySettingsImportsWithTheDefaults() {
        val older = edited { root ->
            val settings = root.getValue("settings").jsonObject
            JsonObject(root + ("settings" to JsonObject(settings - "clockFormat" - "weekStart" - "haptics")))
        }
        val defaults = Settings()
        val expected = sample.settings.copy(
            clockFormat = defaults.clockFormat,
            weekStart = defaults.weekStart,
            haptics = defaults.haptics,
        )
        assertEquals(BackupReadResult.Accepted(sample.copy(settings = expected)), BackupCodec.decode(older))
    }

    @Test
    fun exportsTheDisplaySettings() {
        assertTrue(valid().contains("\"clockFormat\": \"H24\""))
        assertTrue(valid().contains("\"weekStart\": \"SUNDAY\""))
        assertTrue(valid().contains("\"haptics\": false"))
    }

    /** A version 2 file written before the accent setting reads ink blue on the plain dark page. */
    @Test
    fun aFileWithoutAccentImportsTheDefaults() {
        val older = edited { root ->
            val settings = root.getValue("settings").jsonObject
            JsonObject(root + ("settings" to JsonObject(settings - "accent" - "blackBackground")))
        }
        val expected = sample.settings.copy(accent = Accent.INK_BLUE, blackBackground = false)
        assertEquals(BackupReadResult.Accepted(sample.copy(settings = expected)), BackupCodec.decode(older))
    }

    @Test
    fun exportsTheAccentAndBlackBackground() {
        assertTrue(valid().contains("\"accent\": \"TEAL\""))
        assertTrue(valid().contains("\"blackBackground\": true"))
    }

    /** docs/backup-format.md documents every settings field the app writes. */
    @Test
    fun theFormatDocListsEverySetting() {
        val doc = File("../docs/backup-format.md").readText()
        val fields = json.parseToJsonElement(valid()).jsonObject.getValue("settings").jsonObject.keys
        fields.forEach { assertTrue("$it is not in the format doc", doc.contains("\"$it\":")) }
    }

    @Test
    fun refusesOtherVersions() {
        val newer = JsonPrimitive(BackupCodec.VERSION + 1)
        assertRejected(RejectReason.NEWER_VERSION, edited { JsonObject(it + ("version" to newer)) })
        assertRejected(RejectReason.INVALID, edited { JsonObject(it + ("version" to JsonPrimitive(0))) })
        assertRejected(RejectReason.MALFORMED, edited { JsonObject(it - "version") })
    }

    @Test
    fun refusesUnknownAndMissingFields() {
        assertRejected(RejectReason.MALFORMED, edited { JsonObject(it + ("extra" to JsonPrimitive(true))) })
        assertRejected(RejectReason.MALFORMED, edited { JsonObject(it - "tasks") })
        assertRejected(RejectReason.MALFORMED, edited { JsonObject(it - "reminderHistory") })
    }

    @Test
    fun refusesTooManyItems() {
        val many = List(Limits.MAX_LISTS + 1) { BackupList("l$it", "List $it", it.toLong(), it == 0) }
        assertRejected(RejectReason.TOO_LARGE, file { it.copy(lists = many) })
    }

    @Test
    fun refusesOverlongAndBlankText() {
        val long = "x".repeat(Limits.MAX_TITLE_LENGTH + 1)
        assertRejected(RejectReason.INVALID, file { f -> f.copy(tasks = f.tasks.map { it.copy(title = long) }) })
        assertRejected(RejectReason.INVALID, file { f -> f.copy(tasks = f.tasks.map { it.copy(id = "") }) })
        assertRejected(RejectReason.INVALID, file { f -> f.copy(lists = f.lists.map { it.copy(name = " ") }) })
    }

    @Test
    fun refusesDuplicateIdsAndBrokenReferences() {
        assertRejected(RejectReason.INVALID, file { f -> f.copy(tasks = f.tasks.map { it.copy(id = "same") }) })
        assertRejected(RejectReason.INVALID, file { f -> f.copy(tasks = f.tasks.map { it.copy(listId = "gone") }) })
        assertRejected(
            RejectReason.INVALID,
            file { f -> f.copy(subtasks = f.subtasks.map { it.copy(taskId = "gone") }) },
        )
    }

    @Test
    fun needsExactlyOneDefaultList() {
        assertRejected(RejectReason.INVALID, file { f -> f.copy(lists = f.lists.map { it.copy(isDefault = false) }) })
        assertRejected(RejectReason.INVALID, file { f -> f.copy(lists = f.lists.map { it.copy(isDefault = true) }) })
    }

    @Test
    fun refusesValuesThisAppNeverWrites() {
        val cases = listOf<(BackupFile) -> BackupFile>(
            { f -> f.copy(tasks = f.tasks.map { it.copy(dueDate = "2026-02-30") }) },
            { f -> f.copy(tasks = f.tasks.map { it.copy(dueTime = "25:00") }) },
            { f -> f.copy(tasks = f.tasks.map { it.copy(priority = 7) }) },
            { f -> f.copy(tasks = f.tasks.map { it.copy(createdAt = "yesterday") }) },
            { f -> f.copy(settings = f.settings.copy(headsUpMinutes = 15)) },
            { f -> f.copy(settings = f.settings.copy(theme = "NEON")) },
            { f -> f.copy(settings = f.settings.copy(clockFormat = "H36")) },
            { f -> f.copy(settings = f.settings.copy(weekStart = "FRIDAY")) },
            { f -> f.copy(reminderHistory = f.reminderHistory.map { it.copy(firedBy = "MAGIC") }) },
        )
        cases.forEach { assertRejected(RejectReason.INVALID, file(it)) }
    }
}
