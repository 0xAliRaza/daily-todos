package com.aliraza.dailytodos.ui

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class NavigationTest {

    private fun fresh() = Navigation(listOf(Route.TODAY))

    @Test
    fun fourTabsWithCalendarInsideUpcoming() {
        assertEquals(listOf(Route.INBOX, Route.TODAY, Route.UPCOMING, Route.LISTS), Route.tabs)
    }

    @Test
    fun aTabStartsAFreshStack() {
        val nav = fresh()
        nav.open(Route.SETTINGS)
        nav.tab(Route.LISTS)
        assertEquals(listOf(Route.LISTS), nav.stack)
        assertFalse(nav.canGoBack)
    }

    @Test
    fun backLeavesTheTopPage() {
        val nav = fresh()
        nav.open(Route.SETTINGS)
        nav.open(Route.HEALTH)
        nav.back()
        assertEquals(Route.SETTINGS, nav.route)
    }

    @Test
    fun routesNameTheirList() {
        assertEquals("l1", Route.list("l1").listShown("default"))
        assertNull(Route.SETTINGS.listShown("default"))
    }

    @Test
    fun theInboxTabShowsTheDefaultListWhateverItsId() {
        assertEquals("restored-7", Route.INBOX.listShown("restored-7"))
        assertNull(Route.INBOX.listShown(null))
        assertNull(Route.TODAY.listShown("restored-7"))
    }

    @Test
    fun rotatingKeepsTheStack() {
        val nav = fresh()
        nav.tab(Route.UPCOMING)
        nav.open(Route.SEARCH)
        val saved = with(Navigation.Saver) { SaverScope { true }.save(nav) }
        val restored = Navigation.Saver.restore(saved!!)!!
        assertEquals(nav.stack, restored.stack)
    }

    @Test
    fun aNewRootFadesAsATabSwitch() {
        assertEquals(TransitionKind.TAB, transitionKind(listOf(Route.TODAY), listOf(Route.LISTS)))
        assertEquals(TransitionKind.TAB, transitionKind(listOf(Route.TODAY, Route.SETTINGS), listOf(Route.UPCOMING)))
    }

    @Test
    fun openingAPageIsAPushAndLeavingItAPop() {
        val lists = listOf(Route.LISTS)
        val list = lists + Route.list("l1")
        assertEquals(TransitionKind.PUSH, transitionKind(lists, list))
        assertEquals(TransitionKind.POP, transitionKind(list, lists))
        // The same tab tapped again from deep inside it goes back to its root.
        assertEquals(TransitionKind.POP, transitionKind(list + Route.SETTINGS, lists))
    }
}
