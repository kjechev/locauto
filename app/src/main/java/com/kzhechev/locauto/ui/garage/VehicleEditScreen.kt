package com.kzhechev.locauto.ui.garage

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.format.DecimalParser
import com.kzhechev.locauto.core.format.NumberFormatter
import com.kzhechev.locauto.core.model.EnergyType
import com.kzhechev.locauto.data.catalog.CarCatalog
import com.kzhechev.locauto.data.catalog.CarVariant
import com.kzhechev.locauto.data.catalog.horsepower
import com.kzhechev.locauto.data.catalog.kilowatts
import com.kzhechev.locauto.data.db.VehicleEntity
import com.kzhechev.locauto.data.repo.LogRepository
import com.kzhechev.locauto.data.repo.PhotoStore
import com.kzhechev.locauto.ui.VehicleEditRoute
import com.kzhechev.locauto.ui.common.BackTopBar
import com.kzhechev.locauto.ui.common.ChipChoice
import com.kzhechev.locauto.ui.common.ConfirmDialog
import com.kzhechev.locauto.ui.common.FormStore
import com.kzhechev.locauto.ui.common.NumberInput
import com.kzhechev.locauto.ui.common.PhotoButtons
import com.kzhechev.locauto.ui.common.TextInput
import com.kzhechev.locauto.ui.common.label
import com.kzhechev.locauto.ui.common.per100
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

@Serializable
data class VehicleForm(
    val name: String = "",
    val make: String = "",
    val model: String = "",
    val year: String = "",
    val plate: String = "",
    val vin: String = "",
    val photo: String? = null,
    val odometer: String = "",
    val energyTypes: Set<EnergyType> = emptySet(),
    val tank: String = "",
    val lpgTank: String = "",
    val battery: String = "",
    val engine: String = "",
    val power: String = "",
    val rated: String = "",
)

enum class VehicleField { NAME, YEAR, ODOMETER, ENERGY }

