package com.kzhechev.locauto.ui.car

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import com.kzhechev.locauto.ui.common.BackTopBar

private enum class CarTab(val label: Int) {
    DASHBOARD(R.string.tab_dashboard),
    HISTORY(R.string.tab_history),
    STATS(R.string.tab_stats),
    REMINDERS(R.string.tab_reminders),
}

@Composable
fun CarScreen(
    onBack: () -> Unit,
    onEditCar: (Long) -> Unit,
    onTireSets: (Long) -> Unit,
    onObd: (Long) -> Unit,
    onAddEntry: (Long, EntryType?, ServiceItemKind?, ExpenseCategory?) -> Unit,
    onEditEntry: (Long, Long) -> Unit,
    onAddReminder: (Long, String) -> Unit,
    onEditReminder: (Long, Long) -> Unit,
    viewModel: CarViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lastObd by viewModel.lastObd.collectAsStateWithLifecycle()
    val id = viewModel.route.vehicleId
    var tab by rememberSaveable { mutableIntStateOf(viewModel.route.tab) }
    var pickTemplate by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state) { if (state is CarState.Gone) onBack() }
    val car = (state as? CarState.Loaded)?.car

    Scaffold(
        topBar = {
            BackTopBar(car?.vehicle?.name.orEmpty(), onBack) {
                IconButton(onClick = { onEditCar(id) }) {
                    Icon(Icons.Filled.Edit, stringResource(R.string.edit_car))
                }
            }
        },
        bottomBar = {
            NavigationBar {
                CarTab.entries.forEachIndexed { index, item ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = {
                            Icon(
                                when (item) {
                                    CarTab.DASHBOARD -> Icons.Filled.Dashboard
                                    CarTab.HISTORY -> Icons.Filled.History
                                    CarTab.STATS -> Icons.Filled.BarChart
                                    CarTab.REMINDERS -> Icons.Filled.Notifications
                                },
                                null,
                            )
                        },
                        label = { Text(stringResource(item.label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        },
        floatingActionButton = {
            when (CarTab.entries[tab]) {
                CarTab.DASHBOARD, CarTab.HISTORY -> ExtendedFloatingActionButton(
                    onClick = { onAddEntry(id, null, null, null) },
                    icon = { Icon(Icons.Filled.Add, stringResource(R.string.add_entry)) }, // The button hides its text from TalkBack.
                    text = { Text(stringResource(R.string.add_entry)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                )
                CarTab.REMINDERS -> ExtendedFloatingActionButton(
                    onClick = { pickTemplate = true },
                    icon = { Icon(Icons.Filled.Add, stringResource(R.string.add_reminder)) }, // The button hides its text from TalkBack.
                    text = { Text(stringResource(R.string.add_reminder)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                )
                CarTab.STATS -> Unit
            }
        },
    ) { padding ->
        if (car == null) return@Scaffold
        val modifier = Modifier.padding(padding)
        rememberSaveableStateHolder().SaveableStateProvider(tab) {
            when (CarTab.entries[tab]) {
                CarTab.DASHBOARD -> DashboardTab(
                    car, car.vehicle.photoPath?.let(viewModel.photos::file), lastObd,
                    onAddEntry = { onAddEntry(id, it, null, null) },
                    onObd = { onObd(id) },
                    onTireSets = { onTireSets(id) },
                    onReminders = { tab = CarTab.REMINDERS.ordinal },
                    modifier,
                )
                CarTab.HISTORY -> HistoryTab(car, { onEditEntry(id, it) }, modifier)
                CarTab.STATS -> StatsTab(car, modifier)
                CarTab.REMINDERS -> RemindersTab(
                    car, viewModel,
                    onEdit = { onEditReminder(id, it) },
                    onAddEntry = { type, item, category -> onAddEntry(id, type, item, category) },
                    modifier,
                )
            }
        }
        if (pickTemplate) {
            TemplateSheet(
                car,
                onPick = {
                    pickTemplate = false
                    onAddReminder(id, it?.name.orEmpty())
                },
                onDismiss = { pickTemplate = false },
            )
        }
    }
}
