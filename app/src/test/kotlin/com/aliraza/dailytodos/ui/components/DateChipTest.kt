package com.aliraza.dailytodos.ui.components

import android.content.Context
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.core.model.ClockFormat
import com.aliraza.dailytodos.core.parse.QuickAddInput
import com.aliraza.dailytodos.core.parse.QuickAddParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime
import java.util.Locale

/** The add bar's Date chip shows the date and time the task will get, so a misread is one tap away. */
@RunWith(AndroidJUnit4::class)
class DateChipTest {

    @get:Rule
    val compose = createComposeRule()

    // Saturday 21 November 2026.
    private val now = LocalDateTime.of(2026, 11, 21, 9, 0)
    private val today = now.toLocalDate()

    private fun parse(text: String, excluded: Set<IntRange> = emptySet()) =
        QuickAddParser.parse(QuickAddInput(text, now, listNames = listOf("Inbox", "Work"), excluded = excluded))

    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    private fun dueOf(text: String, excluded: Set<IntRange> = emptySet()): Due? =
        due(parse(text, excluded), parse(text), excluded)

    private fun label(text: String, excluded: Set<IntRange> = emptySet(), clock: ClockFormat = ClockFormat.H12) =
        parse(text, excluded).let { dateChipLabel(it.date, it.time, today, clock, resources, Locale.US, it.duration) }

    @Test
    fun aTypedDateAndTimeShowAsTheyWereRead() {
        assertEquals("Friday, 8:00 PM", label("Book flights friday 8pm p2 #work"))
    }

    @Test
    fun aTypedDateAloneShowsTheDay() {
        assertEquals("Friday", label("Book flights friday"))
    }

    @Test
    fun todayAndTomorrowAreNamed() {
        assertEquals("Today", label("Book flights today"))
        assertEquals("Tomorrow, 4:00 PM", label("Book flights tomorrow 4pm"))
        assertEquals("Mon, 28 Dec", label("Book flights 28 dec"))
    }

    @Test
    fun theClockFormatIsFollowed() {
        assertEquals("Friday, 20:00", label("Book flights friday 8pm", clock = ClockFormat.H24))
    }

    @Test
    fun aPlannedLengthFollowsTheDay() {
        assertEquals("Tomorrow, 4:00 PM · 1 h 30 min", label("Write report tomorrow 4pm for 1h30"))
        assertEquals("Friday · 2 h", label("Write report friday for 2 hours"))
    }

    @Test
    fun aLengthAloneStillShowsOnTheChip() {
        assertEquals("20 min", label("Read for 20 min"))
    }

    @Test
    fun noTypedDateLeavesTheChipEmpty() {
        assertNull(label("Book flights"))
    }

    @Test
    fun aDateSwitchedOffLeavesTheChipEmpty() {
        val line = "Book flights friday"
        val friday = line.indexOf("friday").let { it until it + "friday".length }
        assertNull(label(line, setOf(friday)))
    }

    @Test
    fun theBarShowsTheReadDateOnItsChip() {
        val line = "Book flights friday 8pm"
        val state = QuickAddState().apply {
            show()
            edit(TextFieldValue(line, TextRange(line.length)))
        }
        compose.setContent {
            QuickAddBar(
                state = state,
                parsed = parse(state.text),
                due = dueOf(state.text),
                today = today,
                placeholder = "Add a task",
                options = AddOptions(listOf("Inbox"), "Inbox"),
                onSubmit = {},
            )
        }
        compose.onNodeWithText("Friday, 8:00 PM").assertExists()
    }
}
