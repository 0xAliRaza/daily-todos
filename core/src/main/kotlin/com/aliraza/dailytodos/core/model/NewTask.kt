package com.aliraza.dailytodos.core.model

import java.time.LocalDate
import java.time.LocalTime

/**
 * A task about to be created, usually from the quick-add line.
 *
 * @property listId the list it goes into; null means the default list. A task with no [dueDate] stays
 * undated: the line it was typed in decides, with no default date added behind the user's back.
 * @property repeat how it repeats; the parser gives a repeating task a date, its first occurrence.
 */
data class NewTask(
    val title: String,
    val listId: String? = null,
    val priority: Priority = Priority.NONE,
    val dueDate: LocalDate? = null,
    val dueTime: LocalTime? = null,
    val repeat: Repeat? = null,
    val notes: String = "",
)
