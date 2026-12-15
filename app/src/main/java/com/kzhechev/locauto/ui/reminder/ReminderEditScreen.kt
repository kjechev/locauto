package com.kzhechev.locauto.ui.reminder

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.calc.ReminderCalculator
import com.kzhechev.locauto.core.calc.ReminderSpec
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.repo.CarSnapshot
import com.kzhechev.locauto.data.repo.LogRepository
import com.kzhechev.locauto.reminders.Notifier
import com.kzhechev.locauto.ui.ReminderEditRoute
import com.kzhechev.locauto.ui.common.BackTopBar
import com.kzhechev.locauto.ui.common.ConfirmDialog
import com.kzhechev.locauto.ui.common.DateInput
import com.kzhechev.locauto.ui.common.DropdownInput
import com.kzhechev.locauto.ui.common.FormStore
import com.kzhechev.locauto.ui.common.NumberInput
import com.kzhechev.locauto.ui.common.SectionCard
import com.kzhechev.locauto.ui.common.SwitchRow
import com.kzhechev.locauto.ui.common.TextInput
import com.kzhechev.locauto.ui.common.label
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.LocalDate
import javax.inject.Inject

@Serializable
data class ReminderForm(
    val title: String = "",
    val serviceItem: ServiceItemKind? = null,
    val category: ExpenseCategory? = null,
    val intervalKm: String = "",
    val intervalMonths: String = "",
    val fixedDate: Boolean = false,
    val lastDoneDay: Long? = null,
    val lastDoneOdometer: String = "",
    val dueDay: Long? = null,
    val dueOdometer: String = "",
    val notifyDays: String = "14",
    val notifyKm: String = "1000",
    val enabled: Boolean = true,
) {
    val lastDone: LocalDate? get() = lastDoneDay?.let(LocalDate::ofEpochDay)
    val due: LocalDate? get() = dueDay?.let(LocalDate::ofEpochDay)

    /** After "last done" or an interval changed: fills in what the next due follows from. */
    fun withComputedDue(): ReminderForm {
        val months = intervalMonths.toIntOrNull()?.takeIf { it > 0 }
        val km = intervalKm.toIntOrNull()?.takeIf { it > 0 }
        val next = ReminderCalculator.nextDue(
            ReminderSpec(km, months, due, fixedCalendarDate = fixedDate),
            lastDone ?: LocalDate.now(), lastDoneOdometer.toIntOrNull() ?: 0,
        )
        return copy(
            dueDay = if (months != null && lastDone != null) next?.date?.toEpochDay() else dueDay,
            dueOdometer = if (km != null && lastDoneOdometer.isNotEmpty()) next?.odometer.toString() else dueOdometer,
        )
    }
}

