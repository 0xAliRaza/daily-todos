package com.aliraza.dailytodos.reminder

import android.content.Context
import android.os.PowerManager

/** Turns the screen on for a moment, so a reminder that just arrived is seen on the lock screen. */
fun interface ScreenWaker {
    fun wake()

    companion object {
        val None = ScreenWaker {}
    }
}

/**
 * Lights a dark screen for a few seconds, then leaves it to time out as usual; a screen already on is left
 * alone. Android has no other way to turn the screen on without opening a view, which a reminder doesn't
 * need: the notification on the lock screen is the view.
 */
class AndroidScreenWaker(private val context: Context) : ScreenWaker {
    override fun wake() {
        val power = context.getSystemService(PowerManager::class.java) ?: return
        if (power.isInteractive) return
        @Suppress("DEPRECATION") // The flags still turn the screen on; their replacement needs an activity.
        val flags = PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or
            PowerManager.ON_AFTER_RELEASE
        power.newWakeLock(flags, TAG).acquire(WAKE_MS)
    }

    private companion object {
        const val TAG = "dailytodos:reminder"
        const val WAKE_MS = 3_000L
    }
}
