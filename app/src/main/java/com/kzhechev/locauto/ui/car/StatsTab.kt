package com.kzhechev.locauto.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.calc.CostCalculator
import com.kzhechev.locauto.core.calc.CostCategory
import com.kzhechev.locauto.core.format.MoneyFormatter
import com.kzhechev.locauto.core.format.NumberFormatter
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.data.repo.CarSnapshot
import com.kzhechev.locauto.ui.common.EmptyState
import com.kzhechev.locauto.ui.common.LabelValue
import com.kzhechev.locauto.ui.common.RangePicker
import com.kzhechev.locauto.ui.common.RangePreset
import com.kzhechev.locauto.ui.common.SectionCard
import com.kzhechev.locauto.ui.common.kmText
import com.kzhechev.locauto.ui.common.label
import com.kzhechev.locauto.ui.common.per100
import com.kzhechev.locauto.ui.common.rememberRange
import com.kzhechev.locauto.ui.theme.LocalChartColors

@Composable
fun StatsTab(car: CarSnapshot, modifier: Modifier = Modifier) {
    if (car.entries.isEmpty()) {
        EmptyState(
            Icons.Filled.BarChart, stringResource(R.string.stats_empty), stringResource(R.string.stats_empty_hint), modifier,
        )
        return
    }
    val state = rememberRange(RangePreset.ALL)
    val range = state.value
    val total = remember(car, range) { CostCalculator.total(car.costs, range) }
    val distance = remember(car, range) { car.distance(range) }
    val months = remember(car, range) { CostCalculator.byMonth(car.costs, range) }
    val categories = remember(car, range) { CostCalculator.byCategory(car.costs, range) }
    val years = remember(car, range) { CostCalculator.byYear(car.costs.filter { it.date in range }) }
    val consumption = remember(car, range) { car.consumption.mapValues { it.value.inRange(range) } }

    Column(modifier) {
        RangePicker(state)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard(stringResource(R.string.summary)) {
                LabelValue(stringResource(R.string.total_distance), kmText(LocalResources.current, distance))
                LabelValue(stringResource(R.string.total_cost), MoneyFormatter.format(total))
                LabelValue(
                    stringResource(R.string.cost_per_km),
                    CostCalculator.perKm(total, distance)?.let { MoneyFormatter.formatPrecise(it) } ?: "–",
                )
                consumption.forEach { (type, result) ->
                    result.averagePer100Km?.let {
                        LabelValue(
                            stringResource(R.string.average_of, stringResource(type.label)),
                            stringResource(type.per100, NumberFormatter.fixed(it, 1)),
                        )
                    }
                }
            }

            // One chart per energy type: litres, kWh and kg do not share an axis.
            consumption.forEach { (type, result) ->
                val unit = stringResource(type.per100, "").trim()
                SectionCard(
                    "${stringResource(R.string.consumption_over_time)} · ${stringResource(type.label)} ($unit)",
                ) {
                    if (result.segments.distinctBy { it.endDate }.size < 2) {
                        Text(
                            stringResource(R.string.chart_needs_data), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        ConsumptionChart(result.segments, LocalChartColors.current.of(EntryType.FUEL))
                    }
                }
            }

            if (months.isNotEmpty()) {
                SectionCard(stringResource(R.string.monthly_costs)) {
                    val types = EntryType.entries.filter { type -> months.any { (it.second[type] ?: 0) > 0 } }
                    MonthlyCostChart(months, types)
                    if (types.size > 1) Legend(types)
                }
                SectionCard(stringResource(R.string.costs_by_category)) { CategoryBars(categories, total) }
                SectionCard(stringResource(R.string.costs_by_year)) {
                    years.forEach { (year, cents) -> LabelValue(year.toString(), MoneyFormatter.format(cents)) }
                }
            }
        }
    }
}

@Composable
private fun Legend(types: List<EntryType>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        types.forEach {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(LocalChartColors.current.of(it)))
                Text(stringResource(it.label), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun CategoryBars(items: List<Pair<CostCategory, Long>>, total: Long) {
    val max = items.maxOf { it.second }
    items.forEach { (category, cents) ->
        Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(category.label), Modifier.weight(1f))
                Text("${MoneyFormatter.format(cents)} · ${NumberFormatter.fixed(cents * 100.0 / total, 0)}%")
            }
            Bar(cents.toFloat() / max, LocalChartColors.current.of(category.type))
        }
    }
}

@Composable
private fun Bar(fraction: Float, color: Color) {
    Box(
        Modifier.fillMaxWidth(fraction.coerceIn(0.01f, 1f)).height(10.dp)
            .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)).background(color),
    )
}
