package com.aliraza.dailytodos.ui.components

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A note that goes somewhere (View) acts on a tap anywhere; one that changes data (Undo) only on its button. */
@RunWith(AndroidJUnit4::class)
class NoticeTapTest {
    @get:Rule
    val compose = createComposeRule()

    private val host = SnackbarHostState()
    private val scope = CoroutineScope(Dispatchers.Main)
    private var result: SnackbarResult? = null

    @After
    fun tearDown() = scope.cancel()

    private fun show(notice: Notice) {
        compose.setContent { SnackbarHost(host) { SwipeableNotice(it) } }
        scope.launch { result = host.showSnackbar(notice) }
        compose.waitUntil { compose.onAllNodesExist(notice.message) }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesExist(text: String) =
        runCatching { onNodeWithText(text).assertExists() }.isSuccess

    @Test
    fun tappingAViewNoteGoesThere() {
        show(Notice("“Call bank” added", "Tomorrow · Inbox", actionLabel = "View", tapActs = true))
        compose.onNodeWithText("“Call bank” added").performClick()
        compose.waitForIdle()
        assertEquals(SnackbarResult.ActionPerformed, result)
    }

    @Test
    fun tappingAnUndoNoteDoesNotUndo() {
        show(Notice("“Call bank” completed", actionLabel = "Undo"))
        compose.onNodeWithText("“Call bank” completed").performClick()
        compose.waitForIdle()
        assertNull(result)
    }
}
