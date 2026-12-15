package com.kzhechev.locauto.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.compose.rememberNavController
import com.kzhechev.locauto.data.repo.AppSettings
import com.kzhechev.locauto.data.repo.SettingsRepository
import com.kzhechev.locauto.ui.theme.LocAutoTheme
import com.kzhechev.locauto.ui.theme.isDark
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import java.util.Locale
import javax.inject.Inject

/** Where a tapped notification wants to go. */
data class DeepLink(val action: String, val vehicleId: Long, val reminderId: Long?)

@HiltViewModel
class MainViewModel @Inject constructor(settings: SettingsRepository) : ViewModel() {
    /** Null until loaded, to avoid flashing the wrong theme. */
    val settings: StateFlow<AppSettings?> =
        settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val deepLink = MutableStateFlow<DeepLink?>(null)
}

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private val viewModel: MainViewModel by lazy {
        androidx.lifecycle.ViewModelProvider(this)[MainViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Number and date formatting follows the in-app language on every Android version.
        Locale.setDefault(resources.configuration.locales[0])
        if (savedInstanceState == null) handle(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val current = settings ?: return@setContent
            val dark = isDark(current.theme)
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            LocAutoTheme(dark, current.dynamicColors) {
                Surface(Modifier.fillMaxSize()) {
                    val nav = rememberNavController()
                    AppNavHost(nav)
                    val link by viewModel.deepLink.collectAsStateWithLifecycle()
                    LaunchedEffect(link) {
                        link?.let {
                            nav.open(it)
                            viewModel.deepLink.value = null
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        val action = intent.action ?: return
        // Reopening from the recents list replays the old intent.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (action !in setOf(ACTION_REMINDERS, ACTION_DONE, ACTION_SNOOZE, ACTION_SETTINGS)) return
        viewModel.deepLink.value = DeepLink(
            action,
            intent.getLongExtra(EXTRA_VEHICLE, 0),
            intent.getLongExtra(EXTRA_REMINDER, 0).takeIf { it != 0L },
        )
    }

    companion object {
        const val ACTION_REMINDERS = "com.kzhechev.locauto.REMINDERS"
        const val ACTION_DONE = "com.kzhechev.locauto.DONE"
        const val ACTION_SNOOZE = "com.kzhechev.locauto.SNOOZE"
        const val ACTION_SETTINGS = "com.kzhechev.locauto.SETTINGS"
        const val EXTRA_VEHICLE = "vehicle"
        const val EXTRA_REMINDER = "reminder"
    }
}
