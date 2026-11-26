package com.aliraza.dailytodos.data

import com.aliraza.dailytodos.data.db.TaskDao

/**
 * Hands out the free places at the bottom of lists within one transaction, so several tasks placed in the
 * same list together keep their order instead of sharing one position.
 */
internal class BottomPositions(private val tasks: TaskDao) {
    private val next = mutableMapOf<String, Long>()

    suspend fun take(listId: String): Long {
        val position = next.getOrPut(listId) { (tasks.maxPosition(listId) ?: -1) + 1 }
        next[listId] = position + 1
        return position
    }
}