@HiltViewModel
class ReminderEditViewModel @Inject constructor(
    saved: SavedStateHandle,
    @ApplicationContext context: Context,
    private val repository: LogRepository,
    private val notifier: Notifier,
) : ViewModel() {
    private val route = saved.toRoute<ReminderEditRoute>()
    val isNew = route.reminderId == 0L
    private var original: ReminderEntity? = null
    private val store = FormStore(saved, ReminderForm.serializer(), ReminderForm())
    val form = store.form
    val changed = store.changed
    val loaded = MutableStateFlow(false)
    val titleError = MutableStateFlow<Int?>(null)
    val dueError = MutableStateFlow<Int?>(null)
    private val doneChannel = Channel<Unit>(Channel.BUFFERED)
    val done = doneChannel.receiveAsFlow()
    private var saving = false

    init {
        val localized = ContextCompat.getContextForLanguage(context)
        viewModelScope.launch {
            val car = repository.car(route.vehicleId)
            original = repository.reminder(route.reminderId)
            if (car == null || (!isNew && original == null)) {
                doneChannel.send(Unit)
                return@launch
            }
            val template = ReminderTemplate.entries.find { it.name == route.template }
            store.start(
                original?.toForm()
                    ?: template?.toForm(car, localized.getString(template.title))
                    ?: ReminderForm(),
            )
            loaded.value = true
        }
    }

    fun update(change: (ReminderForm) -> ReminderForm) {
        store.update(change)
        titleError.value = null
        dueError.value = null
    }

    fun validate(): Boolean {
        val f = form.value
        if (f.title.isBlank()) titleError.value = R.string.error_required
        if (f.dueDay == null && f.dueOdometer.isBlank()) dueError.value = R.string.error_due
        return titleError.value == null && dueError.value == null
    }

    fun needsPermission(): Boolean = form.value.enabled && Build.VERSION.SDK_INT >= 33 && !notifier.canNotify()

    fun save() {
        if (saving || !validate()) return
        saving = true
        val f = form.value
        viewModelScope.launch {
            repository.saveReminder(
                ReminderEntity(
                    id = route.reminderId,
                    vehicleId = route.vehicleId,
                    title = f.title.trim(),
                    linkedServiceItem = f.serviceItem,
                    linkedExpenseCategory = f.category,
                    intervalKm = f.intervalKm.toIntOrNull()?.takeIf { it > 0 },
                    intervalMonths = f.intervalMonths.toIntOrNull()?.takeIf { it > 0 },
                    dueDate = f.due,
                    dueOdometer = f.dueOdometer.toIntOrNull(),
                    lastDoneDate = f.lastDone,
                    lastDoneOdometer = f.lastDoneOdometer.toIntOrNull(),
                    notifyDaysBefore = f.notifyDays.toIntOrNull() ?: 14,
                    notifyKmBefore = f.notifyKm.toIntOrNull() ?: 1000,
                    enabled = f.enabled,
                    // A changed due date makes an old snooze meaningless.
                    snoozedUntil = original?.snoozedUntil?.takeIf { !dueChanged(f) },
                    snoozedUntilOdometer = original?.snoozedUntilOdometer?.takeIf { !dueChanged(f) },
                    fixedDate = f.fixedDate && f.intervalMonths.isNotBlank(),
                ),
            )
            doneChannel.send(Unit)
        }
    }

    private fun dueChanged(f: ReminderForm) =
        f.due != original?.dueDate || f.dueOdometer.toIntOrNull() != original?.dueOdometer

    fun delete() {
        viewModelScope.launch {
            repository.deleteReminder(route.reminderId)
            notifier.cancelReminder(route.reminderId)
            doneChannel.send(Unit)
        }
    }

    private fun ReminderEntity.toForm() = ReminderForm(
        title, linkedServiceItem, linkedExpenseCategory, intervalKm?.toString().orEmpty(),
        intervalMonths?.toString().orEmpty(), fixedDate, lastDoneDate?.toEpochDay(),
        lastDoneOdometer?.toString().orEmpty(), dueDate?.toEpochDay(), dueOdometer?.toString().orEmpty(),
        notifyDaysBefore.toString(), notifyKmBefore.toString(), enabled,
    )

    /** Starts from the last matching entry in the log, if there is one. */
    private fun ReminderTemplate.toForm(car: CarSnapshot, title: String): ReminderForm {
        val last = car.entries.firstOrNull { entry ->
            (serviceItem != null && entry.serviceItems.any { it.kind == serviceItem }) ||
                (category != null && entry.expense?.category == category)
        }?.entry
        return ReminderForm(
            title = title,
            serviceItem = serviceItem,
            category = category,
            intervalKm = intervalKm?.toString().orEmpty(),
            intervalMonths = intervalMonths?.toString().orEmpty(),
            fixedDate = yearlyOn != null,
            lastDoneDay = last?.date?.toEpochDay(),
            lastDoneOdometer = if (serviceItem != null) last?.odometer?.toString().orEmpty() else "",
            dueDay = nextDate(LocalDate.now())?.toEpochDay(),
        ).withComputedDue()
    }
}

