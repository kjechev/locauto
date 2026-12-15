package com.kzhechev.locauto.ui.car

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.calc.CostCalculator
import com.kzhechev.locauto.core.calc.DateRange
import com.kzhechev.locauto.core.calc.ReminderState
import com.kzhechev.locauto.core.format.MoneyFormatter
import com.kzhechev.locauto.core.format.NumberFormatter
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.data.repo.CarSnapshot
import com.kzhechev.locauto.ui.common.LabelValue
import com.kzhechev.locauto.ui.common.ReminderBadge
import com.kzhechev.locauto.ui.common.SectionCard
import com.kzhechev.locauto.ui.common.icon
import com.kzhechev.locauto.ui.common.kmText
import com.kzhechev.locauto.ui.common.label
import com.kzhechev.locauto.ui.common.per100
import com.kzhechev.locauto.ui.common.reminderStatusText
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToLong

@Composable
fun DashboardTab(
    car: CarSnapshot,
    onAddEntry: (EntryType) -> Unit,
    onTireSets: () -> Unit,
    onReminders: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val res = LocalResources.current
    val today = LocalDate.now()
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = 80.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.current_odometer), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(kmText(res, car.currentOdometer), style = MaterialTheme.typography.displaySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(EntryType.FUEL, EntryType.SERVICE, EntryType.EXPENSE, EntryType.ODOMETER).forEach { type ->
                FilledTonalButton({ onAddEntry(type) }) {
                    Icon(type.icon, null, Modifier.padding(end = 8.dp).size(18.dp))
                    Text(stringResource(type.label))
                }
            }
        }

        val urgent = car.reminderStatuses(today).filter { (reminder, status) ->
            reminder.enabled && status.state != ReminderState.OK
        }
        if (urgent.isNotEmpty()) {
            SectionCard(stringResource(R.string.upcoming_reminders)) {
                urgent.forEach { (reminder, status) ->
                    ReminderBadge(status.state, "${reminder.title}: ${reminderStatusText(res, status)}")
                }
                TextButton(onReminders) { Text(stringResource(R.string.see_all)) }
            }
        }

        SectionCard(stringResource(R.string.consumption)) {
            if (car.consumption.values.all { it.segments.isEmpty() }) {
                Text(stringResource(R.string.consumption_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            car.consumption.forEach { (type, result) ->
                val average = result.averagePer100Km ?: return@forEach
                val name = stringResource(type.label)
                LabelValue(
                    stringResource(R.string.average_of, name),
                    stringResource(type.per100, NumberFormatter.fixed(average, 1)),
                )
                LabelValue(
                    stringResource(R.string.last_of, name),
                    stringResource(type.per100, NumberFormatter.fixed(result.last!!.per100Km, 1)),
                )
                result.costCentsPer100Km?.let {
                    LabelValue(
                        stringResource(R.string.cost_per_100_of, name), MoneyFormatter.format(it.roundToLong()),
                    )
                }
            }
            if (car.consumption.size > 1) {
                CostCalculator.combinedFuelPer100Km(car.consumption.values)?.let {
                    LabelValue(stringResource(R.string.cost_per_100_combined), MoneyFormatter.format(it.roundToLong()))
                }
            }
        }

        SectionCard(stringResource(R.string.costs)) {
            LabelValue(
                stringResource(R.string.this_month),
                MoneyFormatter.format(CostCalculator.total(car.costs, DateRange.month(YearMonth.from(today)))),
            )
            LabelValue(
                stringResource(R.string.this_year),
                MoneyFormatter.format(CostCalculator.total(car.costs, DateRange.year(today.year))),
            )
            LabelValue(
                stringResource(R.string.cost_per_km), car.costPerKm?.let { MoneyFormatter.formatPrecise(it) } ?: "–",
            )
        }

        SectionCard(stringResource(R.string.tire_sets)) {
            val mounted = car.tireSets.find { it.id == car.tireUsage.mountedSetId }
            Text(
                if (mounted == null) stringResource(R.string.no_mounted_set)
                else stringResource(
                    R.string.mounted_set, mounted.name, kmText(res, car.tireUsage.kmBySet[mounted.id] ?: 0),
                ),
            )
            TextButton(onTireSets) { Text(stringResource(R.string.manage_tire_sets)) }
        }
    }
}
