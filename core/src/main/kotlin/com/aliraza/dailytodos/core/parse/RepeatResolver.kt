package com.aliraza.dailytodos.core.parse

import com.aliraza.dailytodos.core.model.Repeat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Settles a typed repeat together with the typed date and time. */
internal object RepeatResolver {
    data class Resolved(val date: LocalDate?, val time: LocalTime?, val repeat: Repeat?)

    /**
     * A typed date stays as typed and is the first occurrence; a repeat that names no day takes it from
     * that date. With no date the repeat anchors to today and starts on its first occurrence from today,
     * or on the one after when that is today and the typed time has already passed.
     */
    fun resolve(date: LocalDate?, time: TimeValue?, value: RepeatValue?, now: LocalDateTime): Resolved {
        if (value == null) return TimeResolver.resolve(date, time, now).let { (d, t) -> Resolved(d, t, null) }
        val repeat = value.on(date ?: now.toLocalDate())
        val start = date ?: start(repeat, time, now)
        val (resolvedDate, resolvedTime) = TimeResolver.resolve(start, time, now)
        return Resolved(resolvedDate, resolvedTime, repeat)
    }

    private fun start(repeat: Repeat, time: TimeValue?, now: LocalDateTime): LocalDate {
        val today = now.toLocalDate()
        val first = repeat.first(today)
        // On its own a time that has passed today means tomorrow; with a repeat it means the next occurrence.
        val passed = time != null && TimeResolver.resolve(null, time, now).first != today
        return if (first == today && passed) repeat.next(today, today) else first
    }
}
