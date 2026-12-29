package com.pishkener.app.core.hardware

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.pishkener.app.core.model.BluetoothDeviceInfo
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.TransportType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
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

    @Volatile
    private var socket: BluetoothSocket? = null
    @Volatile
    private var pendingSocket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null

    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val CONNECT_TIMEOUT_MS = 7_500L

        fun hasBluetoothConnectPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        private fun getAdapter(context: Context): BluetoothAdapter? {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            return manager?.adapter ?: @Suppress("DEPRECATION") BluetoothAdapter.getDefaultAdapter()
        }

        @SuppressLint("MissingPermission")
        fun getPairedDevices(context: Context): List<BluetoothDeviceInfo> {
            return try {
                if (!hasBluetoothConnectPermission(context)) return emptyList()
                val adapter = getAdapter(context) ?: return emptyList()
                if (!adapter.isEnabled) return emptyList()
                adapter.bondedDevices.map { dev ->
                    val devName = dev.name ?: "Unknown Device"
                    val isObd = devName.contains("OBD", ignoreCase = true) ||
                        devName.contains("ELM", ignoreCase = true) ||
                        devName.contains("Link", ignoreCase = true) ||
                        devName.contains("Vgate", ignoreCase = true) ||
                        devName.contains("vLinker", ignoreCase = true) ||
                        devName.contains("Viecar", ignoreCase = true) ||
                        devName.contains("KONNWEI", ignoreCase = true) ||
                        devName.contains("VGATE", ignoreCase = true)
                    BluetoothDeviceInfo(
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

    private fun fail(message: String): Result<Unit> {
        _connectionState.value = ObdConnectionState.Error(message)
        return Result.failure(IllegalStateException(message))
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect(targetAddressOrParam: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (!hasBluetoothConnectPermission(context)) {
                return@withContext fail("Bluetooth permission required — grant Nearby Devices access")
            }

            val adapter = getAdapter(context)
                ?: return@withContext fail("Bluetooth is not supported on this device")

            if (!adapter.isEnabled) {
                return@withContext fail("Bluetooth is turned off")
            }

            val device: BluetoothDevice = if (targetAddressOrParam.isNotBlank()) {
                runCatching { adapter.getRemoteDevice(targetAddressOrParam) }
                    .getOrElse { return@withContext fail("Invalid Bluetooth address: $targetAddressOrParam") }
            } else {
                val bonded = adapter.bondedDevices.orEmpty()
                bonded.firstOrNull {
                    val n = it.name.orEmpty()
                    n.contains("OBD", ignoreCase = true) ||
                        n.contains("ELM", ignoreCase = true) ||
                        n.contains("Link", ignoreCase = true) ||
                        n.contains("Vgate", ignoreCase = true) ||
                        n.contains("vLinker", ignoreCase = true) ||
                        n.contains("Viecar", ignoreCase = true)
                } ?: return@withContext fail("No paired OBD-II adapter found — pick one in Settings")
            }

            val label = device.name ?: device.address
            _connectionState.value = ObdConnectionState.Connecting("Linking $label...", targetLabel = label)
            runCatching { adapter.cancelDiscovery() }

            val btSocket = connectWithFallback(device)
            pendingSocket = null
            socket = btSocket
            inputStream = btSocket.inputStream
            outputStream = btSocket.outputStream

            _connectionState.value = ObdConnectionState.Connected(
                transport = TransportType.BLUETOOTH_SPP,
                adapterName = label,
                protocolName = "Bluetooth Classic SPP",
                isEcuResponding = false
            )
            Result.success(Unit)
        } catch (ce: CancellationException) {
            closeSocketsQuietly()
            _connectionState.value = ObdConnectionState.Disconnected
            throw ce
        } catch (e: Exception) {
            closeSocketsQuietly()
            val msg = when {
                e.message?.contains("read failed", ignoreCase = true) == true ->
                    "Adapter unreachable — make sure dongle is plugged in and powered"
                e.message?.contains("timeout", ignoreCase = true) == true ->
                    "Connection timed out — adapter did not respond"
                else -> e.message ?: "Bluetooth connection failed"
            }
            _connectionState.value = ObdConnectionState.Error(msg)
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectWithFallback(device: BluetoothDevice): BluetoothSocket {
        val strategies: List<() -> BluetoothSocket> = listOf(
            { device.createRfcommSocketToServiceRecord(SPP_UUID) },
            { device.createInsecureRfcommSocketToServiceRecord(SPP_UUID) },
            {
                val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                method.invoke(device, 1) as BluetoothSocket
            }
        )

        var lastError: Exception? = null
        for (factory in strategies) {
            var candidate: BluetoothSocket? = null
            try {
                candidate = factory()
                val sock = candidate
                pendingSocket = sock
                var timedOut = false
                coroutineScope {
                    val watchdog = launch {
                        delay(CONNECT_TIMEOUT_MS)
                        timedOut = true
                        runCatching { sock.close() }
                    }
                    try {
                        sock.connect()
                    } finally {
                        watchdog.cancel()
                    }
                }
                if (timedOut || !sock.isConnected) {
                    throw IOException("Bluetooth connection timeout")
                }
                return sock
            } catch (ce: CancellationException) {
                runCatching { candidate?.close() }
                throw ce
            } catch (e: Exception) {
                lastError = e
                runCatching { candidate?.close() }
                pendingSocket = null
            }
        }
        throw lastError ?: IOException("Unable to open RFCOMM socket to OBD adapter")
    }

    private fun closeSocketsQuietly() {
        runCatching { pendingSocket?.close() }
        runCatching { inputStream?.close() }
        runCatching { outputStream?.close() }
        runCatching { socket?.close() }
        pendingSocket = null
        inputStream = null
        outputStream = null
        socket = null
    }

    override suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        closeSocketsQuietly()
        _connectionState.value = ObdConnectionState.Disconnected
    }

    override suspend fun sendCommand(rawCommand: String, timeoutMs: Long): Result<String> = withContext(Dispatchers.IO) {
        val out = outputStream ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        val input = inputStream ?: return@withContext Result.failure(IllegalStateException("Not connected"))

        try {
            ObdStreamReader.drainStaleInput(input)
            val cmd = (rawCommand.trim() + "\r").toByteArray(Charsets.US_ASCII)
            out.write(cmd)
            out.flush()

            val cleaned = ObdStreamReader.readUntilPrompt(input, timeoutMs, rawCommand)
            Result.success(cleaned)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            closeSocketsQuietly()
            _connectionState.value = ObdConnectionState.Error("Bluetooth link lost")
            Result.failure(e)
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
        } catch (e: IOException) {
            closeSocketsQuietly()
            _connectionState.value = ObdConnectionState.Error("Bluetooth link lost")
            Result.failure(e)
        }
    }

    override suspend fun readRaw(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Long): Result<Int> = withContext(Dispatchers.IO) {
        val input = inputStream ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        try {
            val read = input.read(buffer, offset, length)
            if (read == -1) throw IOException("OBD stream closed")
            Result.success(read)
        } catch (e: IOException) {
            closeSocketsQuietly()
            _connectionState.value = ObdConnectionState.Error("Bluetooth link lost")
            Result.failure(e)
        }
    }
}
