package com.aliraza.dailytodos.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.ui.components.AddPicks
import com.aliraza.dailytodos.ui.components.QuickAddBack
import com.aliraza.dailytodos.ui.components.QuickAddState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Back with the add bar open closes the bar only: the page stays, the app stays, the draft stays. */
@RunWith(AndroidJUnit4::class)
class QuickAddBackTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val settings = listOf(Route.TODAY, Route.SETTINGS)
    private lateinit var nav: Navigation
    private val state = QuickAddState()

    private fun show(stack: List<String>) {
        compose.setContent {
            nav = remember { Navigation(stack) }
            // As in the app: the page's back handling first, the add bar's after it.
            rememberPageTransition(nav, backEnabled = true)
            QuickAddBack(state)
        }
        compose.runOnIdle {
            state.show(AddPicks(date = LocalDate.of(2026, 11, 26)))
            state.put("Call bank", emptyList())
        }
        compose.waitForIdle()
    }

    private fun back() = compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun backOnATabClosesTheBarAndNotTheApp() {
        show(listOf(Route.TODAY))
        back()
        compose.runOnIdle {
            assertFalse(state.open)
            assertFalse(compose.activity.isFinishing)
            assertTrue(state.text.contains("Call bank"))
        }
    }

    @Test
    fun backOnAPushedPageClosesTheBarAndKeepsThePage() {
        show(settings)
        back()
        compose.runOnIdle {
            assertFalse(state.open)
            assertEquals(settings, nav.stack)
        }
        back()
        compose.runOnIdle { assertEquals(listOf(Route.TODAY), nav.stack) }
    }
}
