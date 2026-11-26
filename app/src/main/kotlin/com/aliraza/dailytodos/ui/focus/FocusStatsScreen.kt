package com.aliraza.dailytodos.ui.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aliraza.dailytodos.R
import com.aliraza.dailytodos.core.focus.FocusBar
import com.aliraza.dailytodos.core.focus.FocusRange
import com.aliraza.dailytodos.core.focus.FocusShare
import com.aliraza.dailytodos.core.focus.FocusStats
import com.aliraza.dailytodos.core.focus.FunComparison
import com.aliraza.dailytodos.core.focus.FunFact
import com.aliraza.dailytodos.core.focus.FunFacts
import com.aliraza.dailytodos.ui.components.AppIcons
import com.aliraza.dailytodos.ui.components.EmptyState
import com.aliraza.dailytodos.ui.components.LocalWeekStart
import com.aliraza.dailytodos.ui.components.PillChoice
import com.aliraza.dailytodos.ui.components.rowDivider
import com.aliraza.dailytodos.ui.components.weekdayShort
import com.aliraza.dailytodos.ui.settings.GUTTER
import com.aliraza.dailytodos.ui.settings.GroupLabel
import com.aliraza.dailytodos.ui.theme.barTitle
import com.aliraza.dailytodos.ui.theme.body
import com.aliraza.dailytodos.ui.theme.groupLabel
import com.aliraza.dailytodos.ui.theme.meta
import com.aliraza.dailytodos.ui.theme.statHeadline
import com.aliraza.dailytodos.ui.theme.tab
import com.aliraza.dailytodos.ui.theme.tokens
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.format.TextStyle
import kotlin.math.roundToInt

/**
 * Focus time, plainly counted and with no cards. A range at the top (7 days, 30 days, all time) sets
 * the headline total, the sessions, the bars, where the time went by task and by list, and the comparison
 * in small type; today and this week stay as they are.
 */
@Composable
fun FocusStatsScreen(viewModel: FocusViewModel, padding: PaddingValues) {
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    if (!stats.hasHistory) {
        EmptyState(
            stringResource(R.string.stats_empty_title),
            stringResource(R.string.stats_empty_body),
            padding,
            icon = AppIcons.Timer,
        )
        return
    }
    Column(Modifier.fillMaxSize().padding(padding)) {
        PillChoice(
            FocusRange.entries,
            stats.range,
            { stringResource(rangeChoice(it)) },
            viewModel::pickStatsRange,
            Modifier.padding(start = GUTTER, end = GUTTER, top = 12.dp, bottom = 4.dp),
        )
        if (stats.sessions == 0) {
            EmptyState(
                stringResource(emptyRangeTitle(stats.range)),
                stringResource(R.string.stats_empty_range_body),
                PaddingValues(),
                Modifier.weight(1f),
                icon = AppIcons.Timer,
            )
        } else {
            Details(stats, viewModel.today(), Modifier.weight(1f))
        }
    }
}

@Composable
private fun Details(stats: FocusStats, today: LocalDate, modifier: Modifier) {
    val comparison = remember(stats.focused, today) { FunFacts.pick(stats.focused, today) }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Headline(stats)
        Trio(stats)
        Chart(stats)
        GroupLabel(R.string.stats_where_it_went)
        stats.tasks.forEach { ShareRow(it) }
        // One list would only repeat the total.
        if (stats.lists.size > 1) {
            GroupLabel(R.string.stats_by_list)
            stats.lists.forEach { ShareRow(it) }
        }
        comparison?.let { Comparison(it) }
    }
}

private fun rangeChoice(range: FocusRange): Int = when (range) {
    FocusRange.LAST_7_DAYS -> R.string.stats_range_7
    FocusRange.LAST_30_DAYS -> R.string.stats_range_30
    FocusRange.ALL_TIME -> R.string.stats_all_time_label
}

private fun rangeTitle(range: FocusRange): Int = when (range) {
    FocusRange.LAST_7_DAYS -> R.string.stats_last_days
    FocusRange.LAST_30_DAYS -> R.string.stats_last_30_days
    FocusRange.ALL_TIME -> R.string.stats_all_time_label
}

/** All time can't be empty once anything was recorded; it falls back to the 30 days' wording. */
private fun emptyRangeTitle(range: FocusRange): Int = when (range) {
    FocusRange.LAST_7_DAYS -> R.string.stats_empty_range_7
    FocusRange.LAST_30_DAYS, FocusRange.ALL_TIME -> R.string.stats_empty_range_30
}

