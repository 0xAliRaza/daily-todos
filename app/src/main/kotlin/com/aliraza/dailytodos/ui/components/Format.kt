package com.aliraza.dailytodos.ui.components

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import com.aliraza.dailytodos.R
import com.aliraza.dailytodos.core.model.ClockFormat
import com.aliraza.dailytodos.core.model.Task
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

private const val WEEK_DAYS = 7L
private const val MINUTES_PER_HOUR = 60L

/** A length to read: "25 min", "2 h", "1 h 20 min". */
@Composable
fun durationLabel(duration: Duration): String = durationText(duration, LocalResources.current)

/** [durationLabel] outside composition. */
fun durationText(duration: Duration, resources: Resources): String {
    val minutes = duration.toMinutes()
    val hours = minutes / MINUTES_PER_HOUR
    val rest = minutes % MINUTES_PER_HOUR
    return when {
        hours == 0L -> resources.getString(R.string.duration_minutes, rest.toInt())
        rest == 0L -> resources.getString(R.string.duration_hours, hours.toInt())
        else -> resources.getString(R.string.duration_hours_minutes, hours.toInt(), rest.toInt())
    }
}

/** "Today", "Tomorrow", "Yesterday", a weekday within the coming week, else "Mon, 23 Nov". */
@Composable
fun dayLabel(date: LocalDate, today: LocalDate): String =
    dayLabel(date, today, LocalResources.current, LocalConfiguration.current.locales[0])

/** [dayLabel] outside composition, for text built in an effect such as a snackbar's. */
fun dayLabel(date: LocalDate, today: LocalDate, resources: Resources, locale: Locale): String {
    val days = ChronoUnit.DAYS.between(today, date)
    return when {
        days == 0L -> resources.getString(R.string.day_today)
        days == 1L -> resources.getString(R.string.day_tomorrow)
        days == -1L -> resources.getString(R.string.day_yesterday)
        days in 2 until WEEK_DAYS -> date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
        else -> date.format(SHORT_DATE)
    }
}

/** "3:12 PM" or "15:12", in the app's clock format. */
@Composable
fun timeLabel(time: LocalTime): String = formatTime(time, LocalClockFormat.current)

/** "3:12 PM" or "15:12". For places outside composition, such as notifications. */
fun formatTime(time: LocalTime, clock: ClockFormat, locale: Locale = Locale.getDefault()): String =
    time.format(DateTimeFormatter.ofPattern(if (clock == ClockFormat.H12) "h:mm a" else "HH:mm", locale))

/** An hour on the calendar grid: "2 PM" or "14". */
fun hourLabel(hour: Int, clock: ClockFormat, locale: Locale = Locale.getDefault()): String =
    LocalTime.of(hour, 0).format(DateTimeFormatter.ofPattern(if (clock == ClockFormat.H12) "h a" else "HH", locale))

/**
 * A day's section title: "Tomorrow · Thu 19 Nov". Yesterday, today and tomorrow lead with their name;
 * other days are just "Fri 20 Nov".
 */
@Composable
fun sectionDay(day: LocalDate, today: LocalDate): String {
    val near = abs(ChronoUnit.DAYS.between(today, day)) <= 1
    return listOfNotNull(dayLabel(day, today).takeIf { near }, sectionDate(day, today)).joinToString(" · ")
}

/** "Fri 20 Nov", with the year added when it isn't this year's. */
fun sectionDate(day: LocalDate, today: LocalDate): String =
    day.format(if (day.year == today.year) SECTION_DAY else SECTION_DAY_YEAR)

/**
 * How near a due date is. It picks the date's colour, so a list can be read at a glance: red only for a
 * day before today, ink for today, grey for a time already passed today and for every later day.
 */
enum class DateTone { OVERDUE, PASSED, TODAY, TOMORROW, THIS_WEEK, LATER }

/**
 * The tone of a task's due date as of [now]; null when it has no date. An open task from a day before
 * today is overdue; one whose time passed earlier today is only [DateTone.PASSED], not red.
 */
fun Task.dueTone(now: LocalDateTime): DateTone? = dueDate?.let { date ->
    val today = now.toLocalDate()
    val passed = isOpen && date == today && dueTime?.isBefore(now.toLocalTime()) == true
    dateTone(date, today, passed = passed)
}

/** [passed] marks an open task due today whose time has gone by. */
fun dateTone(date: LocalDate, today: LocalDate, passed: Boolean = false): DateTone {
    val days = ChronoUnit.DAYS.between(today, date)
    return when {
        days < 0 -> DateTone.OVERDUE
        days == 0L && passed -> DateTone.PASSED
        days == 0L -> DateTone.TODAY
        days == 1L -> DateTone.TOMORROW
        days < WEEK_DAYS -> DateTone.THIS_WEEK
        else -> DateTone.LATER
    }
}

fun longDateLabel(date: LocalDate): String = date.format(LONG_DATE)

@Composable
fun weekdayLong(date: LocalDate): String =
    date.dayOfWeek.getDisplayName(TextStyle.FULL, LocalConfiguration.current.locales[0])

@Composable
fun weekdayShort(date: LocalDate): String =
    date.dayOfWeek.getDisplayName(TextStyle.SHORT, LocalConfiguration.current.locales[0])

private val SHORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM")
private val SECTION_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM")
private val SECTION_DAY_YEAR: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy")
private val LONG_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM")
