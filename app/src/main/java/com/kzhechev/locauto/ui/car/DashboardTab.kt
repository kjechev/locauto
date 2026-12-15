package com.kzhechev.locauto.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.calc.CostCalculator
import com.kzhechev.locauto.core.calc.DateRange
import com.kzhechev.locauto.core.calc.ReminderState
import com.kzhechev.locauto.core.format.DateFormatter
import com.kzhechev.locauto.core.format.MoneyFormatter
import com.kzhechev.locauto.core.format.NumberFormatter
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.data.catalog.horsepower
import com.kzhechev.locauto.data.db.ObdReadingEntity
import com.kzhechev.locauto.data.repo.CarSnapshot
import com.kzhechev.locauto.ui.common.Gauge
import com.kzhechev.locauto.ui.common.LabelValue
import com.kzhechev.locauto.ui.common.OdometerDigits
import com.kzhechev.locauto.ui.common.Panel
import com.kzhechev.locauto.ui.common.PanelBox
import com.kzhechev.locauto.ui.common.ReminderBadge
import com.kzhechev.locauto.ui.common.SectionCard
import com.kzhechev.locauto.ui.common.gaugeMax
import com.kzhechev.locauto.ui.common.icon
import com.kzhechev.locauto.ui.common.kmText
import com.kzhechev.locauto.ui.common.label
import com.kzhechev.locauto.ui.common.per100
import com.kzhechev.locauto.ui.common.reminderStatusText
import com.kzhechev.locauto.ui.obd.FaultCard
import com.kzhechev.locauto.ui.theme.LocalChartColors
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToLong

@Composable
fun DashboardTab(
    car: CarSnapshot,
    photo: File?,
    lastObd: ObdReadingEntity?,
    onAddEntry: (EntryType) -> Unit,
    onObd: () -> Unit,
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
        Instruments(car, photo)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            listOf(EntryType.FUEL, EntryType.SERVICE, EntryType.EXPENSE, EntryType.ODOMETER).forEach { type ->
                // Five in a row leave little room for words.
                val label = if (type == EntryType.ODOMETER) R.string.odometer_short else type.label
                QuickAction(type.icon, stringResource(label), LocalChartColors.current.of(type), Modifier.weight(1f)) {
                    onAddEntry(type)
                }
            }
            QuickAction(
                Icons.Filled.Sync, stringResource(R.string.obd_short), MaterialTheme.colorScheme.primary, Modifier.weight(1f), onObd,
            )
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

        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
            StatTile(
                stringResource(R.string.this_month),
                MoneyFormatter.format(CostCalculator.total(car.costs, DateRange.month(YearMonth.from(today)))),
                Modifier.weight(1f),
            )
            StatTile(
                stringResource(R.string.this_year),
                MoneyFormatter.format(CostCalculator.total(car.costs, DateRange.year(today.year))),
                Modifier.weight(1f),
            )
        }

        SectionCard(stringResource(R.string.costs)) {
            LabelValue(
                stringResource(R.string.cost_per_km), car.costPerKm?.let { MoneyFormatter.formatPrecise(it) } ?: "–",
            )
            car.consumption.forEach { (type, result) ->
                result.costCentsPer100Km?.let {
                    LabelValue(
                        stringResource(R.string.cost_per_100_of, stringResource(type.label)),
                        MoneyFormatter.format(it.roundToLong()),
                    )
                }
            }
            if (car.consumption.size > 1) {
                CostCalculator.combinedFuelPer100Km(car.consumption.values)?.let {
                    LabelValue(stringResource(R.string.cost_per_100_combined), MoneyFormatter.format(it.roundToLong()))
                }
            }
        }

        if (lastObd != null) {
            val date = lastObd.takenAt.atZone(ZoneId.systemDefault()).toLocalDate()
            Text(
                stringResource(R.string.obd_last_sync, DateFormatter.format(date)),
                Modifier.padding(start = 4.dp, top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FaultCard(lastObd.warningLight, lastObd.faultCodes.toCodes(), lastObd.pendingCodes.toCodes())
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

private fun String?.toCodes(): List<String>? = this?.split(' ')?.filter { it.isNotEmpty() }

/** Consumption dial and odometer, in one dark panel like behind a steering wheel. */
@Composable
private fun Instruments(car: CarSnapshot, photo: File?) {
    val res = LocalResources.current
    val measured = car.consumption.filterValues { it.averagePer100Km != null }
    var chosen by rememberSaveable { mutableStateOf(measured.keys.firstOrNull()) }
    val type = chosen?.takeIf { it in measured } ?: measured.keys.firstOrNull()
    val vehicle = car.vehicle
    PanelBox(Modifier.fillMaxWidth(), photo) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val details = listOfNotNull(
                "${vehicle.make} ${vehicle.model}".trim().ifEmpty { null }, vehicle.engine,
                vehicle.powerKw?.let { stringResource(R.string.horsepower, horsepower(it)) },
            ).joinToString(" · ")
            if (details.isNotEmpty()) {
                Text(details, color = Panel.dim, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            }
            val result = type?.let { measured.getValue(it) }
            val last = result?.last?.per100Km
            val average = result?.averagePer100Km
            // The factory figure is for the main fuel only.
            val rated = vehicle.ratedConsumptionMilli?.div(1000.0)?.takeIf { type != null && type == vehicle.energyTypes.minOrNull() }
            val shown = average?.let { NumberFormatter.fixed(it, 1) } ?: "–"
            Gauge(
                average, if (average != null) gaugeMax(average, rated) else 10, shown,
                if (type == null) stringResource(R.string.consumption) else stringResource(R.string.gauge_unit, stringResource(type.per100, "").trim()),
                if (type == null) stringResource(R.string.consumption_empty)
                else stringResource(R.string.average_of, stringResource(type.label)) + ": " + stringResource(type.per100, shown),
                Modifier.widthIn(max = 300.dp).fillMaxWidth(0.82f), rated,
            )
            if (measured.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    measured.keys.forEach {
                        FilterChip(
                            it == type, { chosen = it }, { Text(stringResource(it.label)) },
                            colors = FilterChipDefaults.filterChipColors(
                                labelColor = Panel.dim, selectedContainerColor = Panel.glow, selectedLabelColor = Color.Black,
                            ),
                        )
                    }
                }
            }
            if (type == null) {
                Text(stringResource(R.string.consumption_empty), color = Panel.dim, style = MaterialTheme.typography.bodySmall)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    last?.let { Reading(stringResource(R.string.gauge_last), NumberFormatter.fixed(it, 1), Panel.text) }
                    rated?.let { Reading(stringResource(R.string.gauge_rated), NumberFormatter.fixed(it, 1), Panel.mark) }
                }
            }
            OdometerDigits(
                car.currentOdometer,
                stringResource(R.string.current_odometer) + ": " + kmText(res, car.currentOdometer),
                Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun Reading(label: String, value: String, color: Color) {
    Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = color, style = MaterialTheme.typography.titleLarge)
        Text(label, color = Panel.dim, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        EntryIcon(icon, color, 52.dp)
        Text(
            label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** An icon in a disc of its category color. */
@Composable
fun EntryIcon(icon: ImageVector, color: Color, size: Dp, description: String? = null) {
    Box(Modifier.size(size).clip(CircleShape).background(color.copy(alpha = 0.18f)), Alignment.Center) {
        Icon(icon, description, Modifier.size(size / 2), tint = color)
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxHeight()) {
        Column(Modifier.padding(16.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(4.dp)) {
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall)
        }
    }
}
