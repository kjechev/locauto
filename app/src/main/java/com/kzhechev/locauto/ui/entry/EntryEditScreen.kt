package com.kzhechev.locauto.ui.entry

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.calc.FuelField
import com.kzhechev.locauto.core.calc.OdometerWarning
import com.kzhechev.locauto.core.calc.ReminderState
import com.kzhechev.locauto.core.format.MoneyFormatter
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import com.kzhechev.locauto.core.model.TireAction
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.repo.CarSnapshot
import com.kzhechev.locauto.ui.common.BackTopBar
import com.kzhechev.locauto.ui.common.ChipChoice
import com.kzhechev.locauto.ui.common.ConfirmDialog
import com.kzhechev.locauto.ui.common.DateInput
import com.kzhechev.locauto.ui.common.DropdownInput
import com.kzhechev.locauto.ui.common.NumberInput
import com.kzhechev.locauto.ui.common.PhotoButtons
import com.kzhechev.locauto.ui.common.PhotoThumbnail
import com.kzhechev.locauto.ui.common.ReminderBadge
import com.kzhechev.locauto.ui.common.SectionCard
import com.kzhechev.locauto.ui.common.SwitchRow
import com.kzhechev.locauto.ui.common.TextInput
import com.kzhechev.locauto.ui.common.kmText
import com.kzhechev.locauto.ui.common.label
import com.kzhechev.locauto.ui.common.reminderDueText
import com.kzhechev.locauto.ui.common.unit
import com.kzhechev.locauto.ui.reminder.VignettePeriod
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun EntryEditScreen(
    onDone: () -> Unit,
    onTireSets: (Long) -> Unit,
    viewModel: EntryEditViewModel = hiltViewModel(),
) {
    val form by viewModel.form
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val changed by viewModel.changed.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val errors by viewModel.errors.collectAsStateWithLifecycle()
    val car by viewModel.car.collectAsStateWithLifecycle()
    val warning by viewModel.odometerWarning.collectAsStateWithLifecycle()
    val completed by viewModel.completed.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var explainNotifications by rememberSaveable { mutableStateOf(false) }
    // Saved either way: the reminder also shows inside the app.
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.save(resources) }
    LaunchedEffect(Unit) {
        viewModel.events.collect {
            when (it) {
                EntryEditViewModel.Event.Done -> onDone()
                // The screen closes right after, so the message has to outlive it.
                is EntryEditViewModel.Event.Reminded -> Toast.makeText(
                    context, resources.getString(R.string.reminder_set, it.titles), Toast.LENGTH_LONG,
                ).show()
                is EntryEditViewModel.Event.Message -> snackbar.showSnackbar(resources.getString(it.text))
            }
        }
    }
    BackHandler(enabled = changed && !saving) { confirmDiscard = true }

    Scaffold(
        topBar = {
            BackTopBar(
                stringResource(if (viewModel.isNew) R.string.new_entry else R.string.edit_entry),
                { if (changed) confirmDiscard = true else onDone() },
            ) {
                if (!viewModel.isNew) {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, stringResource(R.string.delete_entry))
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val snapshot = car
        if (!loaded || snapshot == null) return@Scaffold
        Column(
            Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (viewModel.isNew) {
                ChipChoice(
                    EntryType.entries, { it == form.type }, { stringResource(it.label) },
                    { type -> viewModel.update { it.copy(type = type) } },
                )
            } else {
                Text(stringResource(form.type.label), style = MaterialTheme.typography.titleLarge)
            }
            DateInput(
                form.date, { d -> if (d != null) viewModel.setDate(d) },
                stringResource(R.string.date), maxDate = LocalDate.now(),
            )
            NumberInput(
                form.odometer, { v -> viewModel.update { it.copy(odometer = v) } }, stringResource(R.string.odometer),
                suffix = stringResource(R.string.unit_km), error = errors[EntryField.ODOMETER],
                hint = stringResource(R.string.odometer_hint, kmText(resources, snapshot.currentOdometer)),
            )
            when (form.type) {
                EntryType.FUEL -> FuelFields(form, errors, snapshot, viewModel)
                EntryType.SERVICE -> ServiceFields(form, errors, viewModel)
                EntryType.REPAIR -> {
                    TextInput(
                        form.description, { v -> viewModel.update { it.copy(description = v) } },
                        stringResource(R.string.repair_description), error = errors[EntryField.DESCRIPTION],
                        singleLine = false,
                    )
                    TextInput(
                        form.parts, { v -> viewModel.update { it.copy(parts = v) } },
                        stringResource(R.string.parts), singleLine = false,
                    )
                    ShopField(form, viewModel)
                }
                EntryType.TIRES -> TireFields(form, snapshot, viewModel) { onTireSets(viewModel.vehicleId) }
                EntryType.EXPENSE -> DropdownInput(
                    form.category, ExpenseCategory.entries, { stringResource(it.label) },
                    { v -> viewModel.update { it.copy(category = v) } }, stringResource(R.string.category),
                )
                EntryType.ODOMETER -> Unit
            }
            if (form.type != EntryType.FUEL && form.type != EntryType.ODOMETER) {
                NumberInput(
                    form.total, { v -> viewModel.update { it.copy(total = v) } }, stringResource(R.string.total_cost),
                    decimal = true, suffix = MoneyFormatter.SYMBOL, error = errors[EntryField.TOTAL],
                )
            }
            if (viewModel.isNew) ReminderCard(form, snapshot, viewModel)
            TextInput(
                form.note, { v -> viewModel.update { it.copy(note = v) } }, stringResource(R.string.note),
                singleLine = false,
            )
            Text(stringResource(R.string.photos), style = MaterialTheme.typography.titleSmall)
            if (form.photos.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    form.photos.forEachIndexed { index, name ->
                        PhotoThumbnail(
                            viewModel.photos.file(name), stringResource(R.string.photo_number, index + 1),
                            { viewModel.removePhoto(name) },
                        )
                    }
                }
            }
            PhotoButtons(viewModel.photos::newCameraTarget, viewModel::addPhotos, viewModel::noCamera)
            if (errors.isNotEmpty()) {
                Text(stringResource(R.string.fix_errors), color = MaterialTheme.colorScheme.error)
            }
            Button(
                {
                    scope.launch {
                        if (viewModel.shouldAskNotifications()) explainNotifications = true else viewModel.save(resources)
                    }
                },
                Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !saving,
            ) {
                Text(stringResource(R.string.save))
            }
        }
    }

    warning?.let {
        ConfirmDialog(
            stringResource(R.string.check_odometer),
            when (it) {
                is OdometerWarning.LowerThanEarlier ->
                    stringResource(R.string.odometer_lower, kmText(resources, it.odometer))
                is OdometerWarning.HigherThanLater ->
                    stringResource(R.string.odometer_higher, kmText(resources, it.odometer))
            },
            stringResource(R.string.save_anyway),
            onConfirm = { viewModel.save(resources, ignoreOdometer = true) },
            onDismiss = { viewModel.odometerWarning.value = null },
            dismiss = stringResource(R.string.correct_it),
        )
    }
    if (explainNotifications) {
        ConfirmDialog(
            stringResource(R.string.notifications_title), stringResource(R.string.notifications_text),
            stringResource(R.string.allow),
            onConfirm = {
                explainNotifications = false
                if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            onDismiss = {
                explainNotifications = false
                viewModel.save(resources)
            },
            dismiss = stringResource(R.string.not_now),
        )
    }
    if (completed.isNotEmpty()) CompletedDialog(completed, viewModel::answerCompleted)
    if (confirmDelete) {
        ConfirmDialog(
            stringResource(R.string.delete_entry), stringResource(R.string.delete_entry_text),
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
                viewModel.discard()
            },
            onDismiss = { confirmDiscard = false },
            dismiss = stringResource(R.string.keep_editing),
        )
    }
}

