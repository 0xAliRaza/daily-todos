package com.aliraza.dailytodos.ui

import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aliraza.dailytodos.ui.tasks.Placement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.Locale

/** A task added off the screen in front is announced with where it went; one that shows there is not. */
@RunWith(AndroidJUnit4::class)
class PlacementTest {
    private val today = LocalDate.of(2026, 11, 26)
    private val resources: Resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
    private val undated = Placement("Do nothing", null, "inbox", "Inbox")
    private val friday = Placement("Call bank", today.plusDays(1), "work", "Work")

    @Test
    fun anUndatedTaskTypedOnTodayIsAnnounced() {
        assertFalse(shows(Route.TODAY, undated, today, "inbox"))
        assertEquals("No date · Inbox", placeText(undated, today, resources, Locale.US))
    }

    @Test
    fun aTaskLandingOnTheScreenInFrontIsNotAnnounced() {
        assertTrue(shows(Route.TODAY, friday.copy(date = today), today, "inbox"))
        assertTrue(shows(Route.UPCOMING, friday, today, "inbox"))
        // Upcoming starts with today, so a task for today shows there too.
        assertTrue(shows(Route.UPCOMING, friday.copy(date = today), today, "inbox"))
        assertTrue(shows(Route.list("work"), friday, today, "inbox"))
        assertTrue(shows(Route.list("inbox"), undated, today, "inbox"))
        assertTrue(shows(Route.INBOX, undated, today, "inbox"))
    }

    @Test
    fun aTaskForLaterTypedOnTodayIsAnnouncedWithItsDay() {
        assertFalse(shows(Route.TODAY, friday, today, "inbox"))
        assertEquals("Tomorrow · Work", placeText(friday, today, resources, Locale.US))
    }

    @Test
    fun severalTasksRescheduledTogetherNameOnlyTheDay() {
        assertEquals("Tomorrow", placeText(Placement("", today.plusDays(1), "", ""), today, resources, Locale.US))
    }
}
