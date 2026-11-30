package com.aliraza.dailytodos.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.aliraza.dailytodos.R

/**
 * Notification channels. Reminders are the only notifications, on one channel with the phone's own
 * sound (PLAN.md section 5).
 */
object NotificationChannels {
    const val REMINDERS = "reminders"

    /**
     * Channels of earlier builds, removed on start: the focus timer's, which is gone, and the Do Not
     * Disturb override's.
     */
    internal val RETIRED = listOf("reminders_dnd", "timer_end", "timer_running") +
        listOf("timer_sound", "timer_vibrate", "timer_both") +
        listOf("focus", "break").flatMap { kind -> listOf("sound", "vibrate", "both").map { "timer_${kind}_$it" } }

    fun ensure(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val reminders = NotificationChannel(
            REMINDERS,
            context.getString(R.string.channel_reminders),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_reminders_description)
            enableVibration(true)
        }
        RETIRED.forEach(manager::deleteNotificationChannel)
        manager.createNotificationChannel(reminders)
    }
}

/** Notifications are allowed: the runtime permission on Android 13 and up, and not switched off. */
fun Context.canPostNotifications(): Boolean {
    val permitted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    return permitted && NotificationManagerCompat.from(this).areNotificationsEnabled()
}
