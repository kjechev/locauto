package com.kzhechev.locauto.ui.garage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.format.NumberFormatter
import com.kzhechev.locauto.data.catalog.CarVariant
import com.kzhechev.locauto.data.catalog.Gearbox
import com.kzhechev.locauto.data.catalog.horsepower
import com.kzhechev.locauto.ui.common.BackTopBar
import com.kzhechev.locauto.ui.common.label
import com.kzhechev.locauto.ui.common.per100

/** Make, then model, then engine. Each step can be narrowed by typing. */
@Composable
fun CatalogPicker(cars: List<CarVariant>, onPick: (CarVariant) -> Unit, onClose: () -> Unit) {
    var make by rememberSaveable { mutableStateOf<String?>(null) }
    var model by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val back = {
        query = ""
        when {
            model != null -> model = null
            make != null -> make = null
            else -> onClose()
        }
    }
    BackHandler(onBack = back)
    val ofMake = remember(cars, make) { cars.filter { it.make == make } }
    val ofModel = remember(ofMake, model) {
        ofMake.filter { it.model == model }
            .sortedWith(compareBy({ it.energyTypes.min() }, { it.engine }, { it.powerKw ?: 0 }, { it.firstYear }))
    }
    val names = remember(cars, ofMake, make) { (if (make == null) cars.map { it.make } else ofMake.map { it.model }).distinct() }
    val words = query.trim().split(' ').filter { it.isNotEmpty() }
    fun matches(text: String) = words.all { text.contains(it, ignoreCase = true) }

    Scaffold(
        topBar = {
            BackTopBar(listOfNotNull(make, model).joinToString(" ").ifEmpty { stringResource(R.string.catalog_make) }, back)
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(16.dp, 4.dp),
                placeholder = {
                    Text(
                        stringResource(
                            when {
                                make == null -> R.string.catalog_search_make
                                model == null -> R.string.catalog_search_model
                                else -> R.string.catalog_search_engine
                            },
                        ),
                    )
                },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
            )
            LazyColumn(Modifier.fillMaxSize()) {
                if (model == null) {
                    items(names.filter(::matches), key = { it }) { name ->
                        ListItem(
                            headlineContent = { Text(name, style = MaterialTheme.typography.titleMedium) },
                            modifier = Modifier.clickable {
                                query = ""
                                if (make == null) make = name else model = name
                            },
                        )
                        HorizontalDivider()
                    }
                } else {
                    items(ofModel) { car ->
                        val title = variantTitle(car)
                        if (matches("$title ${variantDetails(car)}")) {
                            ListItem(
                                headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
                                supportingContent = { Text(variantDetails(car)) },
                                modifier = Modifier.clickable { onPick(car) },
                            )
                            HorizontalDivider()
                        }
                    }
                }
                item {
                    Text(
                        stringResource(R.string.catalog_note), Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun variantTitle(car: CarVariant): String = listOfNotNull(
    car.engine.ifEmpty { null } ?: car.energyTypes.map { stringResource(it.label) }.joinToString(" + "),
    car.powerKw?.let { stringResource(R.string.horsepower, horsepower(it)) },
).joinToString(" · ")

@Composable
private fun variantDetails(car: CarVariant): String {
    val res = LocalResources.current
    return listOfNotNull(
        car.energyTypes.joinToString(" + ") { res.getString(it.label) }.takeIf { car.engine.isNotEmpty() },
        car.gearbox?.let { res.getString(if (it == Gearbox.MANUAL) R.string.gearbox_manual else R.string.gearbox_automatic) },
        if (car.firstYear == car.lastYear) "${car.firstYear}" else "${car.firstYear}–${car.lastYear}",
        car.ratedConsumptionMilli?.let { res.getString(car.energyTypes.min().per100, NumberFormatter.fixed(it / 1000.0, 1)) },
    ).joinToString(" · ")
}
