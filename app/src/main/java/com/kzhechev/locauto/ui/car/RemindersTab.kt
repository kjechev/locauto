package com.kzhechev.locauto.ui.car

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.calc.ReminderStatus
import com.kzhechev.locauto.core.format.DateFormatter
import com.kzhechev.locauto.core.model.EnergyType
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.repo.CarSnapshot
import com.kzhechev.locauto.data.repo.isSnoozed
import com.kzhechev.locauto.ui.MainActivity
import com.kzhechev.locauto.ui.common.EmptyState
import com.kzhechev.locauto.ui.common.ReminderBadge
import com.kzhechev.locauto.ui.common.kmText
import com.kzhechev.locauto.ui.common.reminderStatusText
import com.kzhechev.locauto.ui.reminder.ReminderTemplate
import java.time.LocalDate

@Composable
fun RemindersTab(
    car: CarSnapshot,
    viewModel: CarViewModel,
    onEdit: (Long) -> Unit,
    onAddEntry: (EntryType, ServiceItemKind?, ExpenseCategory?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = LocalDate.now()
    var done by remember { mutableStateOf<ReminderEntity?>(null) }
    var snooze by remember { mutableStateOf<ReminderEntity?>(null) }

    val action by viewModel.pendingAction.collectAsStateWithLifecycle()
    LaunchedEffect(action) {
        if (action == null) return@LaunchedEffect
        val reminder = car.reminders.find { it.id == viewModel.route.reminderId }
        viewModel.actionHandled()
        if (reminder == null) return@LaunchedEffect
        when (action) {
            MainActivity.ACTION_SNOOZE -> snooze = reminder
            MainActivity.ACTION_DONE -> when {
                reminder.linkedServiceItem != null ->
                    onAddEntry(EntryType.SERVICE, reminder.linkedServiceItem, null)
                reminder.linkedExpenseCategory != null ->
                    onAddEntry(EntryType.EXPENSE, null, reminder.linkedExpenseCategory)
                else -> done = reminder
            }
        }
    }

    if (car.reminders.isEmpty()) {
        EmptyState(
            Icons.Filled.NotificationsNone, stringResource(R.string.reminders_empty),
            stringResource(R.string.reminders_empty_hint), modifier,
        )
    } else {
        LazyColumn(
            modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(car.reminderStatuses(today), key = { it.first.id }) { (reminder, status) ->
                ReminderCard(
                    reminder, status, reminder.isSnoozed(today, car.currentOdometer),
                    onEdit = { onEdit(reminder.id) }, onDone = { done = reminder }, onSnooze = { snooze = reminder },
                )
            }
        }
    }

    done?.let { reminder ->
        DoneDialog(
            reminder, car.currentOdometer,
            onMark = {
                viewModel.markDone(reminder, car.currentOdometer)
                done = null
            },
            onAddEntry = {
                done = null
                if (reminder.linkedServiceItem != null) onAddEntry(EntryType.SERVICE, reminder.linkedServiceItem, null)
                else onAddEntry(EntryType.EXPENSE, null, reminder.linkedExpenseCategory)
            },
            onDismiss = { done = null },
        )
    }
    snooze?.let { reminder ->
        SnoozeDialog(
            withKm = reminder.dueOdometer != null,
            onDays = {
                viewModel.snoozeDays(reminder, it)
                snooze = null
            },
            onKm = {
                viewModel.snoozeKm(reminder, car.currentOdometer, it)
                snooze = null
            },
            onDismiss = { snooze = null },
        )
    }
}

@Composable
private fun ReminderCard(
    reminder: ReminderEntity,
    status: ReminderStatus,
    snoozed: Boolean,
    onEdit: () -> Unit,
    onDone: () -> Unit,
    onSnooze: () -> Unit,
) {
    val res = LocalResources.current
    Card(onClick = onEdit, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(reminder.title, style = MaterialTheme.typography.titleMedium)
            if (!reminder.enabled) {
                Text(stringResource(R.string.reminder_off), color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            ReminderBadge(status.state, reminderStatusText(res, status))
            val due = listOfNotNull(
                reminder.dueDate?.let { DateFormatter.format(it) }, reminder.dueOdometer?.let { kmText(res, it) },
            )
            if (due.isNotEmpty()) {
                Text(
                    stringResource(R.string.due_at, due.joinToString(" / ")),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            status.estimatedDate?.let {
                Text(
                    stringResource(R.string.estimated_at, DateFormatter.format(it)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (snoozed) Text(stringResource(R.string.snoozed), fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onDone) { Text(stringResource(R.string.action_done)) }
                TextButton(onSnooze) { Text(stringResource(R.string.action_snooze)) }
            }
        }
    }
}

@Composable
private fun DoneDialog(
    reminder: ReminderEntity,
    odometer: Int,
    onMark: () -> Unit,
    onAddEntry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val linked = reminder.linkedServiceItem != null || reminder.linkedExpenseCategory != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(reminder.title) },
        text = {
            Text(
                stringResource(
                    if (linked) R.string.done_linked_text else R.string.done_text,
                    kmText(LocalResources.current, odometer),
                ),
            )
        },
        confirmButton = {
            if (linked) TextButton(onAddEntry) { Text(stringResource(R.string.add_entry)) }
            else TextButton(onMark) { Text(stringResource(R.string.action_done)) }
        },
        dismissButton = {
            if (linked) TextButton(onMark) { Text(stringResource(R.string.just_mark_done)) }
            else TextButton(onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun SnoozeDialog(withKm: Boolean, onDays: (Long) -> Unit, onKm: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_snooze)) },
        text = {
            Column {
                TextButton({ onDays(1) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.snooze_day)) }
                TextButton({ onDays(7) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.snooze_week)) }
                if (withKm) {
                    TextButton({ onKm(500) }, Modifier.fillMaxWidth()) { Text(kmText(LocalResources.current, 500)) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Null means a custom reminder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplateSheet(car: CarSnapshot, onPick: (ReminderTemplate?) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss) {
        LazyColumn {
            item {
                ListItem(
                    headlineContent = {
                        Text(stringResource(R.string.custom_reminder), fontWeight = FontWeight.Medium)
                    },
                    modifier = Modifier.clickable { onPick(null) },
                )
            }
            items(ReminderTemplate.entries.filter { !it.lpgOnly || EnergyType.LPG in car.vehicle.energyTypes }) {
                ListItem(
                    headlineContent = { Text(stringResource(it.title)) },
                    modifier = Modifier.clickable { onPick(it) },
                )
            }
        }
    }
}
