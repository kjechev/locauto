package com.kzhechev.locauto.core

import com.kzhechev.locauto.core.obd.CarSilentException
import com.kzhechev.locauto.core.obd.ElmParser
import com.kzhechev.locauto.core.obd.ObdData
import com.kzhechev.locauto.core.obd.ObdLink
import com.kzhechev.locauto.core.obd.ObdOdometer
import com.kzhechev.locauto.core.obd.ObdSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObdTest {
    @Test fun `supported values are read from the bit mask`() {
        assertEquals(setOf(0x01, 0x05, 0x20), ElmParser.supported("41 00 88 00 00 01\r\r>", 0))
        // Two control units answering at once.
        assertEquals(setOf(0x01, 0x03), ElmParser.supported("410080000000\r410020000000\r>", 0))
        assertEquals(emptySet<Int>(), ElmParser.supported("UNABLE TO CONNECT\r\r>", 0))
    }

    @Test fun `a value is taken from the unit that has it`() {
        assertEquals(listOf(0x7B), ElmParser.pid("SEARCHING...\r41057B\r\r>", 5, 1))
        assertNull(ElmParser.pid("NO DATA\r\r>", 5, 1))
        assertNull(ElmParser.pid("410C1AF8\r>", 5, 1))
        assertNull("cut short", ElmParser.pid("4131\r>", 0x31, 2))
    }

    @Test fun `fault codes on CAN, older cars and long answers`() {
        assertEquals(listOf("P0133", "P0420"), ElmParser.faultCodes("430201330420\r\r>", 3))
        assertEquals(listOf("P0133", "C1234"), ElmParser.faultCodes("43013352340000\r>", 3))
        assertEquals(
            listOf("P0101", "P0102", "P0103", "U0104"),
            ElmParser.faultCodes("00A\r0:430401010102\r1:0103C1040000\r>", 3),
        )
        assertEquals(emptyList<String>(), ElmParser.faultCodes("4300\r>", 3))
        assertEquals(emptyList<String>(), ElmParser.faultCodes("43000000000000\r>", 3))
        assertEquals(emptyList<String>(), ElmParser.faultCodes("NO DATA\r>", 3))
        assertNull(ElmParser.faultCodes("CAN ERROR\r>", 3))
    }

    @Test fun `VIN on CAN and on older cars`() {
        assertEquals("W0L0AHL4855000001", ElmParser.vin(CAN_VIN))
        val old = "49020100000057\r490202304C3041\r490203484C3438\r49020435353030\r49020530303031\r>"
        assertEquals("W0L0AHL4855000001", ElmParser.vin(old))
        assertNull(ElmParser.vin("NO DATA\r>"))
    }

    @Test fun `voltage`() {
        assertEquals(12_600, ElmParser.voltageMilli("12.6V\r\r>"))
        assertNull(ElmParser.voltageMilli("?\r>"))
    }

    private class FakeCar(private val answers: Map<String, String>) : ObdLink {
        val asked = mutableListOf<String>()
        override suspend fun send(command: String, timeoutMillis: Long): String {
            asked += command
            return (answers[command] ?: if (command.startsWith("AT")) "OK" else "NO DATA") + "\r\r>"
        }
        override fun close() = Unit
    }

    @Test fun `a whole sync`() = runTest {
        val car = FakeCar(
            mapOf(
                "ATRV" to "14.1V", "0100" to "410088000001", "0120" to "412080028001",
                "0140" to "414000000001", "0160" to "416000000001", "0180" to "418000000001", "01A0" to "41A004000000",
                "0101" to "410182076504", "0105" to "41057E", "0121" to "41210032", "012F" to "412F80", "0131" to "413104B0",
                "01A6" to "41A60012D687", "03" to "43010420", "0902" to CAN_VIN,
            ),
        )
        assertEquals(
            ObdData(
                vin = "W0L0AHL4855000001", odometerKm = 123_456, kmSinceCleared = 1_200, kmWithWarningLight = 50,
                warningLight = true, faultCodes = listOf("P0420"), pendingCodes = emptyList(), voltageMilli = 14_100,
                coolantC = 86, fuelPercent = 50,
            ),
            ObdSession(car).read(),
        )
        assertEquals("never asks to clear codes", false, "04" in car.asked)
    }

    @Test(expected = CarSilentException::class)
    fun `ignition off`() = runTest { ObdSession(FakeCar(mapOf("0100" to "UNABLE TO CONNECT"))).read() }

    @Test fun `odometer estimate`() {
        assertEquals(123, ObdOdometer.estimate(ObdData(odometerKm = 123, kmSinceCleared = 5), 100, 1))
        assertEquals(100_250, ObdOdometer.estimate(ObdData(kmSinceCleared = 1_250), 100_000, 1_000))
        assertNull("first sync", ObdOdometer.estimate(ObdData(kmSinceCleared = 1_250), null, null))
        assertNull("codes were cleared", ObdOdometer.estimate(ObdData(kmSinceCleared = 20), 100_000, 1_000))
        assertNull(ObdOdometer.estimate(ObdData(), 100_000, 1_000))
    }

    private companion object {
        const val CAN_VIN = "014\r0:49020157304C\r1:3041484C343835\r2:35303030303031\r\r>"
    }
}