@Composable
private fun Headline(stats: FocusStats) {
    Column(Modifier.fillMaxWidth().padding(start = GUTTER, end = GUTTER, top = 14.dp)) {
        Text(
            stringResource(rangeTitle(stats.range)).uppercase(LocalConfiguration.current.locales[0]),
            style = MaterialTheme.typography.groupLabel,
            color = MaterialTheme.tokens.ink2,
        )
        Text(
            focusDuration(stats.focused),
            style = MaterialTheme.typography.statHeadline,
            color = MaterialTheme.tokens.ink,
        )
    }
}

/** Today, this week and the range's sessions, side by side over a hairline. */
@Composable
private fun Trio(stats: FocusStats) {
    Row(
        Modifier.fillMaxWidth().rowDivider(MaterialTheme.tokens.hairline, 0.dp)
            .padding(start = GUTTER, end = GUTTER, top = 12.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Figure(focusDuration(stats.today), stringResource(R.string.stats_today))
        Figure(focusDuration(stats.thisWeek), stringResource(R.string.stats_week))
        Figure(stats.sessions.toString(), stringResource(R.string.stats_sessions))
    }
}

@Composable
private fun RowScope.Figure(value: String, label: String) {
    Column(Modifier.weight(1f)) {
        Text(value, style = MaterialTheme.typography.barTitle, color = MaterialTheme.tokens.ink, maxLines = 1)
        Text(label, style = MaterialTheme.typography.meta, color = MaterialTheme.tokens.ink2)
    }
}

private val CHART_HEIGHT = 150.dp
private val BAR_MAX = 92.dp
private val BAR_STUB = 2.dp
private val BAR_WIDEST = 40.dp

/** About this many month labels under the all-time bars, counted back from this month. */
private const val MONTH_LABELS = 6

/** How the bars look for how many there are: a week reads each value, thirty days need thin bars. */
private class BarLook(val gap: Dp, val radius: Dp, val values: Boolean) {
    companion object {
        private const val FEW = 7
        private const val SOME = 12

        fun of(count: Int): BarLook = when {
            count <= FEW -> BarLook(10.dp, 6.dp, values = true)
            count <= SOME -> BarLook(6.dp, 4.dp, values = false)
            else -> BarLook(3.dp, 2.dp, values = false)
        }
    }
}

/**
 * The range's bars, oldest first, today's or this month's in the accent. The busiest bar sets the height
 * and an empty one shows a stub. A week shows each value and weekday; thirty days label the week starts;
 * all time labels about [MONTH_LABELS] months.
 */
@Composable
private fun Chart(stats: FocusStats) {
    val tokens = MaterialTheme.tokens
    val bars = stats.bars
    val most = bars.maxOf { it.focused.toMillis() }.coerceAtLeast(1)
    val look = BarLook.of(bars.size)
    val weekStart = LocalWeekStart.current
    val summary = stringResource(rangeTitle(stats.range))
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = summary }) {
        Row(
            Modifier.fillMaxWidth().height(CHART_HEIGHT).rowDivider(tokens.hairline, 0.dp)
                .padding(start = GUTTER, end = GUTTER, top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(look.gap),
            verticalAlignment = Alignment.Bottom,
        ) {
            bars.forEach { bar -> Bar(bar, share = bar.focused.toMillis().toFloat() / most, look) }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = GUTTER, end = GUTTER, top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(look.gap),
        ) {
            bars.forEachIndexed { i, bar ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                    barLabel(stats.range, bars, i, weekStart)?.let { label ->
                        Text(
                            label,
                            style = MaterialTheme.typography.tab,
                            color = if (bar.current) tokens.ink else tokens.ink2,
                            maxLines = 1,
                            softWrap = false,
                            // A thin bar's label may run wider than the bar; its neighbours have none.
                            modifier = Modifier.wrapContentWidth(unbounded = true),
                        )
                    }
                }
            }
        }
    }
}

/** A bar's label, or null where it stays blank so thirty and more bars stay legible. */
@Composable
private fun barLabel(range: FocusRange, bars: List<FocusBar>, index: Int, weekStart: DayOfWeek): String? {
    val start = bars[index].start
    return when (range) {
        FocusRange.LAST_7_DAYS -> weekdayShort(start)

        FocusRange.LAST_30_DAYS -> start.dayOfMonth.toString().takeIf { start.dayOfWeek == weekStart }

        FocusRange.ALL_TIME -> {
            val step = (bars.size + MONTH_LABELS - 1) / MONTH_LABELS
            start.month.getDisplayName(TextStyle.SHORT, LocalConfiguration.current.locales[0])
                .takeIf { (bars.lastIndex - index) % step == 0 }
        }
    }
}

