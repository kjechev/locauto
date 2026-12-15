package com.kzhechev.locauto.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.ui.car.CarScreen
import com.kzhechev.locauto.ui.entry.EntryEditScreen
import com.kzhechev.locauto.ui.garage.GarageScreen
import com.kzhechev.locauto.ui.garage.VehicleEditScreen
import com.kzhechev.locauto.ui.obd.ObdScreen
import com.kzhechev.locauto.ui.reminder.ReminderEditScreen
import com.kzhechev.locauto.ui.settings.SettingsScreen
import com.kzhechev.locauto.ui.tires.TireSetsScreen
import kotlinx.serialization.Serializable

@Serializable object GarageRoute

/** [vehicleId] 0 adds a new car. */
@Serializable data class VehicleEditRoute(val vehicleId: Long = 0)

/** [reminderId] with [action] opens the matching dialog, coming from a notification. */
@Serializable data class CarRoute(
    val vehicleId: Long,
    val tab: Int = 0,
    val reminderId: Long = 0,
    val action: String = "",
)

/** [entryId] 0 adds a new entry; enum names prefill it. */
@Serializable data class EntryEditRoute(
    val vehicleId: Long,
    val entryId: Long = 0,
    val type: String = "",
    val serviceItem: String = "",
    val expenseCategory: String = "",
)

/** [template] is a ReminderTemplate name, used for new reminders. */
@Serializable data class ReminderEditRoute(
    val vehicleId: Long,
    val reminderId: Long = 0,
    val template: String = "",
)

@Serializable data class ObdRoute(val vehicleId: Long)
@Serializable data class TireSetsRoute(val vehicleId: Long)
@Serializable object SettingsRoute

const val TAB_REMINDERS = 3

fun NavHostController.open(link: DeepLink) {
    popBackStack(GarageRoute, inclusive = false)
    if (link.action == MainActivity.ACTION_SETTINGS) navigate(SettingsRoute)
    else navigate(CarRoute(link.vehicleId, TAB_REMINDERS, link.reminderId ?: 0, link.action))
}

@Composable
fun AppNavHost(nav: NavHostController) {
    val back: () -> Unit = { if (nav.previousBackStackEntry != null) nav.popBackStack() }
    NavHost(nav, startDestination = GarageRoute) {
        composable<GarageRoute> {
            GarageScreen(
                onOpenCar = { nav.navigate(CarRoute(it)) },
                onAddCar = { nav.navigate(VehicleEditRoute()) },
                onSettings = { nav.navigate(SettingsRoute) },
            )
        }
        composable<VehicleEditRoute> {
            VehicleEditScreen(
                onDone = back,
                onDeleted = { nav.popBackStack(GarageRoute, inclusive = false) },
            )
        }
        composable<CarRoute> {
            CarScreen(
                onBack = back,
                onEditCar = { nav.navigate(VehicleEditRoute(it)) },
                onTireSets = { nav.navigate(TireSetsRoute(it)) },
                onObd = { nav.navigate(ObdRoute(it)) },
                onAddEntry = { car, type: EntryType?, item, category ->
                    nav.navigate(
                        EntryEditRoute(
                            car, type = type?.name.orEmpty(), serviceItem = item?.name.orEmpty(),
                            expenseCategory = category?.name.orEmpty(),
                        ),
                    )
                },
                onEditEntry = { car, entry -> nav.navigate(EntryEditRoute(car, entry)) },
                onAddReminder = { car, template -> nav.navigate(ReminderEditRoute(car, template = template)) },
                onEditReminder = { car, reminder -> nav.navigate(ReminderEditRoute(car, reminder)) },
            )
        }
        composable<EntryEditRoute> { EntryEditScreen(onDone = back, onTireSets = { nav.navigate(TireSetsRoute(it)) }) }
        composable<ReminderEditRoute> { ReminderEditScreen(onDone = back) }
        composable<ObdRoute> { ObdScreen(onDone = back) }
        composable<TireSetsRoute> { TireSetsScreen(onBack = back) }
        composable<SettingsRoute> { SettingsScreen(onBack = back) }
    }
}
