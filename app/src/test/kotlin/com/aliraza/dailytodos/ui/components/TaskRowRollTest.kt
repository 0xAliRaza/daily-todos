package com.aliraza.dailytodos.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.core.model.Repeat
import com.aliraza.dailytodos.core.model.Task
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

/**
 * Ticking a repeating task moves the same task to its next day instead of closing it, so its row stays
 * on screen with the same id. The row must come back unticked and tickable for that next day.
 */
@RunWith(AndroidJUnit4::class)
class TaskRowRollTest {

    @get:Rule
    val compose = createComposeRule()

    private val monday = LocalDate.of(2026, 11, 30)

    @Test
    fun aRolledRepeatingTaskCanBeTickedAgain() {
        var task by mutableStateOf(
            Task(
                id = "gym",
                listId = "l",
                title = "Gym",
                dueDate = monday,
                repeat = Repeat.Weekly(1, setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)),
                createdAt = Instant.EPOCH,
                updatedAt = Instant.EPOCH,
            ),
        )
        var toggles = 0
        compose.setContent {
            TaskRow(
                task = task,
                today = LocalDate.of(2026, 11, 26),
                meta = RowMeta(),
                selected = false,
                onToggle = {
                    toggles++
                    // The roll: same task, next day, still open.
                    task = task.copy(dueDate = task.dueDate?.plusDays(2))
                },
                onClick = {},
                onLongClick = {},
            )
        }
        compose.onNodeWithContentDescription("Complete").performClick()
        compose.mainClock.advanceTimeBy(TICK_WAIT_MS)
        compose.waitForIdle()
        assertEquals(1, toggles)

        compose.onNodeWithContentDescription("Complete").performClick()
        compose.mainClock.advanceTimeBy(TICK_WAIT_MS)
        compose.waitForIdle()
        assertEquals(2, toggles)
    }

    private companion object {
        /** Longer than the ring's flash before the tick is written. */
        const val TICK_WAIT_MS = 2_000L
    }
}