@HiltViewModel
class VehicleEditViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repository: LogRepository,
    val photos: PhotoStore,
    private val catalog: CarCatalog,
) : ViewModel() {
    private val id = saved.toRoute<VehicleEditRoute>().vehicleId
    val isNew = id == 0L
    private var original: VehicleEntity? = null
    private val store = FormStore(saved, VehicleForm.serializer(), VehicleForm())
    val form = store.form
    val errors = MutableStateFlow<Map<VehicleField, Int>>(emptyMap())

    val changed = store.changed
    val saving = MutableStateFlow(false)
    private val eventChannel = Channel<Event>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    sealed interface Event {
        data object Done : Event
        data object Deleted : Event
        data class Message(val text: Int) : Event
    }

    init {
        viewModelScope.launch {
            original = repository.vehicle(id)
            store.start(original?.toForm() ?: VehicleForm())
        }
    }

    fun update(change: (VehicleForm) -> VehicleForm) {
        store.update(change)
        errors.value = emptyMap()
    }

    /** Null until the catalog is opened. */
    val cars = MutableStateFlow<List<CarVariant>?>(null)

    fun loadCatalog() {
        if (cars.value == null) viewModelScope.launch { cars.value = catalog.load() }
    }

    fun pick(car: CarVariant) = update {
        it.copy(
            name = it.name.ifBlank { "${car.make} ${car.model}" },
            make = car.make,
            model = car.model,
            year = it.year.ifEmpty { if (car.firstYear == car.lastYear) car.firstYear.toString() else "" },
            // A gas system fitted later is not in the catalog.
            energyTypes = car.energyTypes + (it.energyTypes intersect setOf(EnergyType.LPG, EnergyType.CNG)),
            engine = car.engine,
            power = car.powerKw?.let(::horsepower)?.toString().orEmpty(),
            rated = car.ratedConsumptionMilli?.let { rated -> NumberFormatter.milliToInput(rated) }.orEmpty(),
        )
    }

    fun setPhoto(uri: Uri) {
        viewModelScope.launch {
            try {
                val name = photos.import(uri)
                discardUnsavedPhoto()
                update { it.copy(photo = name) }
            } catch (_: IOException) {
                eventChannel.send(Event.Message(R.string.photo_failed))
            }
        }
    }

    private fun discardUnsavedPhoto() {
        val current = form.value.photo ?: return
        if (current != original?.photoPath) photos.file(current).delete()
    }

    fun discard() {
        discardUnsavedPhoto()
        eventChannel.trySend(Event.Done)
    }

    fun noCamera() {
        eventChannel.trySend(Event.Message(R.string.no_camera))
    }

    fun removePhoto() {
        discardUnsavedPhoto()
        update { it.copy(photo = null) }
    }

    fun save() {
        val f = form.value
        val year = f.year.toIntOrNull()
        errors.value = buildMap {
            if (f.name.isBlank()) put(VehicleField.NAME, R.string.error_required)
            if (f.odometer.toIntOrNull() == null) put(VehicleField.ODOMETER, R.string.error_required)
            if (f.energyTypes.isEmpty()) put(VehicleField.ENERGY, R.string.error_energy)
            if (f.year.isNotEmpty() && (year == null || year !in 1900..LocalDate.now().year + 1)) {
                put(VehicleField.YEAR, R.string.error_year)
            }
        }
        if (errors.value.isNotEmpty() || saving.value) return
        saving.value = true
        viewModelScope.launch {
            val base = original
            repository.saveVehicle(
                VehicleEntity(
                    id = id,
                    name = f.name.trim(),
                    make = f.make.trim(),
                    model = f.model.trim(),
                    year = year,
                    plate = f.plate.trim().ifEmpty { null },
                    vin = f.vin.trim().ifEmpty { null },
                    photoPath = f.photo,
                    initialOdometer = f.odometer.toInt(),
                    energyTypes = f.energyTypes,
                    tankCapacityMilli = DecimalParser.parseMilli(f.tank),
                    lpgTankCapacityMilli = DecimalParser.parseMilli(f.lpgTank),
                    batteryCapacityMilli = DecimalParser.parseMilli(f.battery),
                    archived = base?.archived ?: false,
                    createdAt = base?.createdAt ?: Instant.now(),
                    engine = f.engine.trim().ifEmpty { null },
                    powerKw = f.power.toIntOrNull()?.takeIf { it > 0 }?.let(::kilowatts),
                    ratedConsumptionMilli = DecimalParser.parseMilli(f.rated)?.takeIf { it > 0 },
                ),
            )
            eventChannel.send(Event.Done)
        }
    }

    fun delete() {
        viewModelScope.launch {
            discardUnsavedPhoto()
            repository.deleteVehicle(id)
            eventChannel.send(Event.Deleted)
        }
    }

    private fun VehicleEntity.toForm() = VehicleForm(
        name, make, model, year?.toString().orEmpty(), plate.orEmpty(), vin.orEmpty(), photoPath,
        initialOdometer.toString(), energyTypes,
        tankCapacityMilli?.let { NumberFormatter.milliToInput(it) }.orEmpty(),
        lpgTankCapacityMilli?.let { NumberFormatter.milliToInput(it) }.orEmpty(),
        batteryCapacityMilli?.let { NumberFormatter.milliToInput(it) }.orEmpty(),
        engine.orEmpty(), powerKw?.let(::horsepower)?.toString().orEmpty(),
        ratedConsumptionMilli?.let { NumberFormatter.milliToInput(it) }.orEmpty(),
    )
}

