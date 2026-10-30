package com.pishkener.app.core.hardware

import android.content.Context
import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.TransportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class UsbSerialTransport(
    private val context: Context,
    private val baudRate: Int = 38400
) : ObdTransport {

    override val transportType: TransportType = TransportType.USB_SERIAL

    private val _connectionState = MutableStateFlow<ObdConnectionState>(ObdConnectionState.Disconnected)
    override val connectionState: StateFlow<ObdConnectionState> = _connectionState.asStateFlow()

    override val isConnected: Boolean
        get() = _connectionState.value is ObdConnectionState.Connected && port?.isOpen == true

    private var port: UsbSerialPort? = null

    override suspend fun connect(targetAddressOrParam: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            _connectionState.value = ObdConnectionState.Connecting("Probing USB Serial devices...")
            val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
            val availableDrivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)

            if (availableDrivers.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No USB Serial adapter found"))
            }

            val driver = availableDrivers[0]
            val connection = usbManager.openDevice(driver.device)
                ?: return@withContext Result.failure(IllegalStateException("USB permission denied or device busy"))

            val serialPort = driver.ports[0]
            serialPort.open(connection)
            serialPort.setParameters(baudRate, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)

            port = serialPort
            _connectionState.value = ObdConnectionState.Connected(
                transport = TransportType.USB_SERIAL,
                adapterName = driver.device.productName ?: "USB OBD Adapter",
                protocolName = "USB Serial (${baudRate} baud)"
            )
            Result.success(Unit)
        } catch (e: Exception) {
            disconnect()
            _connectionState.value = ObdConnectionState.Error(e.message ?: "USB connection failed")
            Result.failure(e)
        }
    }

    override suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        try {
            port?.close()
        } catch (_: Exception) {
        } finally {
            port = null
            _connectionState.value = ObdConnectionState.Disconnected
        }
    }

    override suspend fun sendCommand(rawCommand: String, timeoutMs: Long): Result<String> = withContext(Dispatchers.IO) {
        val p = port ?: return@withContext Result.failure(IllegalStateException("USB not connected"))
        try {
            val cmd = (rawCommand.trim() + "\r").toByteArray(Charsets.US_ASCII)
            p.write(cmd, 1000)

            val sb = java.lang.StringBuilder()
            val startMs = System.currentTimeMillis()
            val buffer = ByteArray(256)

            while (System.currentTimeMillis() - startMs < timeoutMs) {
                val len = p.read(buffer, 100)
                if (len > 0) {
                    val text = String(buffer, 0, len, Charsets.US_ASCII)
                    sb.append(text)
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

    override suspend fun sendRaw(data: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        val p = port ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        try {
            p.write(data, 1000)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun readRaw(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Long): Result<Int> = withContext(Dispatchers.IO) {
        val p = port ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        try {
            val read = p.read(buffer, timeoutMs.toInt())
            Result.success(read)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
