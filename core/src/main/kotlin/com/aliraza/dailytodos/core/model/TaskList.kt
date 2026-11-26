package com.aliraza.dailytodos.core.model

/**
 * A named group of tasks. Exactly one list is the default, named [DEFAULT_NAME] on a fresh install; it holds
 * every task not filed elsewhere and can be renamed, never deleted.
 */
data class TaskList(val id: String, val name: String, val position: Long, val isDefault: Boolean) {
    /** Whether this list goes by [other] as a tag would read it: case and outer spaces don't count. */
    fun isNamed(other: String): Boolean = name.trim().equals(other.trim(), ignoreCase = true)

    companion object {
        const val DEFAULT_NAME = "Inbox"
    }
}

/** Whether a list other than [exceptId] already goes by [name], so a new or renamed one would clash. */
fun List<TaskList>.isNameTaken(name: String, exceptId: String? = null): Boolean =
    any { it.id != exceptId && it.isNamed(name) }
