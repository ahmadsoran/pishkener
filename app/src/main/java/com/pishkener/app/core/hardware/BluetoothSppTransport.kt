package com.pishkener.app.core.hardware

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.TransportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

class BluetoothSppTransport(
    private val context: Context
) : ObdTransport {

    override val transportType: TransportType = TransportType.BLUETOOTH_SPP

    private val _connectionState = MutableStateFlow<ObdConnectionState>(ObdConnectionState.Disconnected)
    override val connectionState: StateFlow<ObdConnectionState> = _connectionState.asStateFlow()

    override val isConnected: Boolean
        get() = _connectionState.value is ObdConnectionState.Connected && socket?.isConnected == true

    private var socket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null

    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        @SuppressLint("MissingPermission")
        fun getPairedDevices(context: Context): List<com.pishkener.app.core.model.BluetoothDeviceInfo> {
            return try {
                val adapter = BluetoothAdapter.getDefaultAdapter() ?: return emptyList()
                if (!adapter.isEnabled) return emptyList()
                adapter.bondedDevices.map { dev ->
                    val devName = dev.name ?: "Unknown Device"
                    val isObd = devName.contains("OBD", ignoreCase = true) ||
                            devName.contains("ELM", ignoreCase = true) ||
                            devName.contains("Link", ignoreCase = true) ||
                            devName.contains("Vgate", ignoreCase = true) ||
                            devName.contains("vLinker", ignoreCase = true) ||
                            devName.contains("Viecar", ignoreCase = true)
                    com.pishkener.app.core.model.BluetoothDeviceInfo(
                        name = devName,
                        address = dev.address,
                        isLikelyObd = isObd
                    )
                }.sortedByDescending { it.isLikelyObd }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }


    @SuppressLint("MissingPermission")
    override suspend fun connect(targetAddressOrParam: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            _connectionState.value = ObdConnectionState.Connecting("Locating Bluetooth Adapter...")
            val adapter = BluetoothAdapter.getDefaultAdapter()
                ?: return@withContext Result.failure(IllegalStateException("Device does not support Bluetooth"))

            if (!adapter.isEnabled) {
                return@withContext Result.failure(IllegalStateException("Bluetooth is disabled"))
            }

            _connectionState.value = ObdConnectionState.Connecting("Connecting to OBD-II device...")
            val device: BluetoothDevice = if (targetAddressOrParam.isNotBlank()) {
                adapter.getRemoteDevice(targetAddressOrParam)
            } else {
                // Find first paired OBD device
                adapter.bondedDevices.firstOrNull {
                    it.name?.contains("OBD", ignoreCase = true) == true ||
                            it.name?.contains("ELM", ignoreCase = true) == true ||
                            it.name?.contains("Link", ignoreCase = true) == true
                } ?: adapter.bondedDevices.firstOrNull()
                ?: return@withContext Result.failure(IllegalStateException("No paired Bluetooth OBD-II adapter found"))
            }

            val btSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            adapter.cancelDiscovery()
            btSocket.connect()

            socket = btSocket
            inputStream = btSocket.inputStream
            outputStream = btSocket.outputStream

            _connectionState.value = ObdConnectionState.Connected(
                transport = TransportType.BLUETOOTH_SPP,
                adapterName = device.name ?: device.address,
                protocolName = "Bluetooth Classic SPP"
            )
            Result.success(Unit)
        } catch (e: Exception) {
            disconnect()
            _connectionState.value = ObdConnectionState.Error(e.message ?: "Bluetooth connection failed")
            Result.failure(e)
        }
    }

    override suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        try {
            inputStream?.close()
            outputStream?.close()
            socket?.close()
        } catch (_: Exception) {
        } finally {
            inputStream = null
            outputStream = null
            socket = null
            _connectionState.value = ObdConnectionState.Disconnected
        }
    }

    override suspend fun sendCommand(rawCommand: String, timeoutMs: Long): Result<String> = withContext(Dispatchers.IO) {
        val out = outputStream ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        val input = inputStream ?: return@withContext Result.failure(IllegalStateException("Not connected"))

        try {
            val cmd = (rawCommand.trim() + "\r").toByteArray(Charsets.US_ASCII)
            out.write(cmd)
            out.flush()

            val sb = java.lang.StringBuilder()
            val startMs = System.currentTimeMillis()
            val buffer = ByteArray(256)

            while (System.currentTimeMillis() - startMs < timeoutMs) {
                if (input.available() > 0) {
                    val count = input.read(buffer)
                    if (count > 0) {
                        val chunk = String(buffer, 0, count, Charsets.US_ASCII)
                        sb.append(chunk)
                        if (sb.contains(">")) {
                            break
                        }
                    }
                } else {
                    kotlinx.coroutines.delay(15)
                }
            }

            val cleaned = sb.toString().replace(">", "").replace("\r", "\n").trim()
            Result.success(cleaned)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun sendRaw(data: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        val out = outputStream ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        try {
            out.write(data)
            out.flush()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun readRaw(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Long): Result<Int> = withContext(Dispatchers.IO) {
        val input = inputStream ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        try {
            val read = input.read(buffer, offset, length)
            Result.success(read)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
