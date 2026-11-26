package com.aliraza.dailytodos.core.parse

import com.aliraza.dailytodos.core.model.Priority
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.time.LocalDate
import java.time.LocalTime

/**
 * One row per typed line with a repeat, in its storage form. "Now" is [QuickAddParserTableTest.NOW],
 * Wednesday 2026-11-18 at 10:30: today is an occurrence of "every wed", and 9am has already passed.
 */
@RunWith(Parameterized::class)
class RepeatParserTableTest(private val row: Row) {

    data class Row(
        val input: String,
        val title: String,
        val date: String? = null,
        val time: String? = null,
        val repeat: String? = null,
        val priority: Int = 0,
        val list: String? = null,
        val newList: Boolean = false,
    ) {
        override fun toString() = "\"$input\""
    }

    @Test
    fun parses() {
        val result = QuickAddParser.parse(
            QuickAddInput(row.input, QuickAddParserTableTest.NOW, listNames = QuickAddParserTableTest.LISTS),
        )
        val expected = listOf(row.title, row.date?.let(LocalDate::parse), row.time?.let(LocalTime::parse))
        assertEquals("title, date, time", expected, listOf(result.title, result.date, result.time))
        assertEquals("repeat", row.repeat, result.repeat?.encode())
        assertEquals("priority", Priority.fromLevel(row.priority), result.priority)
        assertEquals("list", row.list, result.listName)
        assertEquals("new list", row.newList, result.newList)
    }

