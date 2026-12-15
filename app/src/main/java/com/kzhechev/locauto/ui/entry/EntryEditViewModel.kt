package com.kzhechev.locauto.ui.entry

import android.content.res.Resources
import android.net.Uri
import android.os.Build
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.calc.OdometerCalculator
import com.kzhechev.locauto.core.calc.OdometerWarning
import com.kzhechev.locauto.core.model.EnergyType
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import com.kzhechev.locauto.data.db.EntryFull
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.repo.LogRepository
import com.kzhechev.locauto.data.repo.PhotoStore
import com.kzhechev.locauto.data.repo.SettingsRepository
import com.kzhechev.locauto.reminders.Notifier
import com.kzhechev.locauto.ui.EntryEditRoute
import com.kzhechev.locauto.ui.common.FormStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class EntryEditViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repository: LogRepository,
    val photos: PhotoStore,
    private val notifier: Notifier,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val route = saved.toRoute<EntryEditRoute>()
    val vehicleId = route.vehicleId
    val isNew = route.entryId == 0L
    private var original: EntryFull? = null
    private val store = FormStore(saved, EntryForm.serializer(), EntryForm())
    val form = store.form
    val changed = store.changed
    val car = repository.observeCar(vehicleId).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val loaded = MutableStateFlow(false)
    val errors = MutableStateFlow<Map<EntryField, Int>>(emptyMap())
    val odometerWarning = MutableStateFlow<OdometerWarning?>(null)

    /** Reminders the saved entry seems to complete, waiting for the user's answer. */
    val completed = MutableStateFlow<List<ReminderEntity>>(emptyList())
    val saving = MutableStateFlow(false)
    private val eventChannel = Channel<Event>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    sealed interface Event {
        data object Done : Event
        /** Reminders were set; [titles] name them. */
        data class Reminded(val titles: String) : Event
        data class Message(val text: Int) : Event
    }

    init {
        viewModelScope.launch {
            val car = repository.car(vehicleId)
            original = repository.entry(route.entryId)
            if (car == null || (!isNew && original == null)) {
                eventChannel.send(Event.Done)
                return@launch
            }
            store.start(
                original?.let(EntryForm::from) ?: EntryForm.new(
                    car,
                    EntryType.entries.find { it.name == route.type },
                    ServiceItemKind.entries.find { it.name == route.serviceItem },
                    ExpenseCategory.entries.find { it.name == route.expenseCategory },
                    LocalDate.now(),
                ),
            )
            loaded.value = true
        }
    }

    fun update(change: (EntryForm) -> EntryForm) {
        store.update(change)
        errors.value = emptyMap()
    }

    fun setDate(date: LocalDate) = update {
        // The prefilled km is today's. Kept on an older date it would be a wrong reading.
        val stale = isNew && date < LocalDate.now() && it.odometer == car.value?.currentOdometer?.toString()
        it.copy(dateEpochDay = date.toEpochDay(), odometer = if (stale) "" else it.odometer)
    }

    fun setEnergyType(type: EnergyType) {
        val snapshot = car.value ?: return
        // An entry being corrected keeps its own price.
        update { if (isNew) it.withEnergyType(type, snapshot) else it.copy(energyType = type) }
    }

    fun addPhotos(uris: List<Uri>) {
        viewModelScope.launch {
            for (uri in uris) {
                try {
                    val name = photos.import(uri)
                    update { it.copy(photos = it.photos + name) }
                } catch (_: IOException) {
                    eventChannel.send(Event.Message(R.string.photo_failed))
                }
            }
        }
    }

    fun noCamera() {
        eventChannel.trySend(Event.Message(R.string.no_camera))
    }

    fun removePhoto(name: String) {
        // Photos already saved with the entry are deleted only when the change is saved.
        if (name !in savedPhotos()) photos.file(name).delete()
        update { it.copy(photos = it.photos - name) }
    }

    private fun savedPhotos() = original?.attachments.orEmpty().map { it.filePath }.toSet()

    private fun deleteUnsavedPhotos() = (form.value.photos - savedPhotos()).forEach { photos.file(it).delete() }

    fun discard() {
        deleteUnsavedPhotos()
        eventChannel.trySend(Event.Done)
    }

    /** True once, when the first automatic reminder could not be shown as a notification. */
    suspend fun shouldAskNotifications(): Boolean {
        val car = car.value ?: return false
        return isNew && form.value.remind && Build.VERSION.SDK_INT >= 33 && !notifier.canNotify() &&
            form.value.validate().isEmpty() && form.value.plannedReminders(car, LocalDate.now()).isNotEmpty() &&
            settings.claimNotificationQuestion()
    }

    /** [resources] name new reminders in the language of the screen. */
    fun save(resources: Resources, ignoreOdometer: Boolean = false) {
        odometerWarning.value = null
        val current = form.value
        errors.value = current.validate()
        if (errors.value.isNotEmpty() || saving.value) return
        saving.value = true
        viewModelScope.launch {
            val snapshot = repository.car(vehicleId)
            if (snapshot == null) {
                eventChannel.send(Event.Done)
                return@launch
            }
            val odometer = current.odometer.toIntOrNull()
            if (!ignoreOdometer && odometer != null) {
                val warning = OdometerCalculator.validate(
                    current.date, odometer, snapshot.vehicle.initialOdometer,
                    snapshot.readings.filter { it.entryId != route.entryId },
                )
                if (warning != null) {
                    odometerWarning.value = warning
                    saving.value = false
                    return@launch
                }
            }
            // The set may have been deleted while this form was open.
            val tireSetId = current.tireSetId?.takeIf { id -> snapshot.tireSets.any { it.id == id } }
            val entry = current.copy(tireSetId = tireSetId)
                .toEntry(route.entryId, vehicleId, original, Instant.now())
            val planned = if (isNew && current.remind) current.plannedReminders(snapshot, LocalDate.now()) else emptyList()
            repository.saveEntry(entry)
            if (planned.isNotEmpty()) {
                val named = planned.map { plan ->
                    plan.reminder.takeIf { it.id != 0L } ?: plan.reminder.copy(title = resources.getString(plan.title))
                }
                named.forEach { repository.saveReminder(it) }
                eventChannel.send(Event.Reminded(named.joinToString { it.title }))
            }
            completed.value = repository.remindersCompletedBy(entry)
            if (completed.value.isEmpty()) eventChannel.send(Event.Done)
        }
    }

    fun answerCompleted(ids: Set<Long>) {
        val current = form.value
        viewModelScope.launch {
            val odometer = current.odometer.toIntOrNull()
                ?: repository.car(vehicleId)?.currentOdometer ?: 0
            ids.forEach { repository.markReminderDone(it, current.date, odometer) }
            completed.value = emptyList()
            eventChannel.send(Event.Done)
        }
    }

    fun delete() {
        viewModelScope.launch {
            deleteUnsavedPhotos()
            repository.deleteEntry(route.entryId)
            eventChannel.send(Event.Done)
        }
    }
}
