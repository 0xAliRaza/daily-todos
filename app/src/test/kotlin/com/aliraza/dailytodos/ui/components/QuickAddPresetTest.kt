package com.aliraza.dailytodos.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.core.model.Priority
import com.aliraza.dailytodos.core.model.Repeat
import com.aliraza.dailytodos.core.parse.QuickAddInput
import com.aliraza.dailytodos.core.parse.QuickAddParser
import com.aliraza.dailytodos.core.parse.SpanKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

private val NOW: LocalDateTime = LocalDateTime.of(2026, 11, 18, 9, 0)
private val TODAY: LocalDate = NOW.toLocalDate()

private fun parse(text: String, excluded: Set<IntRange> = emptySet()) =
    QuickAddParser.parse(QuickAddInput(text, NOW, listNames = listOf("Inbox", "Groceries"), excluded = excluded))

private fun QuickAddState.typed(line: String) = apply { edit(TextFieldValue(line, TextRange(line.length))) }

private fun QuickAddState.task() = read(excluded.keys, ::parse).withPicks(picks, TODAY)

/**
 * The add bar starts where it was opened: the screen's day and list sit on the chips, never in the line,
 * and a word typed in the line wins over them.
 */
class QuickAddPresetTest {
    @Test
    fun aScreensDayAndListFillTheChipsAndTheLineStartsEmpty() {
        val state = QuickAddState().apply { show(AddPicks(date = TODAY, listName = "Groceries")) }
        assertEquals("", state.text)
        val task = state.typed("Milk").task()
        assertEquals("Milk", task.title)
        assertEquals(TODAY, task.date)
        assertEquals("Groceries", task.listName)
    }

    @Test
    fun aTypedWordWinsOverTheChip() {
        val state = QuickAddState().apply { show(AddPicks(date = TODAY, listName = "Groceries")) }
        val task = state.typed("Call bank tomorrow 4pm p1 #inbox").task()
        assertEquals(TODAY.plusDays(1), task.date)
        assertEquals(LocalTime.of(16, 0), task.time)
        assertEquals(Priority.P1, task.priority)
        assertEquals("Inbox", task.listName)
    }

    @Test
    fun aPickSetsTheChipAndTakesTheSameKindOfTypedWordsOut() {
        val state = QuickAddState().apply { show() }.typed("Call bank p1")
        val p1 = parse(state.text).spans.filter { it.kind == SpanKind.PRIORITY }.map { it.range }
        state.pick(state.picks.copy(priority = Priority.P3), p1)
        assertEquals("Call bank", state.text.trim())
        assertEquals(Priority.P3, state.task().priority)
    }

    @Test
    fun aLengthPickedInTheDateSheetReplacesTheTypedOne() {
        val state = QuickAddState().apply { show() }.typed("Write report for 2h")
        assertEquals(Duration.ofHours(2), state.task().duration)
        val typed = parse(state.text).spans.filter { it.kind == SpanKind.DURATION }.map { it.range }
        state.pick(state.picks.copy(duration = Duration.ofMinutes(45)), typed)
        assertEquals("Write report", state.text.trim())
        assertEquals(Duration.ofMinutes(45), state.task().duration)
    }

    @Test
    fun clearingALengthAloneLeavesNoPlan() {
        val state = QuickAddState().apply { show() }.typed("Read for 20 min")
        state.noDuration(parse(state.text).spans.filter { it.kind == SpanKind.DURATION }.map { it.range })
        assertEquals("Read", state.text.trim())
        assertEquals(null, state.task().duration)
    }

    @Test
    fun aRepeatPickedWithNoDateStartsOnItsFirstDay() {
        val state = QuickAddState().apply { show() }.typed("Gym")
        state.pick(state.picks.copy(repeat = Repeat.Weekly(1, setOf(DayOfWeek.FRIDAY))))
        assertEquals(LocalDate.of(2026, 11, 20), state.task().date)
    }

    @Test
    fun theNextLineStartsAgainFromTheScreensPresets() {
        val state = QuickAddState().apply { show(AddPicks(date = TODAY)) }
        state.typed("Call bank")
        state.noDate(emptyList())
        assertNull(state.task().date)
        state.clear()
        assertEquals("", state.text)
        assertEquals(TODAY, state.picks.date)
    }

    @Test
    fun reopeningKeepsADraftAndItsPicksButRefreshesAnEmptyLine() {
        val state = QuickAddState().apply { show(AddPicks(date = TODAY)) }
        state.show(AddPicks(listName = "Groceries"))
        assertEquals(AddPicks(listName = "Groceries"), state.picks)
        state.typed("Milk")
        state.show(AddPicks(date = TODAY))
        assertEquals("Milk", state.text)
        assertEquals(AddPicks(listName = "Groceries"), state.picks)
    }
}

/** The bar as the app wires it, opened on a screen with presets. */
@RunWith(AndroidJUnit4::class)
class QuickAddPresetBarTest {

    @get:Rule
    val compose = createComposeRule()

    @Composable
    private fun Bar(state: QuickAddState) {
        val parsed = remember(state.text, state.excluded) { parse(state.text, state.excluded.keys) }
        QuickAddBar(
            state = state,
            parsed = parsed,
            due = due(parsed, parse(state.text), state.excluded.keys),
            today = TODAY,
            placeholder = "Add a task",
            options = AddOptions(listOf("Inbox", "Groceries"), parsed.listName ?: state.picks.listName ?: "Inbox"),
            onSubmit = {},
        )
    }

    @Test
    fun todaysBarShowsTodayOnTheDateChipWithAnEmptyLine() {
        compose.setContent { Bar(QuickAddState().apply { show(AddPicks(date = TODAY)) }) }
        compose.onNode(hasSetTextAction()).assertTextEquals("")
        compose.onNodeWithText("Today").assertExists()
        compose.onNodeWithContentDescription("Add task").assertDoesNotExist()
    }

    @Test
    fun aListScreensBarShowsItsListAndTypingAddsATitle() {
        val state = QuickAddState().apply { show(AddPicks(listName = "Groceries")) }
        compose.setContent { Bar(state) }
        compose.onNodeWithText("Groceries").assertExists()
        compose.onNode(hasSetTextAction()).performTextInput("Milk")
        compose.waitForIdle()
        assertEquals("Milk", state.text)
        compose.onNodeWithContentDescription("Add task").assertExists()
    }
}
