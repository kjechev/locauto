package com.kzhechev.locauto.data.obd

import com.kzhechev.locauto.core.obd.ObdLink
import kotlinx.coroutines.delay
import java.util.Locale

/** A pretend car, to try the sync screen without a real one. It drives 120 km between syncs. */
internal object DemoObd {
    val adapter: ObdAdapter? = ObdAdapter("OBDII (demo)", "demo", true)
    private var driven = 1_080

    fun link(): ObdLink {
        driven += 120
        val answers = mapOf(
            "ATZ" to "\r\rELM327 v1.5", "ATRV" to "14.1V",
            "0100" to "SEARCHING...\r4100881B0001", "0120" to "412080028001", "0140" to "414004000010",
            "0101" to "410182076504", "0105" to "41057E", "0121" to "41210032", "012F" to "412F8C",
            "0131" to "4131" + String.format(Locale.ROOT, "%04X", driven), "0146" to "414634", "015C" to "415C82",
            "03" to "430201330420", "07" to "4700",
            "0902" to "014\r0:490201573056\r1:304C3034383535\r2:3030303030303031",
        )
        return object : ObdLink {
            override suspend fun send(command: String, timeoutMillis: Long): String {
                delay(if (command == "0100") 900 else 120)
                return (answers[command] ?: if (command.startsWith("AT")) "OK" else "NO DATA") + "\r\r>"
            }

            override fun close() = Unit
        }
    }
}
