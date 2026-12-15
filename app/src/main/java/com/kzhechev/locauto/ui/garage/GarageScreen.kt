package com.kzhechev.locauto.ui.garage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.calc.OdometerCalculator
import com.kzhechev.locauto.core.calc.ReminderStatus
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.db.VehicleEntity
import com.kzhechev.locauto.data.repo.LogRepository
import com.kzhechev.locauto.data.repo.PhotoStore
import com.kzhechev.locauto.data.repo.status
import com.kzhechev.locauto.ui.common.EmptyState
import com.kzhechev.locauto.ui.common.OdometerDigits
import com.kzhechev.locauto.ui.common.Panel
import com.kzhechev.locauto.ui.common.PanelBox
import com.kzhechev.locauto.ui.common.ReminderBadge
import com.kzhechev.locauto.ui.common.kmText
import com.kzhechev.locauto.ui.common.reminderStatusText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import javax.inject.Inject

data class GarageItem(
    val vehicle: VehicleEntity,
    val photo: File?,
    val odometer: Int,
    val nextReminder: Pair<ReminderEntity, ReminderStatus>?,
)

@HiltViewModel
class GarageViewModel @Inject constructor(
    private val repository: LogRepository,
    photos: PhotoStore,
) : ViewModel() {
    /** Null while loading. */
    val cars: StateFlow<List<GarageItem>?> = repository.observeGarage().map { cars ->
        val today = LocalDate.now()
        cars.map { car ->
            GarageItem(
                car.vehicle,
                car.vehicle.photoPath?.let(photos::file),
                OdometerCalculator.current(car.vehicle.initialOdometer, car.readings),
                car.reminders.filter { it.enabled }
                    .map { it to it.status(car.vehicle, car.readings, today) }
                    .minWithOrNull(compareBy({ it.second.state }, { it.second.urgencyDays })),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setArchived(id: Long, archived: Boolean) {
        viewModelScope.launch { repository.setArchived(id, archived) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GarageScreen(
    onOpenCar: (Long) -> Unit,
    onAddCar: () -> Unit,
    onSettings: () -> Unit,
    viewModel: GarageViewModel = hiltViewModel(),
) {
    val cars by viewModel.cars.collectAsStateWithLifecycle()
    var showArchived by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.garage), fontStyle = FontStyle.Italic) },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Filled.Settings, stringResource(R.string.settings))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddCar,
                icon = { Icon(Icons.Filled.Add, stringResource(R.string.add_car)) }, // The button hides its text from TalkBack.
                text = { Text(stringResource(R.string.add_car)) },
                containerColor = MaterialTheme.colorScheme.primary,
            )
        },
    ) { padding ->
        val all = cars ?: return@Scaffold
        if (all.isEmpty()) {
            EmptyState(
                Icons.Filled.DirectionsCar, stringResource(R.string.garage_empty),
                stringResource(R.string.garage_empty_hint), Modifier.padding(padding),
            )
            return@Scaffold
        }
        val (archived, active) = all.partition { it.vehicle.archived }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(active, key = { it.vehicle.id }) { CarCard(it, onOpenCar, viewModel::setArchived) }
            if (archived.isNotEmpty()) {
                item {
                    TextButton(onClick = { showArchived = !showArchived }) {
                        Text(
                            stringResource(
                                if (showArchived) R.string.hide_archived else R.string.show_archived, archived.size,
                            ),
                        )
                    }
                }
                if (showArchived) {
                    items(archived, key = { it.vehicle.id }) { CarCard(it, onOpenCar, viewModel::setArchived) }
                }
            }
        }
    }
}

@Composable
private fun CarCard(item: GarageItem, onOpen: (Long) -> Unit, onArchive: (Long, Boolean) -> Unit) {
    val car = item.vehicle
    val res = LocalResources.current
    Card(onClick = { onOpen(car.id) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        PanelBox(Modifier.fillMaxWidth(), item.photo) {
            if (item.photo == null) {
                Icon(
                    Icons.Filled.DirectionsCar, null,
                    Modifier.align(Alignment.BottomEnd).padding(end = 12.dp).size(112.dp), tint = Panel.glow.copy(alpha = 0.22f),
                )
            }
            Column(
                Modifier.fillMaxWidth().heightIn(min = 148.dp).padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.padding(end = 40.dp, bottom = 16.dp)) {
                    Text(
                        car.name, color = Panel.text, style = MaterialTheme.typography.headlineMedium,
                        fontStyle = FontStyle.Italic,
                    )
                    val details = listOf("${car.make} ${car.model}".trim(), car.engine.orEmpty(), car.plate.orEmpty())
                        .filter { it.isNotBlank() && it != car.name }.joinToString(" · ")
                    if (details.isNotEmpty()) Text(details, color = Panel.dim)
                }
                OdometerDigits(item.odometer, kmText(res, item.odometer), small = true)
            }
            Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                var menu by remember { mutableStateOf(false) }
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, stringResource(R.string.more_for, car.name), tint = Panel.text)
                }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (car.archived) R.string.unarchive else R.string.archive)) },
                        onClick = {
                            menu = false
                            onArchive(car.id, !car.archived)
                        },
                    )
                }
            }
        }
        item.nextReminder?.let { (reminder, status) ->
            ReminderBadge(
                status.state, "${reminder.title}: ${reminderStatusText(res, status)}", Modifier.padding(16.dp, 12.dp),
            )
        }
    }
}

@Composable
fun CarPhoto(photo: File?, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.DirectionsCar, null, Modifier.size(size / 2),
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        // Drawn over the icon, which stays visible if the file is missing.
        if (photo != null) {
            AsyncImage(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}
