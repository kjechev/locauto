package com.kzhechev.locauto.data.db

import androidx.room.TypeConverter
import com.kzhechev.locauto.core.model.EnergyType
import java.time.Instant
import java.time.LocalDate

/** Plain enums are stored by name by Room itself. */
class Converters {
    @TypeConverter fun dateToDay(value: LocalDate?): Long? = value?.toEpochDay()
    @TypeConverter fun dayToDate(value: Long?): LocalDate? = value?.let(LocalDate::ofEpochDay)
    @TypeConverter fun instantToMillis(value: Instant?): Long? = value?.toEpochMilli()
    @TypeConverter fun millisToInstant(value: Long?): Instant? = value?.let(Instant::ofEpochMilli)

    @TypeConverter
    fun energyTypesToText(value: Set<EnergyType>): String = value.sorted().joinToString(",") { it.name }

    @TypeConverter
    fun textToEnergyTypes(value: String): Set<EnergyType> =
        value.split(',').filter { it.isNotEmpty() }.map(EnergyType::valueOf).toSet()
}
