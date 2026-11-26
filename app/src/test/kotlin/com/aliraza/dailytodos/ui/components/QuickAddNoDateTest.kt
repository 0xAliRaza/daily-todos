package com.aliraza.dailytodos.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.core.parse.QuickAddInput
import com.aliraza.dailytodos.core.parse.QuickAddParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime

/** "No date" in the add bar's date sheet leaves the task undated; a picked day sets the chip. */
@RunWith(AndroidJUnit4::class)
class QuickAddNoDateTest {

    @get:Rule
    val compose = createComposeRule()

    private val now = LocalDateTime.of(2026, 11, 18, 9, 0)
    private val today = now.toLocalDate()

    private fun parse(text: String, excluded: Set<IntRange>) =
        QuickAddParser.parse(QuickAddInput(text, now, listNames = listOf("Inbox"), excluded = excluded))

    /** The bar as the app wires it. */
    @Composable
    private fun Bar(state: QuickAddState) {
        val parsed = remember(state.text, state.excluded) { parse(state.text, state.excluded.keys) }
        val all = remember(state.text) { parse(state.text, emptySet()) }
        QuickAddBar(
            state = state,
            parsed = parsed,
            due = due(parsed, all, state.excluded.keys),
            today = today,
            placeholder = "Add a task",
            options = AddOptions(listOf("Inbox"), "Inbox"),
            onSubmit = {},
        )
    }

    private fun typed(line: String): QuickAddState = QuickAddState().apply {
        show()
        edit(TextFieldValue(line, TextRange(line.length)))
    }

    /** Opens the date sheet from the Date chip, which shows the typed date once one is read. */
    private fun pickNoDate(state: QuickAddState, chip: String = "Date") {
        compose.setContent { Bar(state) }
        // Pressed as accessibility does: the test font draws labels a few pixels wide, so a tap at the
        // chip's middle would land on its ×.
        compose.onNodeWithText(chip).performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("Due date").assertExists()
        compose.onNodeWithText("No date").performClick()
        compose.waitForIdle()
    }

    @Test
    fun noDateRemovesATypedDate() {
        val state = typed("Call bank tomorrow 4pm p1")
        pickNoDate(state, chip = "Tomorrow, 4:00 PM")
        assertEquals("Call bank p1", state.text.trim())
        val parsed = parse(state.text, emptySet())
        assertNull(parsed.date)
        assertNull(parsed.time)
        assertFalse(state.picking)
    }

    @Test
    fun noDateEmptiesTheScreensPresetDate() {
        val state = QuickAddState().apply { show(AddPicks(date = today)) }
        pickNoDate(state, chip = "Today")
        assertNull(state.picks.date)
    }

    @Test
    fun pickingADaySetsTheChipAndLeavesTheLineAlone() {
        val state = typed("Call bank")
        compose.setContent { Bar(state) }
        compose.onNodeWithText("Date").performClick()
        compose.onNodeWithText("Today").performClick()
        compose.waitForIdle()
        assertEquals("Call bank", state.text)
        assertEquals(LocalDate.of(2026, 11, 18), state.picks.date)
    }
}
