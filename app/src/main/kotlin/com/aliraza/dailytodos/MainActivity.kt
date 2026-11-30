package com.aliraza.dailytodos

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aliraza.dailytodos.core.model.ThemeMode
import com.aliraza.dailytodos.ui.AppRoot
import com.aliraza.dailytodos.ui.RequestNotificationPermission
import com.aliraza.dailytodos.ui.components.ProvideDisplaySettings
import com.aliraza.dailytodos.ui.settings.SettingsViewModel
import com.aliraza.dailytodos.ui.tasks.TasksViewModel
import com.aliraza.dailytodos.ui.theme.DailyTodosTheme
import com.aliraza.dailytodos.ui.theme.tokens
import kotlinx.coroutines.flow.StateFlow

class MainActivity : ComponentActivity() {
    /** What a notification asked to open; read by the UI, then cleared. */
    private var opened by mutableStateOf<Opened?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) opened = Opened.from(intent)
        val factory = factoryFor((application as DailyTodosApp).container)
        val tasks = ViewModelProvider.create(this, factory)[TasksViewModel::class]
        holdFirstFrameUntil(tasks.ready)
        setContent {
            val settings by tasks.settings.collectAsStateWithLifecycle()
            val dark = when (settings.theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            DailyTodosTheme(dark = dark, black = settings.blackBackground, accent = settings.accent) {
                WindowBackground()
                ProvideDisplaySettings(settings) {
                    RequestNotificationPermission()
                    AppRoot(
                        tasks = tasks,
                        settings = viewModel(factory = factory),
                        opened = opened,
                        onOpenedHandled = { opened = null },
                    )
                }
            }
        }
    }

    /**
     * Holds every frame until [ready]: the platform's way to keep the launch screen (the system splash from
     * Android 12) up while the first data loads, so the first frame drawn already has the user's theme and
     * tasks. Opening from a notification waits the same way. Once ready, it lets every frame through.
     */
    private fun holdFirstFrameUntil(ready: StateFlow<Boolean>) {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (!ready.value) return false
                    content.viewTreeObserver.removeOnPreDrawListener(this)
                    return true
                }
            },
        )
    }

    /** Makes the activity's view models from the app's [container]. */
    private fun factoryFor(container: AppContainer) = viewModelFactory {
        initializer {
            TasksViewModel(container.tasks, container.subtasks, container.lists, container.settings, container.clock)
        }
        initializer {
            SettingsViewModel(
                container.settings,
                container.backup,
                container.tasks,
                container.database.reminderLog(),
                container.clock,
                container.testReminder,
            )
        }
    }

    /**
     * Paints the window in the theme's page colour, so the black background or a theme picked in the app
     * shows no lighter frame behind the content while it resizes or a sheet animates.
     */
    @Composable
    private fun WindowBackground() {
        val page = MaterialTheme.tokens.background.toArgb()
        SideEffect { window.setBackgroundDrawable(page.toDrawable()) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        opened = Opened.from(intent)
    }

    /** The task a reminder asked to show. */
    data class Opened(val taskId: String) {
        companion object {
            fun from(intent: Intent?): Opened? = intent?.getStringExtra(EXTRA_TASK_ID)?.let(::Opened)
        }
    }

    companion object {
        /** Set when the activity is opened from a reminder. */
        const val EXTRA_TASK_ID = "task_id"
    }
}
