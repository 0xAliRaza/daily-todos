package com.aliraza.dailytodos.ui.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.aliraza.dailytodos.core.parse.ParseResult
import com.aliraza.dailytodos.core.parse.Span
import com.aliraza.dailytodos.core.parse.SpanKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class QuickAddStateTest {

    private val line = "Call bank tomorrow"
    private val tomorrow = 10..17

    private fun typed(): QuickAddState = QuickAddState().apply { edit(TextFieldValue(line, TextRange(line.length))) }

    @Test
    fun tappingInsideARecognisedWordUnrecognisesIt() {
        val state = typed()
        state.edit(TextFieldValue(line, TextRange(13)), listOf(tomorrow))
        assertEquals(mapOf(tomorrow to "tomorrow"), state.excluded)
    }

    @Test
    fun typingNeverUnrecognises() {
        val state = QuickAddState()
        line.indices.forEach { end ->
            state.edit(TextFieldValue(line.take(end + 1), TextRange(end + 1)), listOf(tomorrow))
        }
        assertTrue(state.excluded.isEmpty())
    }

    @Test
    fun placingTheCursorAtAWordsEdgeKeepsIt() {
        val state = typed()
        state.edit(TextFieldValue(line, TextRange(tomorrow.first)), listOf(tomorrow))
        state.edit(TextFieldValue(line, TextRange(tomorrow.last + 1)), listOf(tomorrow))
        assertTrue(state.excluded.isEmpty())
    }

    @Test
    fun selectingARangeKeepsIt() {
        val state = typed()
        state.edit(TextFieldValue(line, TextRange(11, 15)), listOf(tomorrow))
        assertTrue(state.excluded.isEmpty())
    }

    @Test
    fun tappingAnUnrecognisedWordBringsItBack() {
        val state = typed()
        state.edit(TextFieldValue(line, TextRange(13)), listOf(tomorrow))
        assertEquals(TextRange(tomorrow.last + 1), state.value.selection)
        state.edit(TextFieldValue(line, TextRange(13)), emptyList())
        assertTrue(state.excluded.isEmpty())
    }

    @Test
    fun aDateAndItsTimeSwitchTogether() {
        val text = "Call bank tuesday 4pm"
        val day = 10..16
        val time = 18..20
        val state = QuickAddState().apply { edit(TextFieldValue(text, TextRange(text.length))) }
        state.edit(TextFieldValue(text, TextRange(19)), listOf(day, time), tied = listOf(day, time))
        assertEquals(setOf(day, time), state.excluded.keys)
        state.edit(TextFieldValue(text, TextRange(13)), emptyList(), tied = listOf(day, time))
        assertTrue(state.excluded.isEmpty())
    }

    @Test
    fun theBarClosesWhenItLosesTheKeyboardButNotBeforeItHadIt() {
        val state = QuickAddState()
        state.show()
        state.focusChanged(false)
        assertTrue(state.open)
        state.focusChanged(true)
        state.edit(TextFieldValue("Milk", TextRange(4)))
        state.focusChanged(false)
        assertFalse(state.open)
        assertEquals("Milk", state.text)
    }

    @Test
    fun anExclusionLapsesWhenItsWordIsEdited() {
        val state = typed()
        state.exclude(tomorrow)
        state.edit(TextFieldValue("Call bank tomorrw", TextRange(17)))
        assertTrue(state.excluded.isEmpty())
    }
}

class DuePillTest {

    private val friday = LocalDate.of(2026, 11, 20)
    private val word = 10..15
    private val read = ParseResult("Call bank", date = friday, spans = listOf(Span(SpanKind.DATE, word)))
    private val plain = ParseResult("Call bank friday")

    @Test
    fun aTypedDateIsShownOn() {
        assertEquals(Due(friday, null, on = true, words = listOf(word)), due(read, read, emptySet()))
    }

    @Test
    fun aTypedDateSwitchedOffStaysShownGreyed() {
        val excluded = setOf(word)
        assertEquals(listOf(word), switchedOffWhen(read, excluded))
        assertEquals(Due(friday, null, on = false, words = listOf(word)), due(plain, read, excluded))
    }

    @Test
    fun noTypedDateMeansNoDueDate() {
        assertNull(due(plain, plain, emptySet()))
    }

    @Test
    fun aPickReplacesWhatTheLineSaidAndLeavesTheCursorReadyToType() {
        val state = QuickAddState()
        state.edit(TextFieldValue("Call bank p2 tomorrow"))
        state.put("p1", replacing = listOf(10..11))
        assertEquals("Call bank tomorrow p1 ", state.text)
        assertEquals(TextRange(state.text.length), state.value.selection)

        state.clear()
        state.put("#groceries", replacing = emptyList())
        assertEquals("#groceries ", state.text)
    }

    @Test
    fun aPickerTakingTheKeyboardDoesNotCloseTheBar() {
        val state = QuickAddState()
        state.show()
        state.focusChanged(true)
        state.picking = true
        state.focusChanged(false)
        assertTrue(state.open)
        state.picking = false
        state.focusChanged(true)
        state.focusChanged(false)
        assertFalse(state.open)
    }

    @Test
    fun pickingByHandKeepsAWordSwitchedOffAfterItMoves() {
        val text = "Call bank p2 about friday"
        val state = QuickAddState().apply { edit(TextFieldValue(text, TextRange(text.length))) }
        state.exclude(19..24)
        state.put("p1", replacing = listOf(10..11))
        assertEquals("Call bank about friday p1 ", state.text)
        assertEquals(mapOf(16..21 to "friday"), state.excluded)
    }

    @Test
    fun pickingNoPriorityLeavesOneTrailingSpace() {
        val state = QuickAddState().apply { edit(TextFieldValue("Call  p2", TextRange(8))) }
        state.put("", replacing = listOf(6..7))
        assertEquals("Call ", state.text)
    }

    @Test
    fun squeezeTellsWhereEveryKeptCharacterLanded() {
        val (line, moved) = squeeze(" ab  cd", drop = listOf(1..1))
        assertEquals("b cd", line)
        assertEquals(listOf(-1, -1, 0, -1, -1, 2, 3), moved.toList())
    }

    @Test
    fun clearingTheBarEndsAPick() {
        val state = QuickAddState().apply { picking = true }
        state.clear()
        assertFalse(state.picking)
    }
}
