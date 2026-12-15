package com.kzhechev.locauto.ui.obd

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.format.NumberFormatter
import com.kzhechev.locauto.core.obd.CarSilentException
import com.kzhechev.locauto.core.obd.ObdData
import com.kzhechev.locauto.core.obd.ObdOdometer
import com.kzhechev.locauto.core.obd.ObdSession
import com.kzhechev.locauto.core.obd.ObdStep
import com.kzhechev.locauto.data.db.ObdReadingEntity
import com.kzhechev.locauto.data.obd.ObdAdapter
import com.kzhechev.locauto.data.obd.ObdAdapters
import com.kzhechev.locauto.data.repo.LogRepository
import com.kzhechev.locauto.data.repo.SettingsRepository
import com.kzhechev.locauto.ui.ObdRoute
import com.kzhechev.locauto.ui.common.BackTopBar
import com.kzhechev.locauto.ui.common.LabelValue
import com.kzhechev.locauto.ui.common.NumberInput
import com.kzhechev.locauto.ui.common.Panel
import com.kzhechev.locauto.ui.common.PanelBox
import com.kzhechev.locauto.ui.common.SectionCard
import com.kzhechev.locauto.ui.common.kmText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Instant
import javax.inject.Inject

enum class OdometerSource { CAR, ESTIMATE, UNKNOWN }

sealed interface ObdState {
    data object Idle : ObdState
    data class Working(val step: ObdStep) : ObdState
    data class Failed(val title: Int, val hint: Int) : ObdState
    data class Read(val data: ObdData, val takenAt: Instant, val source: OdometerSource) : ObdState
}

@HiltViewModel
class ObdViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repository: LogRepository,
    private val settings: SettingsRepository,
    private val adapters: ObdAdapters,
) : ViewModel() {
    private val vehicleId = saved.toRoute<ObdRoute>().vehicleId
    val state = MutableStateFlow<ObdState>(ObdState.Idle)
    val allowed = MutableStateFlow(adapters.allowed())
    val enabled = MutableStateFlow(adapters.enabled())
    val devices = MutableStateFlow<List<ObdAdapter>>(emptyList())
    val selected = MutableStateFlow<String?>(null)
    val currentOdometer = MutableStateFlow(0)

    /** Compose state, so fast typing is never overtaken. */
    var odometer by mutableStateOf("")
    private val doneChannel = Channel<Unit>(Channel.BUFFERED)
    val done = doneChannel.receiveAsFlow()
    private var job: Job? = null
    private var saving = false

    /** Bluetooth and pairing are changed outside the app, so look again every time it comes back. */
    fun refresh() {
        allowed.value = adapters.allowed()
        enabled.value = adapters.enabled()
        devices.value = adapters.paired()
        viewModelScope.launch {
            val list = devices.value
            val last = settings.settings.first().obdAdapter
            if (list.none { it.address == selected.value }) {
                selected.value = list.find { it.address == last }?.address
                    ?: list.filter { it.looksRight }.singleOrNull()?.address
            }
        }
    }

    fun sync() {
        val address = selected.value ?: return
        if (job?.isActive == true) return
        state.value = ObdState.Working(ObdStep.CONNECTING)
        job = viewModelScope.launch {
            state.value = try {
                val data = adapters.connect(address).use { link ->
                    ObdSession(link).read { state.value = ObdState.Working(it) }
                }
                settings.setObdAdapter(address)
                prepare(data)
            } catch (_: CarSilentException) {
                ObdState.Failed(R.string.obd_car_silent, R.string.obd_car_silent_hint)
            } catch (_: IOException) {
                ObdState.Failed(R.string.obd_no_connection, R.string.obd_no_connection_hint)
            } catch (_: SecurityException) {
                allowed.value = adapters.allowed()
                ObdState.Idle
            }
        }
    }

    private suspend fun prepare(data: ObdData): ObdState {
        val current = repository.car(vehicleId)?.currentOdometer ?: 0
        val base = repository.lastObdReadingWithOdometer(vehicleId)
        // An estimate below what is already logged is out of date, for example after a later fuel entry.
        val estimate = ObdOdometer.estimate(data, base?.odometer, base?.kmSinceCleared)
            ?.takeIf { data.odometerKm != null || it >= current }
        currentOdometer.value = current
        odometer = (estimate ?: current).toString()
        return ObdState.Read(
            data, Instant.now(),
            when {
                data.odometerKm != null -> OdometerSource.CAR
                estimate != null -> OdometerSource.ESTIMATE
                else -> OdometerSource.UNKNOWN
            },
        )
    }

    fun cancel() {
        job?.cancel()
        state.value = ObdState.Idle
    }

    fun save() {
        val read = state.value as? ObdState.Read ?: return
        if (saving) return
        saving = true
        viewModelScope.launch {
            val data = read.data
            repository.saveObdReading(
                ObdReadingEntity(
                    vehicleId = vehicleId, takenAt = read.takenAt, odometer = odometer.toIntOrNull(),
                    kmSinceCleared = data.kmSinceCleared, kmWithWarningLight = data.kmWithWarningLight,
                    warningLight = data.warningLight, faultCodes = data.faultCodes?.joinToString(" "),
                    pendingCodes = data.pendingCodes?.joinToString(" "), voltageMilli = data.voltageMilli,
                    coolantC = data.coolantC, oilC = data.oilC, ambientC = data.ambientC,
                    fuelPercent = data.fuelPercent,
                ),
                data.vin,
            )
            doneChannel.send(Unit)
        }
    }
}

