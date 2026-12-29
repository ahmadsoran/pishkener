package com.pishkener.app.core.hardware

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.TransportType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

class BleUartTransport(
    private val context: Context
) : ObdTransport {

    override val transportType: TransportType = TransportType.BLE_UART

    private val _connectionState = MutableStateFlow<ObdConnectionState>(ObdConnectionState.Disconnected)
    override val connectionState: StateFlow<ObdConnectionState> = _connectionState.asStateFlow()

    override val isConnected: Boolean
        get() = _connectionState.value is ObdConnectionState.Connected && bluetoothGatt != null

    @Volatile
    private var bluetoothGatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private var notifyCharacteristic: BluetoothGattCharacteristic? = null
    private val incomingChunks = Channel<String>(Channel.UNLIMITED)

    companion object {
        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

        private data class BleProfile(
            val label: String,
            val serviceUuid: UUID,
            val writeUuid: UUID,
            val notifyUuid: UUID
        )

        private val KNOWN_PROFILES = listOf(
            // Nordic UART (NUS)
            BleProfile(
                label = "BLE Nordic UART",
                serviceUuid = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E"),
                writeUuid = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E"),
                notifyUuid = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
            ),
            // Vgate / vLinker / Viecar / generic ELM327 BLE
            BleProfile(
                label = "BLE OBD-II (FFF0)",
                serviceUuid = UUID.fromString("0000FFF0-0000-1000-8000-00805F9B34FB"),
                writeUuid = UUID.fromString("0000FFF2-0000-1000-8000-00805F9B34FB"),
                notifyUuid = UUID.fromString("0000FFF1-0000-1000-8000-00805F9B34FB")
            ),
            // ISO / OBDLink CX style
            BleProfile(
                label = "BLE OBD-II (18F0)",
                serviceUuid = UUID.fromString("000018F0-0000-1000-8000-00805F9B34FB"),
                writeUuid = UUID.fromString("00002AF1-0000-1000-8000-00805F9B34FB"),
                notifyUuid = UUID.fromString("00002AF0-0000-1000-8000-00805F9B34FB")
            ),
            // HM-10 / transparent serial clones
            BleProfile(
                label = "BLE Serial (FFE0)",
                serviceUuid = UUID.fromString("0000FFE0-0000-1000-8000-00805F9B34FB"),
                writeUuid = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB"),
                notifyUuid = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB")
            )
        )
    }

    private fun fail(message: String): Result<Unit> {
        _connectionState.value = ObdConnectionState.Error(message)
        return Result.failure(IllegalStateException(message))
    }

    private fun hasPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun drainChunks() {
        while (incomingChunks.tryReceive().isSuccess) {
            // discard stale frames
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect(targetAddressOrParam: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (!hasPermission()) {
                return@withContext fail("Bluetooth permission required — grant Nearby Devices access")
            }
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter: BluetoothAdapter = manager?.adapter
                ?: @Suppress("DEPRECATION") BluetoothAdapter.getDefaultAdapter()
                ?: return@withContext fail("Bluetooth is not available on this device")

            if (!adapter.isEnabled) {
                return@withContext fail("Bluetooth is turned off")
            }
            if (targetAddressOrParam.isBlank()) {
                return@withContext fail("Select a BLE OBD-II device in Settings first")
            }

            val device: BluetoothDevice = runCatching { adapter.getRemoteDevice(targetAddressOrParam) }
                .getOrElse { return@withContext fail("Invalid BLE address: $targetAddressOrParam") }

            val label = device.name ?: device.address
            _connectionState.value = ObdConnectionState.Connecting("Connecting BLE $label...", targetLabel = label)
            val readyChannel = Channel<Result<String>>(1)

            val gattCallback = object : BluetoothGattCallback() {
                override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                    if (newState == BluetoothProfile.STATE_CONNECTED) {
                        runCatching { gatt.requestMtu(185) }
                        gatt.discoverServices()
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        val wasConnected = _connectionState.value is ObdConnectionState.Connected
                        bluetoothGatt = null
                        writeCharacteristic = null
                        notifyCharacteristic = null
                        _connectionState.value = if (wasConnected) {
                            ObdConnectionState.Error("BLE adapter disconnected")
                        } else {
                            ObdConnectionState.Error("BLE connection closed (status $status)")
                        }
                        readyChannel.trySend(Result.failure(IllegalStateException("BLE disconnected (status $status)")))
                    }
                }

                override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        readyChannel.trySend(Result.failure(IllegalStateException("BLE service discovery failed ($status)")))
                        return
                    }
                    val matched = KNOWN_PROFILES.firstNotNullOfOrNull { profile ->
                        val svc = gatt.getService(profile.serviceUuid) ?: return@firstNotNullOfOrNull null
                        val w = svc.getCharacteristic(profile.writeUuid)
                        val n = svc.getCharacteristic(profile.notifyUuid)
                        if (w != null && n != null) Triple(profile.label, w, n) else null
                    }
                    if (matched == null) {
                        readyChannel.trySend(Result.failure(IllegalStateException("No compatible BLE OBD GATT service found")))
                        return
                    }
                    val (protoLabel, wChar, nChar) = matched
                    writeCharacteristic = wChar
                    notifyCharacteristic = nChar
                    gatt.setCharacteristicNotification(nChar, true)

                    val cccd = nChar.getDescriptor(CCCD_UUID)
                    if (cccd != null) {
                        val writeOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothGatt.GATT_SUCCESS
                        } else {
                            @Suppress("DEPRECATION")
                            cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                            @Suppress("DEPRECATION")
                            gatt.writeDescriptor(cccd)
                        }
                        if (!writeOk) {
                            readyChannel.trySend(Result.success(protoLabel))
                        }
                    } else {
                        readyChannel.trySend(Result.success(protoLabel))
                    }
                }

                override fun onDescriptorWrite(
                    gatt: BluetoothGatt,
                    descriptor: BluetoothGattDescriptor,
                    status: Int
                ) {
                    if (descriptor.uuid == CCCD_UUID) {
                        readyChannel.trySend(Result.success("BLE GATT UART"))
                    }
                }

                override fun onCharacteristicChanged(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic,
                    value: ByteArray
                ) {
                    incomingChunks.trySend(String(value, Charsets.US_ASCII))
                }

                @Deprecated("Deprecated in Java")
                override fun onCharacteristicChanged(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic
                ) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        @Suppress("DEPRECATION")
                        val value = characteristic.value ?: return
                        incomingChunks.trySend(String(value, Charsets.US_ASCII))
                    }
                }
            }

            drainChunks()
            bluetoothGatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            val result = withTimeoutOrNull(9_000L) { readyChannel.receive() }
                ?: Result.failure(IllegalStateException("BLE connection timed out"))

            if (result.isSuccess && bluetoothGatt != null) {
                _connectionState.value = ObdConnectionState.Connected(
                    transport = TransportType.BLE_UART,
                    adapterName = label,
                    protocolName = result.getOrDefault("BLE GATT UART"),
                    isEcuResponding = false
                )
                Result.success(Unit)
            } else {
                val errMsg = result.exceptionOrNull()?.message ?: "BLE adapter unreachable"
                closeGattQuietly()
                _connectionState.value = ObdConnectionState.Error(errMsg)
                Result.failure(IllegalStateException(errMsg))
            }
        } catch (ce: CancellationException) {
            closeGattQuietly()
            _connectionState.value = ObdConnectionState.Disconnected
            throw ce
        } catch (e: Exception) {
            closeGattQuietly()
            _connectionState.value = ObdConnectionState.Error(e.message ?: "BLE connection error")
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeGattQuietly() {
        runCatching {
            bluetoothGatt?.disconnect()
            bluetoothGatt?.close()
        }
        bluetoothGatt = null
        writeCharacteristic = null
        notifyCharacteristic = null
    }

    override suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        closeGattQuietly()
        drainChunks()
        _connectionState.value = ObdConnectionState.Disconnected
    }

    @SuppressLint("MissingPermission")
    private fun writeBytes(gatt: BluetoothGatt, ch: BluetoothGattCharacteristic, bytes: ByteArray): Boolean {
        val writeType = if ((ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(ch, bytes, writeType) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            ch.writeType = writeType
            @Suppress("DEPRECATION")
            ch.value = bytes
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(ch)
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun sendCommand(rawCommand: String, timeoutMs: Long): Result<String> = withContext(Dispatchers.IO) {
        val gatt = bluetoothGatt ?: return@withContext Result.failure(IllegalStateException("BLE not connected"))
        val wChar = writeCharacteristic ?: return@withContext Result.failure(IllegalStateException("BLE characteristic not ready"))

        try {
            drainChunks()
            val bytes = (rawCommand.trim() + "\r").toByteArray(Charsets.US_ASCII)
            if (!writeBytes(gatt, wChar, bytes)) {
                return@withContext Result.failure(IllegalStateException("BLE write failed"))
            }

            val trimmedCmd = rawCommand.trim().uppercase()
            val effectiveTimeout = when {
                trimmedCmd == "ATZ" -> maxOf(timeoutMs, 3_500L)
                trimmedCmd.startsWith("ATSI") -> maxOf(timeoutMs, 8_000L)
                trimmedCmd.startsWith("AT") -> maxOf(timeoutMs, 1_500L)
                trimmedCmd == "03" || trimmedCmd == "04" || trimmedCmd == "07" || trimmedCmd == "0A" ->
                    maxOf(timeoutMs, 8_000L)
                trimmedCmd.startsWith("09") || trimmedCmd.startsWith("02") -> maxOf(timeoutMs, 6_000L)
                trimmedCmd.startsWith("01") || trimmedCmd.startsWith("22") -> maxOf(timeoutMs, 2_000L)
                else -> timeoutMs.coerceAtLeast(1_500L)
            }

            val sb = StringBuilder(64)
            var deadlineMs = System.currentTimeMillis() + effectiveTimeout
            var extended = false
            var busInitExtended = false

            while (System.currentTimeMillis() < deadlineMs && bluetoothGatt != null) {
                val remain = (deadlineMs - System.currentTimeMillis()).coerceIn(10L, 120L)
                val chunk = withTimeoutOrNull(remain) { incomingChunks.receive() }
                if (chunk != null) {
                    sb.append(chunk)
                    if (chunk.indexOf('>') >= 0) break
                    if (!extended && sb.contains("SEARCHING", ignoreCase = true)) {
                        extended = true
                        deadlineMs = maxOf(deadlineMs, System.currentTimeMillis() + 12_000L)
                    }
                    if (!busInitExtended && sb.contains("BUS INIT", ignoreCase = true)) {
                        busInitExtended = true
                        deadlineMs = maxOf(deadlineMs, System.currentTimeMillis() + 8_000L)
                    }
                }
            }

            if (bluetoothGatt == null) {
                return@withContext Result.failure(IllegalStateException("BLE link lost"))
            }
            Result.success(sb.toString().replace(">", "").replace("\r", "\n").trim())
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun sendRaw(data: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        val gatt = bluetoothGatt ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        val wChar = writeCharacteristic ?: return@withContext Result.failure(IllegalStateException("Not ready"))
        if (writeBytes(gatt, wChar, data)) Result.success(Unit)
        else Result.failure(IllegalStateException("BLE raw write failed"))
    }

    override suspend fun readRaw(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Long): Result<Int> {
        return Result.failure(UnsupportedOperationException("Use sendCommand in BLE"))
    }
}