@Composable
fun VehicleEditScreen(onDone: () -> Unit, onDeleted: () -> Unit, viewModel: VehicleEditViewModel = hiltViewModel()) {
    val form by viewModel.form
    val errors by viewModel.errors.collectAsStateWithLifecycle()
    val changed by viewModel.changed.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(Unit) {
        viewModel.events.collect {
            when (it) {
                VehicleEditViewModel.Event.Done -> onDone()
                VehicleEditViewModel.Event.Deleted -> onDeleted()
                is VehicleEditViewModel.Event.Message -> snackbar.showSnackbar(resources.getString(it.text))
            }
        }
    }
    val back = { if (changed) confirmDiscard = true else onDone() }
    BackHandler(enabled = changed) { confirmDiscard = true }

    var picking by rememberSaveable { mutableStateOf(false) }
    val cars by viewModel.cars.collectAsStateWithLifecycle()
    if (picking) {
        LaunchedEffect(Unit) { viewModel.loadCatalog() }
        CatalogPicker(
            cars.orEmpty(),
            onPick = {
                viewModel.pick(it)
                picking = false
            },
            onClose = { picking = false },
        )
        return
    }

    Scaffold(
        topBar = {
            BackTopBar(stringResource(if (viewModel.isNew) R.string.add_car else R.string.edit_car), back) {
                if (!viewModel.isNew) {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, stringResource(R.string.delete_car))
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button({ picking = true }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Icon(Icons.Filled.Search, null, Modifier.padding(end = 8.dp))
                Text(stringResource(R.string.catalog_open), style = MaterialTheme.typography.titleMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                CarPhoto(form.photo?.let(viewModel.photos::file), 96.dp)
                if (form.photo != null) {
                    IconButton(onClick = viewModel::removePhoto) {
                        Icon(Icons.Filled.Delete, stringResource(R.string.remove_photo))
                    }
                }
            }
            PhotoButtons(
                newCameraTarget = viewModel.photos::newCameraTarget,
                onPicked = { viewModel.setPhoto(it.first()) },
                onNoCamera = { viewModel.noCamera() },
                multiple = false,
            )
            TextInput(
                form.name, { v -> viewModel.update { it.copy(name = v) } }, stringResource(R.string.car_name),
                error = errors[VehicleField.NAME], hint = stringResource(R.string.car_name_hint),
            )
            NumberInput(
                form.odometer, { v -> viewModel.update { it.copy(odometer = v) } },
                stringResource(R.string.initial_odometer), suffix = stringResource(R.string.unit_km),
                error = errors[VehicleField.ODOMETER], hint = stringResource(R.string.initial_odometer_hint),
            )
            Text(stringResource(R.string.energy_types), style = MaterialTheme.typography.titleSmall)
            ChipChoice(
                EnergyType.entries, { it in form.energyTypes }, { stringResource(it.label) },
                { type ->
                    viewModel.update {
                        it.copy(energyTypes = if (type in it.energyTypes) it.energyTypes - type else it.energyTypes + type)
                    }
                },
            )
            Text(
                stringResource(errors[VehicleField.ENERGY] ?: R.string.energy_types_hint),
                style = MaterialTheme.typography.bodySmall,
                color = if (VehicleField.ENERGY in errors) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextInput(form.make, { v -> viewModel.update { it.copy(make = v) } }, stringResource(R.string.make))
            TextInput(form.model, { v -> viewModel.update { it.copy(model = v) } }, stringResource(R.string.model))
            TextInput(form.engine, { v -> viewModel.update { it.copy(engine = v) } }, stringResource(R.string.engine))
            NumberInput(
                form.power, { v -> viewModel.update { it.copy(power = v) } }, stringResource(R.string.power),
                suffix = stringResource(R.string.unit_hp), maxDigits = 4,
            )
            NumberInput(
                form.rated, { v -> viewModel.update { it.copy(rated = v) } }, stringResource(R.string.rated_consumption),
                decimal = true,
                suffix = form.energyTypes.minOrNull()?.let { stringResource(it.per100, "").trim() },
            )
            NumberInput(
                form.year, { v -> viewModel.update { it.copy(year = v) } }, stringResource(R.string.year),
                error = errors[VehicleField.YEAR], maxDigits = 4,
            )
            TextInput(
                form.plate, { v -> viewModel.update { it.copy(plate = v) } }, stringResource(R.string.plate),
                capitalization = KeyboardCapitalization.Characters,
            )
            TextInput(
                form.vin, { v -> viewModel.update { it.copy(vin = v) } }, stringResource(R.string.vin),
                capitalization = KeyboardCapitalization.Characters,
            )
            if (form.energyTypes.any { it == EnergyType.PETROL || it == EnergyType.DIESEL }) {
                NumberInput(
                    form.tank, { v -> viewModel.update { it.copy(tank = v) } }, stringResource(R.string.tank_capacity),
                    decimal = true, suffix = stringResource(R.string.unit_litre),
                )
            }
            if (EnergyType.LPG in form.energyTypes) {
                NumberInput(
                    form.lpgTank, { v -> viewModel.update { it.copy(lpgTank = v) } },
                    stringResource(R.string.lpg_tank_capacity), decimal = true,
                    suffix = stringResource(R.string.unit_litre),
                )
            }
            if (EnergyType.ELECTRIC in form.energyTypes) {
                NumberInput(
                    form.battery, { v -> viewModel.update { it.copy(battery = v) } },
                    stringResource(R.string.battery_capacity), decimal = true,
                    suffix = stringResource(R.string.unit_kwh),
                )
            }
            if (errors.isNotEmpty()) {
                Text(stringResource(R.string.fix_errors), color = MaterialTheme.colorScheme.error)
            }
            Button(viewModel::save, Modifier.fillMaxWidth(), enabled = !saving) { Text(stringResource(R.string.save)) }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            stringResource(R.string.delete_car), stringResource(R.string.delete_car_text, form.name),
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
