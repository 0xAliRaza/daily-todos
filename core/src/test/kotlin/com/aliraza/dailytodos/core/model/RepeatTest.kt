package com.aliraza.dailytodos.core.model

import com.aliraza.dailytodos.core.model.Repeat.Daily
import com.aliraza.dailytodos.core.model.Repeat.Monthly
import com.aliraza.dailytodos.core.model.Repeat.Weekdays
import com.aliraza.dailytodos.core.model.Repeat.Weekly
import com.aliraza.dailytodos.core.model.Repeat.Yearly
import com.aliraza.dailytodos.core.parse.QuickAddInput
import com.aliraza.dailytodos.core.parse.QuickAddParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month

/** Occurrences, the storage form and the quick-add words of every kind of repeat. */
class RepeatTest {
    private fun d(text: String): LocalDate = LocalDate.parse(text)

    private fun assertNext(expected: String, repeat: Repeat, due: String, today: String) =
        assertEquals("$repeat from $due on $today", d(expected), repeat.next(d(due), d(today)))

    // 2026-11-16 is a Monday.

    @Test
    fun dailyMovesPastTheLaterOfDueAndToday() {
        assertNext("2026-11-19", Daily(), due = "2026-11-18", today = "2026-11-18")
        // Overdue, done today: tomorrow, not the day after the old due date.
        assertNext("2026-11-19", Daily(), due = "2026-11-10", today = "2026-11-18")
        // Done early: that occurrence is skipped.
        assertNext("2026-11-21", Daily(), due = "2026-11-20", today = "2026-11-18")
    }

    @Test
    fun everyFewDaysKeepsItsCadenceFromTheDueDate() {
        assertNext("2026-11-19", Daily(3), due = "2026-11-10", today = "2026-11-18")
        assertNext("2026-11-19", Daily(3), due = "2026-11-10", today = "2026-11-16")
        assertNext("2026-11-13", Daily(3), due = "2026-11-10", today = "2026-11-10")
    }

    @Test
    fun weekdaysSkipTheWeekend() {
        assertNext("2026-11-23", Weekdays, due = "2026-11-20", today = "2026-11-20")
        assertNext("2026-11-23", Weekdays, due = "2026-11-16", today = "2026-11-21")
        assertNext("2026-11-18", Weekdays, due = "2026-11-17", today = "2026-11-17")
        assertEquals(d("2026-11-23"), Weekdays.first(d("2026-11-21")))
        assertEquals(d("2026-11-18"), Weekdays.first(d("2026-11-18")))
    }

    @Test
    fun weeklyGoesToTheNextNamedDay() {
        val monWed = Weekly(1, setOf(MONDAY, WEDNESDAY))
        assertNext("2026-11-18", monWed, due = "2026-11-16", today = "2026-11-16")
        assertNext("2026-11-23", monWed, due = "2026-11-18", today = "2026-11-18")
        // A due date that is not one of the days still moves to the next one.
        assertNext("2026-11-23", Weekly(1, setOf(MONDAY)), due = "2026-11-20", today = "2026-11-20")
        assertEquals(d("2026-11-23"), monWed.first(d("2026-11-19")))
        assertEquals(d("2026-11-18"), monWed.first(d("2026-11-18")))
    }

    @Test
    fun everyOtherWeekCountsWeeksFromTheDueDate() {
        val monWed = Weekly(2, setOf(MONDAY, WEDNESDAY))
        assertNext("2026-11-18", monWed, due = "2026-11-16", today = "2026-11-16")
        assertNext("2026-11-30", monWed, due = "2026-11-18", today = "2026-11-18")
        // Overdue into an off week: the next on week.
        assertNext("2026-11-30", monWed, due = "2026-11-16", today = "2026-11-24")
        // Overdue past the last day of an on week.
        assertNext("2026-12-14", monWed, due = "2026-11-16", today = "2026-12-02")
        // Done early: skips its own occurrence.
        assertNext("2026-11-30", monWed, due = "2026-11-18", today = "2026-11-16")
        // From the due date's week (20 Nov, 4 Dec, 18 Dec), not from today's (which would give 11 Dec).
        assertNext("2026-12-18", Weekly(2, setOf(FRIDAY)), due = "2026-11-20", today = "2026-12-07")
    }

    @Test
    fun monthlyClampsToShortMonthsAndKeepsItsDay() {
        val last = Monthly(1, 31)
        assertNext("2026-02-28", last, due = "2026-01-31", today = "2026-01-31")
        assertNext("2026-03-31", last, due = "2026-02-28", today = "2026-02-28")
        assertNext("2026-04-30", last, due = "2026-03-31", today = "2026-03-31")
        assertNext("2026-05-31", last, due = "2026-04-30", today = "2026-04-30")
        assertNext("2028-02-29", last, due = "2028-01-31", today = "2028-01-31")
        assertEquals(d("2026-02-28"), last.first(d("2026-02-10")))
    }

    @Test
    fun monthlyOverdueEarlyAndCadence() {
        val fifth = Monthly(1, 5)
        assertNext("2026-12-05", fifth, due = "2026-11-05", today = "2026-11-18")
        assertNext("2027-01-05", fifth, due = "2026-12-05", today = "2026-11-18")
        // Every 2 months from January: March has passed, so May, not June.
        assertNext("2026-05-15", Monthly(2, 15), due = "2026-01-15", today = "2026-04-01")
        assertNext("2026-03-15", Monthly(2, 15), due = "2026-01-15", today = "2026-03-14")
        assertEquals(d("2026-12-05"), fifth.first(d("2026-11-18")))
        assertEquals(d("2026-12-05"), fifth.first(d("2026-12-05")))
    }

