package com.kzhechev.locauto.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.calc.DateRange
import com.kzhechev.locauto.core.format.DateFormatter
import com.kzhechev.locauto.ui.car.ChipRow
import java.time.LocalDate

enum class RangePreset(val label: Int) {
    ALL(R.string.range_all),
    THIS_YEAR(R.string.this_year),
    LAST_YEAR(R.string.last_year),
    LAST_12_MONTHS(R.string.last_12_months),
    CUSTOM(R.string.range_custom),
}

@Stable
class RangeState(preset: RangePreset, start: Long, end: Long) {
    var preset by mutableStateOf(preset)
    var start by mutableLongStateOf(start)
    var end by mutableLongStateOf(end)

    val value: DateRange
        get() {
            val today = LocalDate.now()
            return when (preset) {
                RangePreset.ALL -> DateRange.ALL
                RangePreset.THIS_YEAR -> DateRange.year(today.year)
                RangePreset.LAST_YEAR -> DateRange.year(today.year - 1)
                RangePreset.LAST_12_MONTHS -> DateRange(today.minusMonths(12).plusDays(1), today)
                RangePreset.CUSTOM -> DateRange(LocalDate.ofEpochDay(start), LocalDate.ofEpochDay(end))
            }
        }

    companion object {
        val Saver = listSaver<RangeState, Any>(
            { listOf(it.preset.name, it.start, it.end) },
            { RangeState(RangePreset.valueOf(it[0] as String), it[1] as Long, it[2] as Long) },
        )
    }
}

@Composable
fun rememberRange(initial: RangePreset): RangeState = rememberSaveable(saver = RangeState.Saver) {
    val today = LocalDate.now().toEpochDay()
    RangeState(initial, today, today)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RangePicker(state: RangeState) {
    var open by remember { mutableStateOf(false) }
    ChipRow {
        RangePreset.entries.forEach { preset ->
            val selected = state.preset == preset
            FilterChip(
                selected,
                { if (preset == RangePreset.CUSTOM) open = true else state.preset = preset },
                {
                    Text(
                        if (selected && preset == RangePreset.CUSTOM) {
                            "${DateFormatter.format(state.value.start!!)} – ${DateFormatter.format(state.value.end!!)}"
                        } else {
                            stringResource(preset.label)
                        },
                    )
                },
            )
        }
    }
    if (open) {
        val picker = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val start = picker.selectedStartDateMillis?.toUtcDate()
                        if (start != null) {
                            state.start = start.toEpochDay()
                            state.end = (picker.selectedEndDateMillis?.toUtcDate() ?: start).toEpochDay()
                            state.preset = RangePreset.CUSTOM
                        }
                        open = false
                    },
                    enabled = picker.selectedStartDateMillis != null,
                ) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DateRangePicker(picker, Modifier.weight(1f).padding(top = 8.dp)) }
    }
}