/** Says which reminder will follow from this entry, before it is saved. */
@Composable
private fun ReminderCard(form: EntryForm, car: CarSnapshot, viewModel: EntryEditViewModel) {
    val res = LocalResources.current
    val planned = form.plannedReminders(car, LocalDate.now())
    if (planned.isEmpty()) return
    SectionCard(null) {
        SwitchRow(
            stringResource(R.string.remind_next), form.remind, { v -> viewModel.update { it.copy(remind = v) } },
            stringResource(R.string.remind_next_hint),
        )
        if (form.remind) {
            if (form.type == EntryType.EXPENSE && form.category == ExpenseCategory.VIGNETTE) {
                ChipChoice(
                    VignettePeriod.entries, { it == form.vignette }, { stringResource(it.label) },
                    { v -> viewModel.update { it.copy(vignette = v) } },
                )
            }
            planned.forEach { plan ->
                val title = plan.reminder.title.ifEmpty { stringResource(plan.title) }
                ReminderBadge(ReminderState.DUE_SOON, "$title: ${reminderDueText(res, plan.reminder)}")
            }
        }
    }
}

@Composable
private fun FuelFields(
    form: EntryForm,
    errors: Map<EntryField, Int>,
    car: CarSnapshot,
    viewModel: EntryEditViewModel,
) {
    // An old entry may use a type the car no longer lists.
    val types = (car.vehicle.energyTypes + form.energyType).sorted()
    if (types.size > 1) {
        ChipChoice(types, { it == form.energyType }, { stringResource(it.label) }, viewModel::setEnergyType)
    }
    val unit = stringResource(form.energyType.unit)
    NumberInput(
        form.quantity, { v -> viewModel.update { it.editFuel(FuelField.QUANTITY, v) } },
        stringResource(R.string.quantity), decimal = true, suffix = unit, error = errors[EntryField.QUANTITY],
    )
    NumberInput(
        form.unitPrice, { v -> viewModel.update { it.editFuel(FuelField.UNIT_PRICE, v) } },
        stringResource(R.string.unit_price), decimal = true, suffix = "${MoneyFormatter.SYMBOL}/$unit",
        error = errors[EntryField.UNIT_PRICE],
    )
    NumberInput(
        form.total, { v -> viewModel.update { it.editFuel(FuelField.TOTAL, v) } },
        stringResource(R.string.total_cost), decimal = true, suffix = MoneyFormatter.SYMBOL,
        error = errors[EntryField.TOTAL], hint = stringResource(R.string.fuel_triad_hint),
    )
    SwitchRow(
        stringResource(R.string.full_tank), form.isFull, { v -> viewModel.update { it.copy(isFull = v) } },
        stringResource(R.string.full_tank_hint),
    )
    SwitchRow(
        stringResource(R.string.missed_previous), form.missedPrevious,
        { v -> viewModel.update { it.copy(missedPrevious = v) } }, stringResource(R.string.missed_previous_hint),
    )
    TextInput(form.station, { v -> viewModel.update { it.copy(station = v) } }, stringResource(R.string.station))
}