    @Test
    fun yearlyLeapDayFallsOnTheTwentyEighth() {
        val leap = Yearly(1, Month.FEBRUARY, 29)
        assertNext("2029-02-28", leap, due = "2028-02-29", today = "2028-02-29")
        assertNext("2028-02-29", leap, due = "2027-02-28", today = "2027-02-28")
        assertEquals(d("2027-02-28"), leap.first(d("2026-11-18")))
        assertEquals(d("2028-02-29"), leap.first(d("2027-03-01")))
    }

    @Test
    fun everyFewYearsCountsFromTheDueDate() {
        val christmas = Yearly(2, Month.DECEMBER, 25)
        assertNext("2028-12-25", christmas, due = "2026-12-25", today = "2027-12-26")
        assertNext("2030-12-25", christmas, due = "2026-12-25", today = "2029-01-01")
        assertEquals(d("2026-12-25"), christmas.first(d("2026-11-18")))
    }

    @Test
    fun encodesInTheDocumentedForm() {
        val forms = mapOf(
            Daily() to "d/1",
            Daily(3) to "d/3",
            Weekdays to "wd",
            Weekly(2, setOf(WEDNESDAY, MONDAY)) to "w/2/MO,WE",
            Weekly(1, setOf(SUNDAY, SATURDAY, TUESDAY, THURSDAY)) to "w/1/TU,TH,SA,SU",
            Monthly(1, 31) to "m/1/31",
            Yearly(1, Month.FEBRUARY, 29) to "y/1/02-29",
            Yearly(365, Month.DECEMBER, 3) to "y/365/12-03",
        )
        forms.forEach { (repeat, form) ->
            assertEquals(form, repeat.encode())
            assertEquals(repeat, Repeat.decode(form))
        }
    }

    @Test
    fun hostileStorageFormsDecodeToNull() {
        val hostile = listOf(
            "", "x", "wd/1", "WD", " wd", "d", "d/", "d/0", "d/01", "d/366", "d/999", "d/1000", "d/-1",
            "d/1/", " d/1", "d/1 ", "d/1\n", "d/١", "D/1", "w/1", "w/1/", "w/1/mo", "w/1/MO,MO",
            "w/1/MO,,WE", "w/1/MO,", "w/1/XX", "w/0/MO", "w/1/MO,TU,WE,TH,FR,SA,SU,MO", "m/1/0",
            "m/1/32", "m/0/5", "m/1/05", "m/1", "y/1/02-30", "y/1/04-31", "y/1/13-01", "y/1/00-10",
            "y/1/2-29", "y/1/02-29-01", "y/0/01-01", "d/1".repeat(100),
        )
        hostile.forEach { assertNull("\"$it\"", Repeat.decode(it)) }
    }

    @Test(expected = IllegalArgumentException::class)
    fun weeklyNeedsADay() {
        Weekly(1, emptySet())
    }

    @Test(expected = IllegalArgumentException::class)
    fun intervalIsCapped() {
        Daily(Repeat.MAX_INTERVAL + 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun yearlyDayMustExist() {
        Yearly(1, Month.APRIL, 31)
    }

    private val samples = listOf(
        Daily(),
        Daily(3),
        Daily(Repeat.MAX_INTERVAL),
        Weekdays,
        Weekly(1, setOf(MONDAY, WEDNESDAY)),
        Weekly(1, setOf(SATURDAY)),
        Weekly(1, setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY)),
        Weekly(3, setOf(SUNDAY, THURSDAY)),
        Monthly(1, 1),
        Monthly(1, 2),
        Monthly(1, 3),
        Monthly(1, 11),
        Monthly(2, 22),
        Monthly(1, 31),
        Yearly(1, Month.FEBRUARY, 29),
        Yearly(5, Month.DECEMBER, 3),
        Yearly(1, Month.MAY, 1),
    )

    @Test
    fun everyKindRoundTripsThroughItsStorageForm() {
        samples.forEach { assertEquals(it, Repeat.decode(it.encode())) }
    }

    @Test
    fun wordsReadBackAsTheSameRepeat() {
        val now = LocalDateTime.of(2026, 11, 18, 10, 30)
        samples.forEach { repeat ->
            val line = "Task ${repeat.words()}"
            val result = QuickAddParser.parse(QuickAddInput(line, now))
            assertEquals(line, repeat, result.repeat)
            assertEquals(line, "Task", result.title)
        }
    }

    @Test
    fun wordsAreShortAndPlain() {
        assertEquals("every day", Daily().words())
        assertEquals("every 3 days", Daily(3).words())
        assertEquals("every weekday", Weekdays.words())
        assertEquals("every mon wed", Weekly(1, setOf(WEDNESDAY, MONDAY)).words())
        assertEquals("every 2 weeks on tue", Weekly(2, setOf(TUESDAY)).words())
        assertEquals("every month on the 1st", Monthly(1, 1).words())
        assertEquals("every 2 months on the 22nd", Monthly(2, 22).words())
        assertEquals("every month on the 13th", Monthly(1, 13).words())
        assertEquals("every year on 29 feb", Yearly(1, Month.FEBRUARY, 29).words())
    }
}
