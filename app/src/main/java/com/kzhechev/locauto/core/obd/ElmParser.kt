package com.kzhechev.locauto.core.obd

import java.util.Locale
import kotlin.math.roundToInt

/** Turns the text an ELM327 adapter sends into bytes and values. Pure, so it is tested without a car. */
object ElmParser {
    /**
     * One message per answering control unit, without the adapter's chatter. Long CAN answers arrive in
     * numbered pieces ("014", "0:4902...", "1:...") and are put back together.
     */
    fun messages(raw: String): List<List<Int>> {
        val result = mutableListOf<List<Int>>()
        val long = mutableListOf<Int>()
        var length = 0
        fun finish() {
            if (long.isNotEmpty()) result += if (length in 1..long.size) long.take(length) else long.toList()
            long.clear()
            length = 0
        }
        for (line in raw.uppercase(Locale.ROOT).split('\r', '\n').map { it.filter { c -> c > ' ' && c != '>' } }) {
            val piece = PIECE.matchEntire(line)
            when {
                piece != null -> long += bytes(piece.groupValues[1])
                LENGTH.matches(line) -> {
                    finish()
                    length = line.toInt(16)
                }
                HEX.matches(line) -> {
                    finish()
                    result += bytes(line)
                }
            }
        }
        finish()
        return result
    }

    private fun bytes(hex: String): List<Int> = hex.chunked(2).filter { it.length == 2 }.map { it.toInt(16) }

    /** The data bytes answering [pid], from the first control unit that has them. */
    fun pid(raw: String, pid: Int, size: Int): List<Int>? =
        messages(raw).firstOrNull { it.size >= 2 + size && it[0] == 0x41 && it[1] == pid }?.drop(2)

    /** Every PID in the block after [base] that any control unit supports. */
    fun supported(raw: String, base: Int): Set<Int> =
        messages(raw).filter { it.size >= 6 && it[0] == 0x41 && it[1] == base }.flatMap { message ->
            (0 until 32).filter { message[2 + it / 8] and (0x80 shr (it % 8)) != 0 }.map { base + it + 1 }
        }.toSet()

    /** Fault codes from an answer to service 03 (stored) or 07 (pending). Null when the car did not answer. */
    fun faultCodes(raw: String, service: Int): List<String>? {
        val answers = messages(raw).filter { it.firstOrNull() == service + 0x40 }
        if (answers.isEmpty()) {
            // Cars without any fault often simply stay silent here.
            return if (raw.uppercase(Locale.ROOT).replace(" ", "").contains("NODATA")) emptyList() else null
        }
        return answers.flatMap { message ->
            val data = message.drop(1)
            // CAN cars send a count first, older ones only pairs of bytes.
            (if (data.size % 2 == 1) data.drop(1).take(data[0] * 2) else data)
                .chunked(2).filter { it.size == 2 && (it[0] != 0 || it[1] != 0) }.map { faultCode(it[0], it[1]) }
        }.distinct()
    }

    private fun faultCode(a: Int, b: Int): String =
        "${"PCBU"[a shr 6]}${(a shr 4) and 3}" + String.format(Locale.ROOT, "%X%02X", a and 0xF, b)

    /** Both the CAN answer and the older one, sent as five numbered lines of four characters. */
    fun vin(raw: String): String? {
        val answers = messages(raw).filter { it.size > 3 && it[0] == 0x49 && it[1] == 0x02 }
        val data = if (answers.size > 1 && answers.all { it.size == 7 }) {
            answers.sortedBy { it[2] }.flatMap { it.drop(3) }
        } else {
            answers.firstOrNull()?.drop(3).orEmpty()
        }
        return data.filter { it in 0x21..0x7E }.map { it.toChar() }.joinToString("").takeLast(17)
            .takeIf { VIN.matches(it) }
    }

    /** "12.6V" becomes 12600. */
    fun voltageMilli(raw: String): Int? =
        VOLTS.find(raw)?.groupValues?.get(1)?.toDoubleOrNull()?.let { (it * 1000).roundToInt() }

    private val HEX = Regex("(?:[0-9A-F]{2})+")
    private val LENGTH = Regex("[0-9A-F]{3}")
    private val PIECE = Regex("[0-9A-F]:([0-9A-F]*)")
    private val VIN = Regex("[A-HJ-NPR-Z0-9]{17}")
    private val VOLTS = Regex("""(\d{1,2}\.\d+)\s*V""")
}