@Composable
private fun ServiceFields(form: EntryForm, errors: Map<EntryField, Int>, viewModel: EntryEditViewModel) {
    Text(stringResource(R.string.what_was_done), style = MaterialTheme.typography.titleSmall)
    ChipChoice(
        ServiceItemKind.entries, { kind -> form.items.any { it.kind == kind } }, { stringResource(it.label) },
        { kind -> viewModel.update { it.toggleItem(kind) } },
    )
    errors[EntryField.ITEMS]?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    form.items.forEach { item ->
        fun change(block: (ServiceItemForm) -> ServiceItemForm) = viewModel.update { it.updateItem(item.kind, block) }
        if (item.kind == ServiceItemKind.ENGINE_OIL) {
            SectionCard(stringResource(item.kind.label)) {
                TextInput(item.brand, { v -> change { it.copy(brand = v) } }, stringResource(R.string.oil_brand))
                TextInput(
                    item.viscosity, { v -> change { it.copy(viscosity = v) } }, stringResource(R.string.oil_viscosity),
                    capitalization = KeyboardCapitalization.Characters,
                )
                NumberInput(
                    item.litres, { v -> change { it.copy(litres = v) } }, stringResource(R.string.quantity),
                    decimal = true, suffix = stringResource(R.string.unit_litre),
                )
            }
        } else {
            TextInput(
                item.details, { v -> change { it.copy(details = v) } },
                stringResource(R.string.item_details, stringResource(item.kind.label)),
            )
        }
    }
    ShopField(form, viewModel)
}

@Composable
private fun ShopField(form: EntryForm, viewModel: EntryEditViewModel) {
    TextInput(form.shop, { v -> viewModel.update { it.copy(shop = v) } }, stringResource(R.string.shop))
}

@Composable
private fun TireFields(form: EntryForm, car: CarSnapshot, viewModel: EntryEditViewModel, onTireSets: () -> Unit) {
    DropdownInput(
        form.tireAction, TireAction.entries, { stringResource(it.label) },
        { v -> viewModel.update { it.copy(tireAction = v) } }, stringResource(R.string.tire_action),
    )
    val sets = car.tireSets.filter { it.active || it.id == form.tireSetId }
    if (sets.isNotEmpty()) {
        DropdownInput(
            sets.find { it.id == form.tireSetId }, listOf(null) + sets,
            { it?.name ?: stringResource(R.string.nothing_selected) },
            { v -> viewModel.update { it.copy(tireSetId = v?.id) } }, stringResource(R.string.tire_set),
        )
    }
    Text(
        stringResource(R.string.tire_set_hint), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(onTireSets) { Text(stringResource(R.string.manage_tire_sets)) }
}

@Composable
private fun CompletedDialog(reminders: List<ReminderEntity>, onAnswer: (Set<Long>) -> Unit) {
    var selected by remember(reminders) { mutableStateOf(reminders.map { it.id }.toSet()) }
    AlertDialog(
        onDismissRequest = { onAnswer(emptySet()) },
        title = { Text(stringResource(R.string.mark_done_title)) },
        text = {
            Column {
                Text(stringResource(R.string.mark_done_text))
                reminders.forEach { reminder ->
                    val checked = reminder.id in selected
                    Row(
                        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                            selected = if (it) selected + reminder.id else selected - reminder.id
                        }.padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked, null)
                        Text(reminder.title)
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ onAnswer(selected) }, enabled = selected.isNotEmpty()) {
                Text(stringResource(R.string.action_done))
            }
        },
        dismissButton = { TextButton({ onAnswer(emptySet()) }) { Text(stringResource(R.string.no_thanks)) } },
    )
}