@Composable
fun ObdScreen(onDone: () -> Unit, viewModel: ObdViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val allowed by viewModel.allowed.collectAsStateWithLifecycle()
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.done.collect { onDone() } }
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.refresh() }
    val turnOn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { viewModel.refresh() }

    Scaffold(topBar = { BackTopBar(stringResource(R.string.obd_title), onDone) }) { padding ->
        Column(
            Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                !allowed -> SectionCard(stringResource(R.string.obd_permission_title)) {
                    Text(stringResource(R.string.obd_permission_text))
                    Button({ if (Build.VERSION.SDK_INT >= 31) permission.launch(Manifest.permission.BLUETOOTH_CONNECT) }) {
                        Text(stringResource(R.string.allow))
                    }
                }
                !enabled -> SectionCard(stringResource(R.string.obd_bluetooth_off)) {
                    Button({
                        try {
                            turnOn.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                        } catch (_: ActivityNotFoundException) {
                            // A device without Bluetooth has nothing to turn on.
                        }
                    }) { Text(stringResource(R.string.obd_turn_on)) }
                }
                else -> when (val current = state) {
                    is ObdState.Read -> ReadContent(current, viewModel)
                    else -> ConnectContent(current, viewModel) {
                        try {
                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                        } catch (_: ActivityNotFoundException) {
                            // Nothing to open; the text already says what to do.
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectContent(state: ObdState, viewModel: ObdViewModel, onPair: () -> Unit) {
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val working = state as? ObdState.Working
    PanelBox(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (working != null) {
                CircularProgressIndicator(Modifier.size(72.dp), color = Panel.glow, trackColor = Panel.track, strokeWidth = 7.dp)
            } else {
                Icon(Icons.Filled.Sync, null, Modifier.size(72.dp), tint = Panel.glow)
            }
            Text(
                stringResource(
                    when (working?.step) {
                        null -> R.string.obd_ready
                        ObdStep.CONNECTING -> R.string.obd_connecting
                        ObdStep.STARTING -> R.string.obd_starting
                        ObdStep.READING -> R.string.obd_reading
                        ObdStep.FAULTS -> R.string.obd_faults
                    },
                ),
                color = Panel.text, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
            )
            if (working != null) {
                TextButton(viewModel::cancel) { Text(stringResource(R.string.cancel), color = Panel.glow) }
            } else {
                Button(viewModel::sync, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = selected != null) {
                    Text(stringResource(R.string.obd_sync), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
    if (state is ObdState.Failed) {
        SectionCard(stringResource(state.title)) { Text(stringResource(state.hint)) }
    }
    if (working == null) {
        SectionCard(stringResource(R.string.obd_adapter)) {
            if (devices.isEmpty()) Text(stringResource(R.string.obd_no_devices))
            devices.forEach { device ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(device.address == selected, role = Role.RadioButton) {
                            viewModel.selected.value = device.address
                        },
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    RadioButton(device.address == selected, null)
                    Text(device.name, style = MaterialTheme.typography.bodyLarge)
                }
            }
            OutlinedButton(onPair) { Text(stringResource(R.string.obd_pair)) }
            Text(
                stringResource(R.string.obd_pair_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ReadContent(read: ObdState.Read, viewModel: ObdViewModel) {
    val res = LocalResources.current
    val data = read.data
    val current by viewModel.currentOdometer.collectAsStateWithLifecycle()
    val typed = viewModel.odometer.toIntOrNull()
    SectionCard(stringResource(R.string.odometer)) {
        Text(
            stringResource(
                when (read.source) {
                    OdometerSource.CAR -> R.string.obd_odometer_car
                    OdometerSource.ESTIMATE -> R.string.obd_odometer_estimate
                    OdometerSource.UNKNOWN ->
                        if (data.kmSinceCleared != null) R.string.obd_odometer_first else R.string.obd_odometer_none
                },
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        NumberInput(
            viewModel.odometer, { viewModel.odometer = it }, stringResource(R.string.odometer),
            suffix = stringResource(R.string.unit_km),
            error = when {
                typed == null -> R.string.error_required
                typed < current -> R.string.obd_odometer_lower
                else -> null
            },
            hint = stringResource(R.string.odometer_hint, kmText(res, current)),
        )
    }
    FaultCard(data.warningLight, data.faultCodes, data.pendingCodes)
    SectionCard(stringResource(R.string.obd_values)) { ObdValues(data) }
    Button(viewModel::save, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = typed != null) {
        Text(stringResource(R.string.save), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun FaultCard(warningLight: Boolean?, faults: List<String>?, pending: List<String>?) {
    if (warningLight == null && faults == null && pending == null) return
    val bad = warningLight == true || !faults.isNullOrEmpty()
    SectionCard(stringResource(R.string.obd_fault_codes)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (bad) Icons.Filled.Error else Icons.Filled.CheckCircle, null,
                tint = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(
                    when {
                        warningLight == true -> R.string.obd_light_on
                        bad -> R.string.obd_codes_stored
                        faults == null -> R.string.obd_codes_unknown
                        else -> R.string.obd_codes_none
                    },
                ),
            )
        }
        SelectionContainer {
            Column {
                if (!faults.isNullOrEmpty()) {
                    Text(faults.joinToString("  "), style = MaterialTheme.typography.titleLarge)
                }
                if (!pending.isNullOrEmpty()) {
                    Text(stringResource(R.string.obd_pending, pending.joinToString("  ")))
                }
            }
        }
        if (!faults.isNullOrEmpty()) {
            Text(
                stringResource(R.string.obd_codes_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ObdValues(data: ObdData) {
    val res = LocalResources.current
    fun degrees(value: Int) = res.getString(R.string.degrees, value)
    val rows = listOfNotNull(
        data.vin?.let { R.string.vin to it },
        data.voltageMilli?.let { R.string.obd_voltage to res.getString(R.string.volts, NumberFormatter.fixed(it / 1000.0, 1)) },
        data.fuelPercent?.let { R.string.obd_fuel_level to "$it%" },
        data.coolantC?.let { R.string.obd_coolant to degrees(it) },
        data.oilC?.let { R.string.obd_oil to degrees(it) },
        data.ambientC?.let { R.string.obd_ambient to degrees(it) },
        data.kmSinceCleared?.let { R.string.obd_since_cleared to kmText(res, it) },
        data.kmWithWarningLight?.takeIf { it > 0 }?.let { R.string.obd_with_light to kmText(res, it) },
    )
    if (rows.isEmpty()) Text(stringResource(R.string.obd_no_values))
    rows.forEach { (label, value) -> LabelValue(stringResource(label), value) }
}
