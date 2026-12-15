package com.kzhechev.locauto.core.calc

import java.time.LocalDate

/** A set being put on the car (swap or new set). */
data class TireMount(val entryId: Long, val date: LocalDate, val odometer: Int?, val tireSetId: Long?)

data class TireUsage(val kmBySet: Map<Long, Int>, val mountedSetId: Long?)

object TireCalculator {
    /** Stretches with an unknown odometer on either end are not counted. */
    fun usage(mounts: List<TireMount>, currentOdometer: Int): TireUsage {
        val sorted = mounts.sortedWith(compareBy({ it.date }, { it.odometer ?: 0 }, { it.entryId }))
        val km = mutableMapOf<Long, Int>()
        sorted.forEachIndexed { i, mount ->
            val set = mount.tireSetId ?: return@forEachIndexed
            val start = mount.odometer ?: return@forEachIndexed
            val next = sorted.getOrNull(i + 1)
            val end = if (next == null) currentOdometer else next.odometer ?: return@forEachIndexed
            km[set] = (km[set] ?: 0) + (end - start).coerceAtLeast(0)
        }
        return TireUsage(km, sorted.lastOrNull()?.tireSetId)
    }
}
