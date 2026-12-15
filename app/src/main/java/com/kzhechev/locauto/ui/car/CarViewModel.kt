package com.kzhechev.locauto.ui.car

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.kzhechev.locauto.data.db.ObdReadingEntity
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.repo.CarSnapshot
import com.kzhechev.locauto.data.repo.LogRepository
import com.kzhechev.locauto.data.repo.PhotoStore
import com.kzhechev.locauto.reminders.Notifier
import com.kzhechev.locauto.ui.CarRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

sealed interface CarState {
    data object Loading : CarState
    data object Gone : CarState
    data class Loaded(val car: CarSnapshot) : CarState
}

@HiltViewModel
class CarViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repository: LogRepository,
    val photos: PhotoStore,
    private val notifier: Notifier,
) : ViewModel() {
    val route = saved.toRoute<CarRoute>()
    val state: StateFlow<CarState> = repository.observeCar(route.vehicleId)
        .map { if (it == null) CarState.Gone else CarState.Loaded(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CarState.Loading)

    val lastObd: StateFlow<ObdReadingEntity?> = repository.observeLastObdReading(route.vehicleId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The action a notification asked for; handled once. */
    val pendingAction = MutableStateFlow(route.action.takeIf { route.reminderId != 0L && it.isNotEmpty() && saved.get<Boolean>(HANDLED) != true })
    private val handle = saved

    fun actionHandled() {
        handle[HANDLED] = true
        pendingAction.value = null
    }

    fun markDone(reminder: ReminderEntity, odometer: Int) {
        viewModelScope.launch {
            repository.markReminderDone(reminder.id, LocalDate.now(), odometer)
            notifier.cancelReminder(reminder.id)
        }
    }

    fun snoozeDays(reminder: ReminderEntity, days: Long) =
        snooze(reminder.copy(snoozedUntil = LocalDate.now().plusDays(days), snoozedUntilOdometer = null))

    fun snoozeKm(reminder: ReminderEntity, currentOdometer: Int, km: Int) =
        snooze(reminder.copy(snoozedUntil = null, snoozedUntilOdometer = currentOdometer + km))

    private fun snooze(reminder: ReminderEntity) {
        viewModelScope.launch {
            repository.saveReminder(reminder)
            notifier.cancelReminder(reminder.id)
        }
    }

    private companion object {
        const val HANDLED = "action_handled"
    }
}
