package com.kzhechev.locauto.core.calc

import java.time.LocalDate

/** One fill of a single energy type. [quantityMilli] is in thousandths of L / kWh / kg. */
data class Fill(
    val id: Long,
    val date: LocalDate,
    val odometer: Int,
    val quantityMilli: Long,
    val costCents: Long?,
    val isFull: Boolean,
    val missedPrevious: Boolean,
)

/** A valid full-to-full stretch. [costCents] is null when the cost of any fill is unknown. */
data class ConsumptionSegment(
    val endDate: LocalDate,
    val startOdometer: Int,
    val endOdometer: Int,
    val quantityMilli: Long,
    val costCents: Long?,
) {
    val distanceKm: Int get() = endOdometer - startOdometer
    val per100Km: Double get() = quantityMilli / 10.0 / distanceKm
}

data class ConsumptionResult(val segments: List<ConsumptionSegment>) {
    val last: ConsumptionSegment? get() = segments.lastOrNull()

    /** Distance-weighted average. */
    val averagePer100Km: Double?
        get() {
            val distance = segments.sumOf { it.distanceKm.toLong() }
            return if (distance == 0L) null else segments.sumOf { it.quantityMilli } / 10.0 / distance
        }

    /** Average cost in cents per 100 km, over the segments whose cost is fully known. */
    val costCentsPer100Km: Double?
        get() {
            val priced = segments.filter { it.costCents != null }
            val distance = priced.sumOf { it.distanceKm.toLong() }
            return if (distance == 0L) null else priced.sumOf { it.costCents!! } * 100.0 / distance
        }

    fun inRange(range: DateRange) = ConsumptionResult(segments.filter { it.endDate in range })
}

object ConsumptionCalculator {
    /** [fills] must all belong to one vehicle and one energy type. */
    fun calculate(fills: List<Fill>): ConsumptionResult {
        val sorted = fills.sortedWith(compareBy({ it.odometer }, { it.date }, { it.id }))
        val segments = mutableListOf<ConsumptionSegment>()
        var anchor: Fill? = null
        var lastSegmentEndsAtAnchor = false
        var pending = mutableListOf<Fill>()

        for (fill in sorted) {
            val start = anchor
            if (start == null) {
                if (fill.isFull) anchor = fill
                continue
            }
            pending += fill
            if (!fill.isFull) continue

            val valid = pending.none { it.missedPrevious }
            val quantity = pending.sumOf { it.quantityMilli }
            val cost = pending.sumCostOrNull()
            if (fill.odometer > start.odometer) {
                if (valid) {
                    segments += ConsumptionSegment(
                        fill.date, start.odometer, fill.odometer, quantity, cost,
                    )
                }
                lastSegmentEndsAtAnchor = valid
            } else if (lastSegmentEndsAtAnchor) {
                // Topped up again without driving: that energy was used on the previous stretch.
                if (valid) {
                    val previous = segments.removeAt(segments.lastIndex)
                    segments += previous.copy(
                        quantityMilli = previous.quantityMilli + quantity,
                        costCents = if (previous.costCents == null || cost == null) null
                        else previous.costCents + cost,
                    )
                } else {
                    segments.removeAt(segments.lastIndex)
                    lastSegmentEndsAtAnchor = false
                }
            }
            anchor = fill
            pending = mutableListOf()
        }
        return ConsumptionResult(segments)
    }

    private fun List<Fill>.sumCostOrNull(): Long? =
        if (any { it.costCents == null }) null else sumOf { it.costCents!! }
}
