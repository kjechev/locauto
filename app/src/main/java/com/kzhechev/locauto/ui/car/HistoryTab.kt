package com.kzhechev.locauto.ui.car

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.format.DateFormatter
import com.kzhechev.locauto.core.format.MoneyFormatter
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.data.db.EntryFull
import com.kzhechev.locauto.data.repo.CarSnapshot
import com.kzhechev.locauto.ui.common.EmptyState
import com.kzhechev.locauto.ui.common.RangePicker
import com.kzhechev.locauto.ui.common.RangePreset
import com.kzhechev.locauto.ui.common.entryTitle
import com.kzhechev.locauto.ui.common.icon
import com.kzhechev.locauto.ui.common.kmText
import com.kzhechev.locauto.ui.common.label
import com.kzhechev.locauto.ui.common.rememberRange
import com.kzhechev.locauto.ui.theme.LocalChartColors

/** Everything searchable the user typed into an entry. */
private fun EntryFull.matches(query: String, title: String): Boolean =
    listOfNotNull(
        title, entry.note, fuel?.station, service?.shop, repair?.description, repair?.parts, repair?.shop,
    ).plus(serviceItems.flatMap { listOfNotNull(it.details, it.oilBrand, it.oilViscosity) })
        .any { it.contains(query, ignoreCase = true) }

@Composable
fun HistoryTab(car: CarSnapshot, onOpen: (Long) -> Unit, modifier: Modifier = Modifier) {
    if (car.entries.isEmpty()) {
        EmptyState(
            Icons.Filled.History, stringResource(R.string.history_empty),
            stringResource(R.string.history_empty_hint), modifier,
        )
        return
    }
    val res = LocalResources.current
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf<EntryType?>(null) }
    var category by rememberSaveable { mutableStateOf<ExpenseCategory?>(null) }
    val range = rememberRange(RangePreset.ALL)
    val shown = remember(car, query, type, category, range.value, res) {
        car.entries.filter {
            (type == null || it.entry.type == type) &&
                (category == null || it.expense?.category == category) &&
                it.entry.date in range.value &&
                (query.isBlank() || it.matches(query.trim(), entryTitle(res, it, car.tireSets)))
        }
    }
    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            query, { query = it },
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text(stringResource(R.string.search)) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = if (query.isEmpty()) null else {
                { IconButton({ query = "" }) { Icon(Icons.Filled.Clear, stringResource(R.string.clear)) } }
            },
            singleLine = true,
        )
        ChipRow {
            FilterChip(type == null, { type = null; category = null }, { Text(stringResource(R.string.all)) })
            EntryType.entries.forEach {
                FilterChip(type == it, { type = it; category = null }, { Text(stringResource(it.label)) })
            }
        }
        if (type == EntryType.EXPENSE) {
            val used = remember(car) { car.entries.mapNotNull { it.expense?.category }.distinct().sorted() }
            ChipRow {
                used.forEach {
                    FilterChip(
                        category == it, { category = if (category == it) null else it },
                        { Text(stringResource(it.label)) },
                    )
                }
            }
        }
        RangePicker(range)
        if (shown.isEmpty()) {
            EmptyState(
                Icons.Filled.SearchOff, stringResource(R.string.nothing_found), stringResource(R.string.nothing_found_hint),
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                items(shown, key = { it.entry.id }) { entry ->
                    EntryRow(entry, entryTitle(res, entry, car.tireSets), onOpen)
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun EntryRow(full: EntryFull, title: String, onOpen: (Long) -> Unit) {
    val entry = full.entry
    val res = LocalResources.current
    ListItem(
        headlineContent = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text(listOfNotNull(DateFormatter.format(entry.date), entry.odometer?.let { kmText(res, it) }).joinToString(" · "))
                entry.note?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        },
        leadingContent = { EntryIcon(full.icon, LocalChartColors.current.of(entry.type), 44.dp, stringResource(entry.type.label)) },
        trailingContent = {
            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                entry.totalCost?.let {
                    Text(MoneyFormatter.format(it), style = MaterialTheme.typography.titleMedium)
                }
                if (full.attachments.isNotEmpty()) {
                    Icon(Icons.Filled.AttachFile, stringResource(R.string.has_photos))
                }
            }
        },
        modifier = Modifier.clickable { onOpen(entry.id) },
    )
}
