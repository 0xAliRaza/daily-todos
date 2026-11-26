package com.aliraza.dailytodos.ui.calendar

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.aliraza.dailytodos.R
import com.aliraza.dailytodos.ui.components.PillChoice
import com.aliraza.dailytodos.ui.tasks.RowContext
import com.aliraza.dailytodos.ui.tasks.TasksViewModel
import com.aliraza.dailytodos.ui.tasks.UpcomingContent
import com.aliraza.dailytodos.ui.tasks.UpcomingState
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Upcoming's views: the day-by-day list first, then the calendar's Day, 3 days, Week and Month. */
enum class UpcomingView(val mode: CalendarMode?) {
    LIST(null),
    DAY(CalendarMode.DAY),
    THREE_DAYS(CalendarMode.THREE_DAYS),
    WEEK(CalendarMode.WEEK),
    MONTH(CalendarMode.MONTH),
}

/**
 * The Upcoming tab: one pill over the list and the calendar's views. Switching carries the day along, so
 * the list's picked day opens in the calendar and back.
 */
@Composable
fun UpcomingTab(viewModel: TasksViewModel, ctx: RowContext, state: UpcomingTabState, padding: PaddingValues) {
    Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
        ViewPill(state, ctx.today)
        val below = PaddingValues(bottom = padding.calculateBottomPadding())
        if (state.view.mode == null) {
            UpcomingContent(viewModel, ctx, state.list, below)
        } else {
            CalendarContent(viewModel, ctx, state.calendar, below)
        }
    }
}

/** What the Upcoming tab shows: the [view], the list's state and the calendar's. */
class UpcomingTabState(
    val list: UpcomingState,
    val calendar: CalendarState,
    private val current: () -> UpcomingView,
    private val onView: (UpcomingView) -> Unit,
) {
    val view: UpcomingView get() = current()

    /** The day the add bar starts its line with: the list's picked day, or the calendar's. */
    val day: LocalDate get() = if (view.mode == null) list.selected else calendar.anchor

    /** Shows [next], carrying the day across; [today] bounds the list, which starts today. */
    fun show(next: UpcomingView, today: LocalDate) {
        val from = view
        when {
            from.mode == null && next.mode != null -> calendar.anchor = list.selected
            from.mode != null && next.mode == null -> carryToList(calendar.anchor, today)
        }
        next.mode?.let { calendar.mode = it }
        onView(next)
    }

    private fun carryToList(day: LocalDate, today: LocalDate) {
        if (day >= today) list.follow(day) else list.home()
    }
}

@Composable
private fun ViewPill(state: UpcomingTabState, today: LocalDate) {
    val scope = rememberCoroutineScope()
    PillChoice(
        options = UpcomingView.entries,
        selected = state.view,
        label = { stringResource(viewLabel(it)) },
        onPick = { next ->
            // Month again while folded opens the whole month.
            if (next == state.view && next == UpcomingView.MONTH) scope.launch { state.calendar.fold.unfold() }
            state.show(next, today)
        },
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        check = false,
    )
}

private fun viewLabel(view: UpcomingView): Int = when (view) {
    UpcomingView.LIST -> R.string.upcoming_view_list
    UpcomingView.DAY -> R.string.calendar_day
    UpcomingView.THREE_DAYS -> R.string.calendar_three_days
    UpcomingView.WEEK -> R.string.calendar_week
    UpcomingView.MONTH -> R.string.calendar_month
}
