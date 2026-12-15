package com.kzhechev.locauto.data.catalog

import android.content.Context
import com.kzhechev.locauto.core.model.EnergyType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

enum class Gearbox { MANUAL, AUTOMATIC }

data class CarVariant(
    val make: String,
    val model: String,
    val energyTypes: Set<EnergyType>,
    /** Empty when the source did not name the engine. */
    val engine: String,
    val powerKw: Int?,
    val gearbox: Gearbox?,
    val firstYear: Int,
    val lastYear: Int,
    val ratedConsumptionMilli: Long?,
)

/** Metric horsepower, the figure people know their car by. */
fun horsepower(kw: Int): Int = (kw * 1.35962).roundToInt()
fun kilowatts(hp: Int): Int = (hp / 1.35962).roundToInt()

/** Cars sold new in France since 2001, shipped inside the app. See tools/car-catalog. */
@Singleton
class CarCatalog @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val mutex = Mutex()
    private var cars: List<CarVariant>? = null

    suspend fun load(): List<CarVariant> = mutex.withLock {
        cars ?: withContext(Dispatchers.IO) {
            context.assets.open(FILE).bufferedReader().useLines { lines ->
                lines.filter { it.isNotEmpty() }.map(::parse).toList()
            }
        }.also { cars = it }
    }

    companion object {
        private const val FILE = "cars.tsv"

        fun parse(line: String): CarVariant {
            val f = line.split('\t')
            return CarVariant(
                f[0], f[1], f[2].map(::energyType).toSet(), f[3], f[4].toIntOrNull(),
                when (f[5]) {
                    "M" -> Gearbox.MANUAL
                    "A" -> Gearbox.AUTOMATIC
                    else -> null
                },
                f[6].toInt(), f[7].toInt(), f[8].toLongOrNull()?.times(100),
            )
        }

        private fun energyType(code: Char) = when (code) {
            'P' -> EnergyType.PETROL
            'D' -> EnergyType.DIESEL
            'L' -> EnergyType.LPG
            'C' -> EnergyType.CNG
            'E' -> EnergyType.ELECTRIC
            else -> error("Unknown energy type $code")
        }
    }
}
