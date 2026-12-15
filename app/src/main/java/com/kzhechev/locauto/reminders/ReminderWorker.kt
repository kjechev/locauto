package com.kzhechev.locauto.reminders

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.kzhechev.locauto.core.calc.OdometerCalculator
import com.kzhechev.locauto.core.calc.ReminderState
import com.kzhechev.locauto.data.repo.GarageCar
import com.kzhechev.locauto.data.repo.LogRepository
import com.kzhechev.locauto.data.repo.isSnoozed
import com.kzhechev.locauto.data.repo.status
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.time.LocalDate

@HiltWorker
class ReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: LogRepository,
    private val notifier: Notifier,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val due = dueReminders(repository.observeGarage().first(), LocalDate.now())
        notifier.showReminders(due, onlyNew = inputData.getBoolean(AFTER_CHANGE, false))
        return Result.success()
    }

    companion object {
        const val AFTER_CHANGE = "after_change"

        fun dueReminders(cars: List<GarageCar>, today: LocalDate): List<DueReminder> =
            cars.filter { !it.vehicle.archived }.flatMap { car ->
                val odometer = OdometerCalculator.current(car.vehicle.initialOdometer, car.readings)
                car.reminders
                    .filter { it.enabled && !it.isSnoozed(today, odometer) }
                    .map { DueReminder(car.vehicle, it, it.status(car.vehicle, car.readings, today)) }
                    .filter { it.status.state != ReminderState.OK }
            }
    }
}
