package com.aliraza.dailytodos.ui.components

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.core.model.Repeat
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month

/** A repeat reads the same on its row, in the sheet and on the add bar's chip. */
@RunWith(AndroidJUnit4::class)
class RepeatLabelTest {

    @get:Rule
    val compose = createComposeRule()

    private fun assertReads(repeat: Repeat, text: String) {
        compose.setContent { Text(repeatLabel(repeat)) }
        compose.onNodeWithText(text).assertExists()
    }

    @Test
    fun everyKindReadsInWords() {
        assertReads(Repeat.Daily(1), "Every day")
    }

    @Test
    fun severalDaysCountThem() = assertReads(Repeat.Daily(3), "Every 3 days")

    @Test
    fun weekdays() = assertReads(Repeat.Weekdays, "Every weekday")

    @Test
    fun weeklyNamesItsDaysInWeekOrder() =
        assertReads(Repeat.Weekly(1, setOf(DayOfWeek.WEDNESDAY, DayOfWeek.MONDAY)), "Every Mon, Wed")

    @Test
    fun everyOtherWeek() = assertReads(Repeat.Weekly(2, setOf(DayOfWeek.FRIDAY)), "Every 2 weeks · Fri")

    @Test
    fun monthly() = assertReads(Repeat.Monthly(1, 5), "Every month on day 5")

    @Test
    fun yearly() = assertReads(Repeat.Yearly(1, Month.FEBRUARY, 29), "Every year on 29 Feb")

    @Test
    fun presetsAnchorOnTheDay() {
        val friday = LocalDate.of(2026, 11, 27)
        assertEquals(
            listOf(
                Repeat.Daily(1),
                Repeat.Weekdays,
                Repeat.Weekly(1, setOf(DayOfWeek.FRIDAY)),
                Repeat.Monthly(1, 27),
                Repeat.Yearly(1, Month.NOVEMBER, 27),
            ),
            repeatPresets(friday),
        )
    }
}
