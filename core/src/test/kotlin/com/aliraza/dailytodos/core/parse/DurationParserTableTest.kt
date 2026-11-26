package com.aliraza.dailytodos.core.parse

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.time.LocalDate
import java.time.LocalTime

/**
 * One row per typed line with a planned length, in minutes. "Now" is [QuickAddParserTableTest.NOW],
 * Wednesday 2026-11-18 at 10:30.
 */
@RunWith(Parameterized::class)
class DurationParserTableTest(private val row: Row) {

    data class Row(
        val input: String,
        val title: String,
        val minutes: Long? = null,
        val date: String? = null,
        val time: String? = null,
        val repeat: String? = null,
        val list: String? = null,
    ) {
        override fun toString() = "\"$input\""
    }

    @Test
    fun parses() {
        val result = QuickAddParser.parse(
            QuickAddInput(row.input, QuickAddParserTableTest.NOW, listNames = QuickAddParserTableTest.LISTS),
        )
        assertEquals("title", row.title, result.title)
        assertEquals("minutes", row.minutes, result.duration?.toMinutes())
        val expected = listOf(row.date?.let(LocalDate::parse), row.time?.let(LocalTime::parse), row.repeat, row.list)
        assertEquals(
            "date, time, repeat, list",
            expected,
            listOf(result.date, result.time, result.repeat?.encode(), result.listName),
        )
    }

    companion object {
        private const val TOMORROW = "2026-11-19"
        private const val MONDAY = "2026-11-23"

        private fun none(input: String) = Row(input, input)

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun rows(): List<Row> = spaced + compact + combined + negatives

        private val spaced = listOf(
            Row("Write report for 1 hour", "Write report", 60),
            Row("Write report for an hour", "Write report", 60),
            Row("Write report for one hour", "Write report", 60),
            Row("Write report for 30 min", "Write report", 30),
            Row("Write report for 30 minutes", "Write report", 30),
            Row("Write report for 1 minute", "Write report", 1),
            Row("Write report for 2 hrs", "Write report", 120),
            Row("Write report for 1.5 hours", "Write report", 90),
            Row("Write report for 1.1 hours", "Write report", 66),
            Row("Write report for half an hour", "Write report", 30),
            Row("Write report for half hour", "Write report", 30),
            Row("Write report for an hour and a half", "Write report", 90),
            Row("Write report for 2 hours and a half", "Write report", 150),
            Row("Write report for 1 hour 30 min", "Write report", 90),
            Row("Write report for 24 hours", "Write report", 1440),
            Row("Write report for 1440 min", "Write report", 1440),
        )

        private val compact = listOf(
            Row("Write report for 90m", "Write report", 90),
            Row("Write report for 45min", "Write report", 45),
            Row("Write report for 2h", "Write report", 120),
            Row("Write report for 2hrs", "Write report", 120),
            Row("Write report for 1.5h", "Write report", 90),
            Row("Write report for 1h30", "Write report", 90),
            Row("Write report for 1h30m", "Write report", 90),
            Row("Write report for 1h 30m", "Write report", 90),
            Row("Write report, for 20 min.", "Write report", 20),
        )

        private val combined = listOf(
            Row("Write report tomorrow 4pm for 1h30", "Write report", 90, TOMORROW, "16:00"),
            Row("Write report for 1h30 tomorrow 4pm", "Write report", 90, TOMORROW, "16:00"),
            Row("Write report tomorrow at 4 for 2 hours", "Write report", 120, TOMORROW, "16:00"),
            Row("Gym every mon wed 7am for 1h #groceries", "Gym", 60, MONDAY, "07:00", "w/1/MO,WE", "Groceries"),
            Row("Read for 20 min in 2 hours", "Read", 20, "2026-11-18", "12:30"),
            Row("Run for 30 min for 2 hours", "Run for 2 hours", 30),
        )

        /** No "for", no unit, or a unit that is not minutes or hours: the words stay in the title. */
        private val negatives = listOf(
            none("Read 2 hours of notes"),
            none("Table for 2"),
            none("Table for 2 people"),
            none("Gift for mum"),
            none("Wait for 45"),
            none("Holiday for 3 days"),
            none("Leave for 2 weeks"),
            none("Write report for 25 hours"),
            none("Write report for 0 min"),
            none("Write report for 0.5 min"),
            none("Write report for 2h61"),
            none("Waiting For an Hour"),
            none("for 1 hour"),
            none("Shop for hours"),
        )
    }
}
