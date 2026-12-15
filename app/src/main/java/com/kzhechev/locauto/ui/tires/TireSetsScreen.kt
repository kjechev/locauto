package com.kzhechev.locauto.ui.tires

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.TireRepair
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.model.TireSeason
import com.kzhechev.locauto.data.db.TireSetEntity
import com.kzhechev.locauto.data.repo.LogRepository
import com.kzhechev.locauto.ui.TireSetsRoute
import com.kzhechev.locauto.ui.common.BackTopBar
import com.kzhechev.locauto.ui.common.ChipChoice
import com.kzhechev.locauto.ui.common.ConfirmDialog
import com.kzhechev.locauto.ui.common.EmptyState
import com.kzhechev.locauto.ui.common.NumberInput
import com.kzhechev.locauto.ui.common.SwitchRow
import com.kzhechev.locauto.ui.common.TextInput
import com.kzhechev.locauto.ui.common.kmText
import com.kzhechev.locauto.ui.common.label
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TireSetsViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repository: LogRepository,
) : ViewModel() {
    val vehicleId = saved.toRoute<TireSetsRoute>().vehicleId
    val car = repository.observeCar(vehicleId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun save(set: TireSetEntity) {
        viewModelScope.launch { repository.saveTireSet(set) }
    }

    fun delete(set: TireSetEntity) {
        viewModelScope.launch { repository.deleteTireSet(set.id) }
    }
}

@Composable
fun TireSetsScreen(onBack: () -> Unit, viewModel: TireSetsViewModel = hiltViewModel()) {
    val car by viewModel.car.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<TireSetEntity?>(null) }
    var deleting by remember { mutableStateOf<TireSetEntity?>(null) }
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.tire_sets), onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editing = TireSetEntity(vehicleId = viewModel.vehicleId, name = "", season = TireSeason.SUMMER)
                },
                icon = { Icon(Icons.Filled.Add, stringResource(R.string.add_tire_set)) }, // The button hides its text from TalkBack.
                text = { Text(stringResource(R.string.add_tire_set)) },
            )
        },
    ) { padding ->
        val snapshot = car ?: return@Scaffold
        if (snapshot.tireSets.isEmpty()) {
            EmptyState(
                Icons.Filled.TireRepair, stringResource(R.string.tire_sets_empty),
                stringResource(R.string.tire_sets_empty_hint), Modifier.padding(padding),
            )
            return@Scaffold
        }
        val usage = snapshot.tireUsage
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(snapshot.tireSets, key = { it.id }) { set ->
                Card(onClick = { editing = set }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(set.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOfNotNull(
                                stringResource(set.season.label), set.brand, set.size, set.dotYear?.let { "DOT $it" },
                            ).joinToString(" · "),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            stringResource(
                                R.string.km_on_set, kmText(LocalResources.current, usage.kmBySet[set.id] ?: 0),
                            ),
                        )
                        if (usage.mountedSetId == set.id) {
                            Text(stringResource(R.string.mounted_now), color = MaterialTheme.colorScheme.primary)
                        }
                        if (!set.active) Text(stringResource(R.string.tire_set_inactive))
                    }
                }
            }
        }
    }

    editing?.let { set ->
        TireSetDialog(
            set,
            onSave = {
                viewModel.save(it)
                editing = null
            },
            onDelete = {
                deleting = set
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
    deleting?.let { set ->
        ConfirmDialog(
            stringResource(R.string.delete_tire_set), stringResource(R.string.delete_tire_set_text, set.name),
            stringResource(R.string.delete),
            onConfirm = {
                viewModel.delete(set)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun TireSetDialog(
    set: TireSetEntity,
    onSave: (TireSetEntity) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var edited by remember(set) { mutableStateOf(set) }
    var year by remember(set) { mutableStateOf(set.dotYear?.toString().orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (set.id == 0L) R.string.add_tire_set else R.string.edit_tire_set)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                TextInput(edited.name, { edited = edited.copy(name = it) }, stringResource(R.string.name))
                ChipChoice(
                    TireSeason.entries, { it == edited.season }, { stringResource(it.label) },
                    { edited = edited.copy(season = it) },
                )
                TextInput(edited.brand.orEmpty(), { edited = edited.copy(brand = it) }, stringResource(R.string.tire_brand))
                TextInput(
                    edited.size.orEmpty(), { edited = edited.copy(size = it) }, stringResource(R.string.tire_size),
                    hint = "205/55 R16",
                )
                NumberInput(year, { year = it }, stringResource(R.string.dot_year), maxDigits = 4)
                SwitchRow(stringResource(R.string.tire_set_active), edited.active, { edited = edited.copy(active = it) })
                if (set.id != 0L) {
                    TextButton(onDelete) {
                        Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                {
                    onSave(
                        edited.copy(
                            name = edited.name.trim(),
                            brand = edited.brand?.trim()?.ifEmpty { null },
                            size = edited.size?.trim()?.ifEmpty { null },
                            dotYear = year.toIntOrNull(),
                        ),
                    )
                },
                enabled = edited.name.isNotBlank(),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