@Composable
private fun RowScope.Bar(bar: FocusBar, share: Float, look: BarLook) {
    val tokens = MaterialTheme.tokens
    Column(
        Modifier.weight(1f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (look.values) {
            Text(
                barValue(bar.focused),
                style = MaterialTheme.typography.groupLabel.copy(letterSpacing = 0.sp),
                color = if (bar.current) tokens.ink else tokens.ink2,
                maxLines = 1,
                softWrap = false,
            )
        }
        val height = if (bar.focused.isZero) BAR_STUB else (BAR_MAX * share).coerceAtLeast(BAR_STUB)
        Box(
            Modifier.widthIn(max = BAR_WIDEST).fillMaxWidth().height(height)
                .clip(RoundedCornerShape(topStart = look.radius, topEnd = look.radius))
                .background(if (bar.current) tokens.accent else tokens.ink3),
        )
    }
}

/** A bar's short label: "0", "40m", "2h" or "1h 20m". */
@Composable
private fun barValue(focused: Duration): String {
    val minutes = focused.toMinutes()
    val hours = (minutes / MINUTES_PER_HOUR).toInt()
    val rest = (minutes % MINUTES_PER_HOUR).toInt()
    return when {
        minutes == 0L -> "0"
        hours == 0 -> stringResource(R.string.stats_bar_minutes, rest)
        rest == 0 -> stringResource(R.string.stats_bar_hours, hours)
        else -> stringResource(R.string.stats_bar_hours_minutes, hours, rest)
    }
}

private const val MINUTES_PER_HOUR = 60L
private const val PERCENT = 100

private val SHARE_BAR = 4.dp

/**
 * A task or a list: its name and time, then a thin bar of its share of the range in neutral greys (the
 * accent is kept for chrome) with its sessions and percentage beside it.
 */
@Composable
private fun ShareRow(row: FocusShare) {
    val tokens = MaterialTheme.tokens
    Column(
        Modifier.fillMaxWidth().rowDivider(tokens.hairline, GUTTER).semantics(mergeDescendants = true) {}
            .padding(horizontal = GUTTER, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.name ?: stringResource(R.string.stats_deleted),
                style = MaterialTheme.typography.body,
                color = if (row.name == null) tokens.ink2 else tokens.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
            )
            Text(
                focusDuration(row.focused),
                style = MaterialTheme.typography.body.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = tokens.ink,
            )
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(SHARE_BAR).clip(RoundedCornerShape(SHARE_BAR / 2)).background(tokens.fill)) {
                Box(
                    Modifier.fillMaxWidth(row.share.coerceIn(0f, 1f)).fillMaxHeight()
                        .clip(RoundedCornerShape(SHARE_BAR / 2)).background(tokens.ink3),
                )
            }
            Text(
                stringResource(
                    R.string.stats_share_line,
                    pluralStringResource(R.plurals.focus_sessions, row.sessions, row.sessions),
                    percent(row.share),
                ),
                style = MaterialTheme.typography.meta,
                color = tokens.ink2,
                maxLines = 1,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

/** "42%", or "<1%" for a share too small to round to one. */
@Composable
private fun percent(share: Float): String {
    val whole = (share * PERCENT).roundToInt()
    return if (whole == 0 && share > 0f) {
        stringResource(R.string.stats_percent_tiny)
    } else {
        stringResource(R.string.stats_percent, whole)
    }
}

/** "That’s as long as 72 journeys of sunlight to Earth.", small, under everything else. */
@Composable
private fun Comparison(comparison: FunComparison) {
    val count = comparison.count.toInt()
    Text(
        stringResource(R.string.stats_fact_line, count, pluralStringResource(factName(comparison.fact), count)),
        style = MaterialTheme.typography.meta,
        color = MaterialTheme.tokens.ink2,
        modifier = Modifier.padding(start = GUTTER, end = GUTTER, top = 14.dp),
    )
}

private fun factName(fact: FunFact): Int = when (fact) {
    FunFact.MOON_LASER -> R.plurals.fact_moon_laser
    FunFact.SUNLIGHT -> R.plurals.fact_sunlight
    FunFact.ISS_ORBIT -> R.plurals.fact_iss_orbit
    FunFact.MAYFLY -> R.plurals.fact_mayfly
    FunFact.APOLLO_11 -> R.plurals.fact_apollo_11
    FunFact.MOON_ORBIT -> R.plurals.fact_moon_orbit
}
