package com.pishkener.app.core.hardware

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothProfile
import android.content.Context
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.TransportType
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

    private var bluetoothGatt: BluetoothGatt? = null
    private var rxCharacteristic: BluetoothGattCharacteristic? = null
    private var txCharacteristic: BluetoothGattCharacteristic? = null
    private val incomingChunks = Channel<String>(Channel.UNLIMITED)

    companion object {
        // Nordic UART Service (NUS)
        val NUS_SERVICE_UUID: UUID = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
        val NUS_RX_CHAR_UUID: UUID = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E") // App write -> Device
        val NUS_TX_CHAR_UUID: UUID = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E") // Device notify -> App
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect(targetAddressOrParam: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            _connectionState.value = ObdConnectionState.Connecting("Scanning for BLE GATT UART...")
            val adapter = BluetoothAdapter.getDefaultAdapter()
                ?: return@withContext Result.failure(IllegalStateException("Bluetooth not available"))

            if (targetAddressOrParam.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("BLE requires device MAC address"))
            }

            val device: BluetoothDevice = adapter.getRemoteDevice(targetAddressOrParam)
            val connectionChannel = Channel<Boolean>(1)

            val gattCallback = object : BluetoothGattCallback() {
                override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                    if (newState == BluetoothProfile.STATE_CONNECTED) {
                        gatt.discoverServices()
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        _connectionState.value = ObdConnectionState.Disconnected
                        connectionChannel.trySend(false)
                    }
                }

                override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                    val service = gatt.getService(NUS_SERVICE_UUID)
                    if (service != null) {
                        rxCharacteristic = service.getCharacteristic(NUS_RX_CHAR_UUID)
                        txCharacteristic = service.getCharacteristic(NUS_TX_CHAR_UUID)
                        if (txCharacteristic != null) {
                            gatt.setCharacteristicNotification(txCharacteristic, true)
                        }
                        _connectionState.value = ObdConnectionState.Connected(
                            transport = TransportType.BLE_UART,
                            adapterName = device.name ?: device.address,
                            protocolName = "BLE GATT UART"
                        )
                        connectionChannel.trySend(true)
                    } else {
                        connectionChannel.trySend(false)
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onCharacteristicChanged(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic
                ) {
                    val value = characteristic.value ?: return
                    val text = String(value, Charsets.US_ASCII)
                    incomingChunks.trySend(text)
                }
            }

            bluetoothGatt = device.connectGatt(context, false, gattCallback)
            val connected = withTimeoutOrNull(8000) { connectionChannel.receive() } ?: false
            if (connected) {
                Result.success(Unit)
            } else {
                disconnect()
                Result.failure(IllegalStateException("Failed to discover Nordic UART GATT service"))
            }
        } catch (e: Exception) {
            disconnect()
            _connectionState.value = ObdConnectionState.Error(e.message ?: "BLE error")
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        try {
            bluetoothGatt?.disconnect()
            bluetoothGatt?.close()
        } catch (_: Exception) {
        } finally {
            bluetoothGatt = null
            rxCharacteristic = null
            txCharacteristic = null
            _connectionState.value = ObdConnectionState.Disconnected
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun sendCommand(rawCommand: String, timeoutMs: Long): Result<String> = withContext(Dispatchers.IO) {
        val gatt = bluetoothGatt ?: return@withContext Result.failure(IllegalStateException("BLE not connected"))
        val rxChar = rxCharacteristic ?: return@withContext Result.failure(IllegalStateException("RX char not ready"))

        try {
            val bytes = (rawCommand.trim() + "\r").toByteArray(Charsets.US_ASCII)
            rxChar.value = bytes
            gatt.writeCharacteristic(rxChar)

            val sb = java.lang.StringBuilder()
            val startMs = System.currentTimeMillis()

            while (System.currentTimeMillis() - startMs < timeoutMs) {
                val chunk = withTimeoutOrNull(200) { incomingChunks.receive() }
                if (chunk != null) {
                    sb.append(chunk)
                    if (sb.contains(">")) {
                        break
                    }
                }
            }

            val cleaned = sb.toString().replace(">", "").replace("\r", "\n").trim()
            Result.success(cleaned)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun sendRaw(data: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        val gatt = bluetoothGatt ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        val rxChar = rxCharacteristic ?: return@withContext Result.failure(IllegalStateException("Not ready"))
        try {
            rxChar.value = data
            gatt.writeCharacteristic(rxChar)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun readRaw(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Long): Result<Int> {
        return Result.failure(UnsupportedOperationException("Use sendCommand in BLE"))
    }
}
