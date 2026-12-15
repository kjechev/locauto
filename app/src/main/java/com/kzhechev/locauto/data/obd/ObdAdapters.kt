package com.kzhechev.locauto.data.obd

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.kzhechev.locauto.core.obd.ObdLink
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class ObdAdapter(val name: String, val address: String, val looksRight: Boolean)

/** Bluetooth OBD2 adapters the user has already paired in the phone's settings. */
@Singleton
class ObdAdapters @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val bluetooth get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    fun allowed(): Boolean = Build.VERSION.SDK_INT < 31 || ContextCompat.checkSelfPermission(
        context, Manifest.permission.BLUETOOTH_CONNECT,
    ) == PackageManager.PERMISSION_GRANTED

    fun enabled(): Boolean = bluetooth?.isEnabled == true || DemoObd.adapter != null

    /** Likely adapters first. */
    @SuppressLint("MissingPermission") // Guarded by allowed().
    fun paired(): List<ObdAdapter> {
        if (!allowed()) return emptyList()
        val devices = bluetooth?.takeIf { it.isEnabled }?.bondedDevices.orEmpty()
            .filter { it.type != BluetoothDevice.DEVICE_TYPE_LE }
            .map { device ->
                val name = device.name ?: device.address
                ObdAdapter(name, device.address, NAMES.any { name.contains(it, ignoreCase = true) })
            }
        return (listOfNotNull(DemoObd.adapter) + devices).sortedWith(compareBy({ !it.looksRight }, { it.name }))
    }

    /** @throws IOException when the adapter is out of reach. */
    @SuppressLint("MissingPermission") // Only reached with a device from paired().
    suspend fun connect(address: String): ObdLink {
        if (address == DemoObd.adapter?.address) return DemoObd.link()
        val device = bluetooth?.takeIf { allowed() }?.getRemoteDevice(address) ?: throw IOException("no Bluetooth")
        // Many cheap adapters refuse the secure variant.
        return try {
            connect(device.createRfcommSocketToServiceRecord(SERIAL_PORT))
        } catch (_: IOException) {
            connect(device.createInsecureRfcommSocketToServiceRecord(SERIAL_PORT))
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun connect(socket: BluetoothSocket): ObdLink = coroutineScope {
        // connect() ignores cancellation; closing the socket is what stops it.
        val watchdog = launch {
            try {
                delay(CONNECT_TIMEOUT)
            } finally {
                if (!socket.isConnected) runCatching { socket.close() }
            }
        }
        try {
            withContext(Dispatchers.IO) { socket.connect() }
            BluetoothLink(socket)
        } catch (e: IOException) {
            runCatching { socket.close() }
            throw e
        } finally {
            watchdog.cancel()
        }
    }

    private companion object {
        val SERIAL_PORT: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        val NAMES = listOf("obd", "elm", "v-link", "vlink", "icar", "vgate", "veepeak", "carista", "konnwei")
        const val CONNECT_TIMEOUT = 12_000L
    }
}

private class BluetoothLink(private val socket: BluetoothSocket) : ObdLink {
    override suspend fun send(command: String, timeoutMillis: Long): String = withContext(Dispatchers.IO) {
        val input = socket.inputStream
        // Leftovers of an earlier answer must not be taken for this one.
        while (input.available() > 0) input.read()
        socket.outputStream.write("$command\r".toByteArray(Charsets.US_ASCII))
        socket.outputStream.flush()
        val answer = StringBuilder()
        val complete = withTimeoutOrNull(timeoutMillis) {
            while (!answer.endsWith('>')) {
                if (input.available() > 0) answer.append(input.read().toChar()) else delay(15)
            }
        } != null
        if (!complete) throw IOException("no answer to $command")
        answer.toString()
    }

    override fun close() {
        runCatching { socket.close() }
    }
}
