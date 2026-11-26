package com.aliraza.dailytodos.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.aliraza.dailytodos.R
import com.aliraza.dailytodos.core.model.Repeat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.MonthDay
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * How a repeat reads on a row, in the sheet and on the add bar's chip: "Every day", "Every weekday",
 * "Every Mon, Wed", "Every 2 weeks · Fri", "Every month on day 5", "Every year on 29 Feb".
 */
@Composable
fun repeatLabel(repeat: Repeat): String {
    val locale = LocalConfiguration.current.locales[0]
    return when (repeat) {
        is Repeat.Daily -> if (repeat.interval == 1) {
            stringResource(R.string.repeat_daily)
        } else {
            pluralStringResource(R.plurals.repeat_days, repeat.interval, repeat.interval)
        }

        Repeat.Weekdays -> stringResource(R.string.repeat_weekdays)

        is Repeat.Weekly -> {
            val days = weekdays(repeat.days, locale)
            if (repeat.interval == 1) {
                stringResource(R.string.repeat_weekly, days)
            } else {
                pluralStringResource(R.plurals.repeat_weeks, repeat.interval, repeat.interval, days)
            }
        }

        is Repeat.Monthly -> pluralStringResource(
            R.plurals.repeat_months,
            repeat.interval,
            repeat.interval,
            repeat.dayOfMonth,
        )

        is Repeat.Yearly -> pluralStringResource(
            R.plurals.repeat_years,
            repeat.interval,
            repeat.interval,
            MonthDay.of(repeat.month, repeat.day).format(DateTimeFormatter.ofPattern("d MMM", locale)),
        )
    }
}

/** "Mon, Wed", in week order from Monday. */
private fun weekdays(days: Set<DayOfWeek>, locale: Locale): String =
    days.sorted().joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }

/**
 * The repeats offered in the task sheet and the add bar's Repeat chip, anchored on [day] (the task's
 * date, else today): every day, every weekday, and every week, month and year on that day.
 */
fun repeatPresets(day: LocalDate): List<Repeat> = listOf(
    Repeat.Daily(1),
    Repeat.Weekdays,
    Repeat.Weekly(1, setOf(day.dayOfWeek)),
    Repeat.Monthly(1, day.dayOfMonth),
    Repeat.Yearly(1, day.month, day.dayOfMonth),
)