@Composable
fun ReminderEditScreen(onDone: () -> Unit, viewModel: ReminderEditViewModel = hiltViewModel()) {
    val form by viewModel.form
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val changed by viewModel.changed.collectAsStateWithLifecycle()
    val titleError by viewModel.titleError.collectAsStateWithLifecycle()
    val dueError by viewModel.dueError.collectAsStateWithLifecycle()
    var explain by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    // Saved either way: the reminder also shows inside the app.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.save() }
    LaunchedEffect(Unit) { viewModel.done.collect { onDone() } }
    BackHandler(enabled = changed) { confirmDiscard = true }

    Scaffold(
        topBar = {
            BackTopBar(
                stringResource(if (viewModel.isNew) R.string.add_reminder else R.string.edit_reminder),
                { if (changed) confirmDiscard = true else onDone() },
            ) {
                if (!viewModel.isNew) {
                    IconButton({ confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, stringResource(R.string.delete_reminder))
                    }
                }
            }
        },
    ) { padding ->
        if (!loaded) return@Scaffold
        Column(
            Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextInput(
                form.title, { v -> viewModel.update { it.copy(title = v) } }, stringResource(R.string.title),
                error = titleError,
            )
            SwitchRow(
                stringResource(R.string.reminder_enabled), form.enabled,
                { v -> viewModel.update { it.copy(enabled = v) } },
            )
            SectionCard(stringResource(R.string.repeat)) {
                Text(stringResource(R.string.repeat_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                NumberInput(
                    form.intervalKm, { v -> viewModel.update { it.copy(intervalKm = v).withComputedDue() } },
                    stringResource(R.string.interval_km), suffix = stringResource(R.string.unit_km),
                )
                NumberInput(
                    form.intervalMonths, { v -> viewModel.update { it.copy(intervalMonths = v).withComputedDue() } },
                    stringResource(R.string.interval_months), maxDigits = 3,
                )
                if (form.intervalMonths.isNotEmpty()) {
                    SwitchRow(
                        stringResource(R.string.fixed_date), form.fixedDate,
                        { v -> viewModel.update { it.copy(fixedDate = v) } }, stringResource(R.string.fixed_date_hint),
                    )
                }
            }
            SectionCard(stringResource(R.string.last_done)) {
                DateInput(
                    form.lastDone,
                    { d -> viewModel.update { it.copy(lastDoneDay = d?.toEpochDay()).withComputedDue() } },
                    stringResource(R.string.date), clearable = true, maxDate = LocalDate.now(),
                )
                NumberInput(
                    form.lastDoneOdometer,
                    { v -> viewModel.update { it.copy(lastDoneOdometer = v).withComputedDue() } },
                    stringResource(R.string.odometer), suffix = stringResource(R.string.unit_km),
                )
            }
            SectionCard(stringResource(R.string.next_due)) {
                Text(stringResource(R.string.next_due_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                DateInput(
                    form.due, { d -> viewModel.update { it.copy(dueDay = d?.toEpochDay()) } },
                    stringResource(R.string.date), clearable = true, error = dueError,
                )
                NumberInput(
                    form.dueOdometer, { v -> viewModel.update { it.copy(dueOdometer = v) } },
                    stringResource(R.string.odometer), suffix = stringResource(R.string.unit_km),
                )
            }
            SectionCard(stringResource(R.string.notify_me)) {
                NumberInput(
                    form.notifyDays, { v -> viewModel.update { it.copy(notifyDays = v) } },
                    stringResource(R.string.notify_days), maxDigits = 3,
                )
                NumberInput(
                    form.notifyKm, { v -> viewModel.update { it.copy(notifyKm = v) } },
                    stringResource(R.string.notify_km), suffix = stringResource(R.string.unit_km), maxDigits = 5,
                )
            }
            SectionCard(stringResource(R.string.linked_to)) {
                Text(stringResource(R.string.linked_to_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                DropdownInput(
                    form.serviceItem, listOf<ServiceItemKind?>(null) + ServiceItemKind.entries,
                    { stringResource(it?.label ?: R.string.nothing_selected) },
                    { v -> viewModel.update { it.copy(serviceItem = v, category = null) } },
                    stringResource(R.string.service_item),
                )
                DropdownInput(
                    form.category, listOf<ExpenseCategory?>(null) + ExpenseCategory.entries,
                    { stringResource(it?.label ?: R.string.nothing_selected) },
                    { v -> viewModel.update { it.copy(category = v, serviceItem = null) } },
                    stringResource(R.string.expense_category),
                )
            }
            if (titleError != null || dueError != null) {
                Text(stringResource(R.string.fix_errors), color = MaterialTheme.colorScheme.error)
            }
            Button(
                { if (viewModel.validate()) { if (viewModel.needsPermission()) explain = true else viewModel.save() } },
                Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.save)) }
        }
    }

    if (explain) {
        ConfirmDialog(
            stringResource(R.string.notifications_title), stringResource(R.string.notifications_text),
            stringResource(R.string.allow),
            onConfirm = {
                explain = false
                if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            onDismiss = {
                explain = false
                viewModel.save()
            },
            dismiss = stringResource(R.string.not_now),
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            stringResource(R.string.delete_reminder), stringResource(R.string.delete_reminder_text, form.title),
            stringResource(R.string.delete),
            onConfirm = {
                confirmDelete = false
                viewModel.delete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
    if (confirmDiscard) {
        ConfirmDialog(
            stringResource(R.string.discard_title), stringResource(R.string.discard_text),
            stringResource(R.string.discard),
            onConfirm = {
                confirmDiscard = false
                onDone()
            },
            onDismiss = { confirmDiscard = false },
            dismiss = stringResource(R.string.keep_editing),
        )
    }
}
