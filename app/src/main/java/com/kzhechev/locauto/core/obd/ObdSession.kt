package com.kzhechev.locauto.core.obd

import java.util.Locale
import kotlin.math.roundToInt

/** A line to an ELM327 adapter: send a command, get everything up to its ">" prompt. */
interface ObdLink : AutoCloseable {
    /** @throws java.io.IOException when the adapter is gone or stays silent. */
    suspend fun send(command: String, timeoutMillis: Long = 5_000): String
}

enum class ObdStep { CONNECTING, STARTING, READING, FAULTS }

/** The adapter answers, but the car does not: usually the ignition is off. */
class CarSilentException : Exception()

data class ObdData(
    val vin: String? = null,
    /** Straight from the car. Only newer cars share it. */
    val odometerKm: Int? = null,
    val kmSinceCleared: Int? = null,
    val kmWithWarningLight: Int? = null,
    val warningLight: Boolean? = null,
    /** Null when the car did not answer, empty when it has none. */
    val faultCodes: List<String>? = null,
    val pendingCodes: List<String>? = null,
    val voltageMilli: Int? = null,
    val coolantC: Int? = null,
    val oilC: Int? = null,
    val ambientC: Int? = null,
    val fuelPercent: Int? = null,
)

/** Asks the car for everything useful to the logbook. Only reads: it never clears or changes anything. */
class ObdSession(private val link: ObdLink) {
    suspend fun read(onStep: (ObdStep) -> Unit = {}): ObdData {
        onStep(ObdStep.STARTING)
        // No echo, line feeds, spaces or headers; find the protocol automatically. Cheap adapters may
        // not know some of these, which does no harm.
        for (command in listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0")) link.send(command)
        val voltage = ElmParser.voltageMilli(link.send("ATRV"))

        // The first question makes the adapter look for the car's protocol, which can take a while.
        val pids = ElmParser.supported(link.send("0100", SEARCH_TIMEOUT), 0).toMutableSet()
        if (pids.isEmpty()) throw CarSilentException()
        for (base in 0x20..0xA0 step 0x20) {
            if (base !in pids) break
            pids += ElmParser.supported(link.send(request(base)), base)
        }

        onStep(ObdStep.READING)
        suspend fun ask(pid: Int, size: Int): List<Int>? =
            if (pid in pids) ElmParser.pid(link.send(request(pid)), pid, size) else null

        val data = ObdData(
            // In tenths of a km.
            odometerKm = ask(0xA6, 4)?.let { b -> (b.take(4).fold(0L) { sum, byte -> sum * 256 + byte } / 10) }
                ?.takeIf { it in 1..9_999_999 }?.toInt(),
            // The counter stops at its highest value, where it says nothing any more.
            kmSinceCleared = ask(0x31, 2)?.word()?.takeIf { it < 0xFFFF },
            kmWithWarningLight = ask(0x21, 2)?.word(),
            warningLight = ask(0x01, 4)?.let { it[0] and 0x80 != 0 },
            voltageMilli = voltage ?: ask(0x42, 2)?.word(),
            coolantC = ask(0x05, 1)?.let { it[0] - 40 },
            oilC = ask(0x5C, 1)?.let { it[0] - 40 },
            ambientC = ask(0x46, 1)?.let { it[0] - 40 },
            fuelPercent = ask(0x2F, 1)?.let { (it[0] * 100 / 255f).roundToInt() },
        )

        onStep(ObdStep.FAULTS)
        return data.copy(
            faultCodes = ElmParser.faultCodes(link.send("03", LONG_TIMEOUT), 3),
            pendingCodes = ElmParser.faultCodes(link.send("07", LONG_TIMEOUT), 7),
            vin = ElmParser.vin(link.send("0902", LONG_TIMEOUT)),
        )
    }

    private fun request(pid: Int) = String.format(Locale.ROOT, "01%02X", pid)

    private fun List<Int>.word() = this[0] * 256 + this[1]

    private companion object {
        const val SEARCH_TIMEOUT = 20_000L
        const val LONG_TIMEOUT = 8_000L
    }
}

object ObdOdometer {
    /**
     * Most cars do not share their odometer, but they do count the km since fault codes were last cleared.
     * The growth of that counter since the previous sync is the distance driven. Null when unknown.
     */
    fun estimate(data: ObdData, baseOdometer: Int?, baseKmSinceCleared: Int?): Int? {
        data.odometerKm?.let { return it }
        val now = data.kmSinceCleared ?: return null
        if (baseOdometer == null || baseKmSinceCleared == null || now < baseKmSinceCleared) return null
        return baseOdometer + now - baseKmSinceCleared
    }
}