    companion object {
        private const val TODAY = "2026-11-18"
        private const val TOMORROW = "2026-11-19"
        private const val FRIDAY = "2026-11-20"

        private fun none(input: String) = Row(input, input)

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun rows(): List<Row> = daily + weekly + monthly + yearly + combined + negatives

        /** With no date a repeat starts on its first occurrence; a time already passed today moves it on. */
        private val daily = listOf(
            Row("Water plants every day", "Water plants", TODAY, repeat = "d/1"),
            Row("Water plants daily", "Water plants", TODAY, repeat = "d/1"),
            Row("Do nothing every day 3pm", "Do nothing", TODAY, "15:00", repeat = "d/1"),
            Row("Stretch every day 9am", "Stretch", TOMORROW, "09:00", repeat = "d/1"),
            Row("Stretch daily 9am", "Stretch", TOMORROW, "09:00", repeat = "d/1"),
            Row("Take pills daily at 8", "Take pills", TODAY, "20:00", repeat = "d/1"),
            Row("Backup every 3 days", "Backup", TODAY, repeat = "d/3"),
            Row("Backup every 3d", "Backup", TODAY, repeat = "d/3"),
            Row("Stretch every 1 day", "Stretch", TODAY, repeat = "d/1"),
            Row("Floss every other day", "Floss", TODAY, repeat = "d/2"),
            Row("Standup every weekday", "Standup", TODAY, repeat = "wd"),
            Row("Standup every weekday 9am", "Standup", TOMORROW, "09:00", repeat = "wd"),
            Row("Standup every weekday tonight", "Standup", TODAY, "20:00", repeat = "wd"),
        )

        /** Weekdays as named; with none, the day of the task's date, or of today. */
        private val weekly = listOf(
            Row("Gym every monday and thursday", "Gym", TOMORROW, repeat = "w/1/MO,TH"),
            Row("Gym every tue, thu", "Gym", TOMORROW, repeat = "w/1/TU,TH"),
            Row("Gym every friday", "Gym", FRIDAY, repeat = "w/1/FR"),
            Row("Gym every sat", "Gym", "2026-11-21", repeat = "w/1/SA"),
            Row("Gym every wed", "Gym", TODAY, repeat = "w/1/WE"),
            Row("Gym every mon wed fri", "Gym", TODAY, repeat = "w/1/MO,WE,FR"),
            Row("Review every week", "Review", TODAY, repeat = "w/1/WE"),
            Row("Review weekly", "Review", TODAY, repeat = "w/1/WE"),
            Row("Review every week friday", "Review", FRIDAY, repeat = "w/1/FR"),
            Row("Review every week on fri", "Review", FRIDAY, repeat = "w/1/FR"),
            Row("Review weekly on fri", "Review", FRIDAY, repeat = "w/1/FR"),
            Row("Bins every 2 weeks", "Bins", TODAY, repeat = "w/2/WE"),
            Row("Bins every 2w", "Bins", TODAY, repeat = "w/2/WE"),
            Row("Bins every other week", "Bins", TODAY, repeat = "w/2/WE"),
            Row("Bins every 2 weeks on tue", "Bins", "2026-11-24", repeat = "w/2/TU"),
            Row("Call mum every sunday evening", "Call mum", "2026-11-22", "18:00", repeat = "w/1/SU"),
        )

        /** A month too short for the day uses its last day. */
        private val monthly = listOf(
            Row("Pay rent every month", "Pay rent", TODAY, repeat = "m/1/18"),
            Row("Pay rent monthly", "Pay rent", TODAY, repeat = "m/1/18"),
            Row("Pay rent every month on the 5th", "Pay rent", "2026-12-05", repeat = "m/1/5"),
            Row("Pay rent monthly on 5th", "Pay rent", "2026-12-05", repeat = "m/1/5"),
            Row("Pay rent every month on the 18th 9am", "Pay rent", "2026-12-18", "09:00", repeat = "m/1/18"),
            Row("Pay rent monthly on the 31st", "Pay rent", "2026-11-30", repeat = "m/1/31"),
            Row("Pay rent every month 25 nov", "Pay rent", "2026-11-25", repeat = "m/1/25"),
            Row("Pay rent every month on 5 dec", "Pay rent", "2026-12-05", repeat = "m/1/5"),
            Row("Pay rent by friday every month", "Pay rent", FRIDAY, repeat = "m/1/20"),
            Row("Invoice every 3 months", "Invoice", TODAY, repeat = "m/3/18"),
        )

        /** 29 February is 28 February in other years. */
        private val yearly = listOf(
            Row("Birthday every year on 29 feb", "Birthday", "2027-02-28", repeat = "y/1/02-29"),
            Row("Birthday every year on feb 3", "Birthday", "2027-02-03", repeat = "y/1/02-03"),
            Row("Birthday yearly on the 3rd of march", "Birthday", "2027-03-03", repeat = "y/1/03-03"),
            Row("Renew every year", "Renew", TODAY, repeat = "y/1/11-18"),
            Row("Renew yearly 25 dec", "Renew", "2026-12-25", repeat = "y/1/12-25"),
            Row("Renew every 2 years", "Renew", TODAY, repeat = "y/2/11-18"),
        )

        private val combined = listOf(
            Row(
                "Gym every mon wed 7am p2 #health",
                "Gym",
                "2026-11-23",
                "07:00",
                repeat = "w/1/MO,WE",
                priority = 2,
                list = "Health",
                newList = true,
            ),
            // A typed date stays as typed, even when it is not one of the named days.
            Row("Gym every mon wed tomorrow", "Gym", TOMORROW, repeat = "w/1/MO,WE"),
            Row("Take pills daily p1", "Take pills", TODAY, repeat = "d/1", priority = 1),
            Row("Water plants daily #groceries", "Water plants", TODAY, repeat = "d/1", list = "Groceries"),
            Row("Run every day every week", "Run every week", TODAY, repeat = "d/1"),
            // At the start of the line "Every" counts, as "Tomorrow" does; one tap un-recognises it.
            Row("Every day counts", "counts", TODAY, repeat = "d/1"),
            Row("Every monday call mum", "call mum", "2026-11-23", repeat = "w/1/MO"),
        )

        private val negatives = listOf(
            none("Read Every Day book"),
            none("Buy The Daily"),
            none("Call grandma every so often"),
            none("Smile every time"),
            none("Buy everyday carry"),
            none("Daily standup notes"),
            none("Weekly review"),
            none("Monthly report draft"),
            none("Read the daily news"),
            none("Read every other book"),
            none("Every one of them"),
            none("Walk every 0 days"),
            none("Walk every 400 days"),
            none("Stretch every 2 minutes"),
            none("every day"),
            none("Weekly"),
        )
    }
}
