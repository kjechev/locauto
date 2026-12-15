package com.kzhechev.locauto.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kzhechev.locauto.core.model.EnergyType
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import com.kzhechev.locauto.data.catalog.CarCatalog
import com.kzhechev.locauto.data.catalog.horsepower
import com.kzhechev.locauto.data.catalog.kilowatts
import com.kzhechev.locauto.data.db.EntryFull
import com.kzhechev.locauto.data.db.ExpenseDetailsEntity
import com.kzhechev.locauto.data.db.ObdReadingEntity
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.db.VehicleEntity
import com.kzhechev.locauto.ui.reminder.AutoReminders
import com.kzhechev.locauto.ui.reminder.VignettePeriod
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/** The car catalog, readings from the car and automatic reminders, on the real data layer. */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class CarFeaturesTest {
    private lateinit var data: TestData
    private val today = LocalDate.of(2026, 12, 16)

    @Before fun setUp() { data = TestData() }
    @After fun tearDown() = data.close()

    private suspend fun newCar() = data.repository.saveVehicle(
        VehicleEntity(name = "Astra", initialOdometer = 200_000, energyTypes = setOf(EnergyType.DIESEL), createdAt = data.now),
    )

    @Test fun `every catalog line is usable`() = runTest {
        val cars = CarCatalog(data.context).load()
        assertTrue(cars.size > 8_000)
        cars.forEach {
            assertTrue("$it", it.make.isNotBlank() && it.model.isNotBlank() && it.energyTypes.isNotEmpty())
            assertTrue("$it", it.firstYear in 2001..it.lastYear && it.lastYear <= 2026)
            assertTrue("$it", it.powerKw == null || it.powerKw in 10..1_500)
            assertTrue("$it", it.ratedConsumptionMilli == null || it.ratedConsumptionMilli in 300..40_000)
        }
        val astra = cars.filter { it.make == "Opel" && it.model == "Astra" && it.engine == "1.7 CDTI" }
        assertTrue(astra.any { it.powerKw == 81 && it.energyTypes == setOf(EnergyType.DIESEL) && it.ratedConsumptionMilli == 4_500L })
    }

    @Test fun `power survives the trip through horsepower`() =
        (10..1_500).forEach { assertEquals(it, kilowatts(horsepower(it))) }

    private suspend fun plan(
        car: Long, items: Set<ServiceItemKind>, category: ExpenseCategory? = null,
        vignette: VignettePeriod = VignettePeriod.YEAR, date: LocalDate = today, odometer: Int = 200_500,
    ) = AutoReminders.plan(data.repository.car(car)!!, items, category, vignette, date, odometer, today)

    @Test fun `oil gets a reminder by date and km, parts without a usual interval do not`() = runTest {
        val reminder = plan(newCar(), setOf(ServiceItemKind.ENGINE_OIL, ServiceItemKind.OIL_FILTER, ServiceItemKind.BATTERY))
            .single().reminder
        assertEquals(ServiceItemKind.ENGINE_OIL, reminder.linkedServiceItem)
        assertEquals(LocalDate.of(2027, 12, 16), reminder.dueDate)
        assertEquals(215_500, reminder.dueOdometer)
        assertTrue(reminder.enabled)
    }

    @Test fun `the owner's own interval is kept and the reminder moves on`() = runTest {
        val car = newCar()
        val id = data.repository.saveReminder(
            ReminderEntity(vehicleId = car, title = "Масло", linkedServiceItem = ServiceItemKind.ENGINE_OIL, intervalKm = 10_000),
        )
        val moved = plan(car, setOf(ServiceItemKind.ENGINE_OIL)).single().reminder
        assertEquals(id, moved.id)
        assertEquals("Масло", moved.title)
        assertEquals(210_500, moved.dueOdometer)
        assertNull(moved.dueDate)
        data.repository.saveReminder(moved)
        assertEquals("same day again", emptyList<Any>(), plan(car, setOf(ServiceItemKind.ENGINE_OIL)))

        data.repository.saveReminder(moved.copy(enabled = false, lastDoneDate = null))
        assertEquals("switched off", emptyList<Any>(), plan(car, setOf(ServiceItemKind.ENGINE_OIL)))
    }

    @Test fun `vignettes follow their validity, also after a one-time one`() = runTest {
        val car = newCar()
        val week = plan(car, emptySet(), ExpenseCategory.VIGNETTE, VignettePeriod.WEEK).single().reminder
        assertEquals(LocalDate.of(2026, 12, 23), week.dueDate)
        assertNull(week.intervalMonths)
        assertNull(week.dueOdometer)
        val id = data.repository.saveReminder(week.copy(title = "Винетка"))
        data.repository.markReminderDone(id, LocalDate.of(2026, 12, 23), 200_600)
        assertFalse(data.repository.reminder(id)!!.enabled)

        val year = plan(
            car, emptySet(), ExpenseCategory.VIGNETTE, VignettePeriod.YEAR, LocalDate.of(2026, 12, 24),
        ).single().reminder
        assertEquals(id, year.id)
        assertTrue(year.enabled)
        assertEquals(LocalDate.of(2027, 12, 24), year.dueDate)
        assertEquals(12, year.intervalMonths)
    }

    @Test fun `old payments and washes set nothing`() = runTest {
        val car = newCar()
        assertEquals(emptyList<Any>(), plan(car, emptySet(), ExpenseCategory.WASH))
        assertEquals(emptyList<Any>(), plan(car, emptySet(), ExpenseCategory.VIGNETTE, date = LocalDate.of(2025, 1, 1)))
        data.repository.saveEntry(
            EntryFull(
                data.entry(car, EntryType.EXPENSE, "2026-12-10", null, 1),
                expense = ExpenseDetailsEntity(0, ExpenseCategory.ROAD_TAX),
            ),
        )
        assertEquals(
            "a newer one is already logged", emptyList<Any>(),
            plan(car, emptySet(), ExpenseCategory.ROAD_TAX, date = LocalDate.of(2026, 6, 1)),
        )
    }

    @Test fun `a sync logs the odometer once and fills in a missing VIN`() = runTest {
        val car = newCar()
        val reading = ObdReadingEntity(vehicleId = car, takenAt = data.now, odometer = 200_700, kmSinceCleared = 900)
        data.repository.saveObdReading(reading, "W0L0AHL4855000001")
        data.repository.saveObdReading(reading.copy(takenAt = data.now.plusSeconds(60)), "WVWZZZ1JZXW000001")
        val after = data.repository.car(car)!!
        assertEquals(listOf(EntryType.ODOMETER), after.entries.map { it.entry.type })
        assertEquals(200_700, after.currentOdometer)
        assertEquals("W0L0AHL4855000001", after.vehicle.vin)
        assertEquals(data.now.plusSeconds(60), data.repository.observeLastObdReading(car).first()!!.takenAt)
        assertEquals(900, data.repository.lastObdReadingWithOdometer(car)!!.kmSinceCleared)
    }
}
