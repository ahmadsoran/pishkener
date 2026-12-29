package com.pishkener.app.core.hardware

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Build
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.TransportType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException

class UsbSerialTransport(
    private val context: Context,
    private val preferredBaudRates: List<Int> = listOf(115200, 38400)
) : ObdTransport {

    override val transportType: TransportType = TransportType.USB_SERIAL

    private val _connectionState = MutableStateFlow<ObdConnectionState>(ObdConnectionState.Disconnected)
    override val connectionState: StateFlow<ObdConnectionState> = _connectionState.asStateFlow()

    override val isConnected: Boolean
        get() = _connectionState.value is ObdConnectionState.Connected && port?.isOpen == true

    @Volatile
    private var port: UsbSerialPort? = null

    private fun fail(message: String): Result<Unit> {
        _connectionState.value = ObdConnectionState.Error(message)
        return Result.failure(IllegalStateException(message))
    }

    override suspend fun connect(targetAddressOrParam: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            _connectionState.value = ObdConnectionState.Connecting("Probing USB OBD cable...")
            val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
            val availableDrivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)

            if (availableDrivers.isEmpty()) {
                return@withContext fail("No USB OBD-II serial adapter detected")
            }

            val driver = availableDrivers[0]
            if (!usbManager.hasPermission(driver.device)) {
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val pi = PendingIntent.getBroadcast(context, 0, Intent("com.pishkener.app.USB_PERMISSION"), flags)
                usbManager.requestPermission(driver.device, pi)
                return@withContext fail("Grant USB permission dialog, then tap Connect again")
            }

            val connection = usbManager.openDevice(driver.device)
                ?: return@withContext fail("Could not open USB device (busy or permission denied)")

            val serialPort = driver.ports[0]
            serialPort.open(connection)
            val baudToUse = probeBaudRate(serialPort)
            runCatching { serialPort.purgeHwBuffers(true, true) }

            port = serialPort
            _connectionState.value = ObdConnectionState.Connected(
                transport = TransportType.USB_SERIAL,
                adapterName = driver.device.productName ?: "USB OBD Adapter",
                protocolName = "USB Serial ($baudToUse baud)",
                isEcuResponding = false
            )
            Result.success(Unit)
        } catch (ce: CancellationException) {
            closeQuietly()
            _connectionState.value = ObdConnectionState.Disconnected
            throw ce
        } catch (e: Exception) {
            closeQuietly()
            _connectionState.value = ObdConnectionState.Error(e.message ?: "USB connection failed")
            Result.failure(e)
        }
    }

    private fun probeBaudRate(serialPort: UsbSerialPort): Int {
        val probeCmd = "ATI\r".toByteArray(Charsets.US_ASCII)
        val buf = ByteArray(128)
        for (baud in preferredBaudRates) {
            try {
                serialPort.setParameters(baud, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
                runCatching { serialPort.purgeHwBuffers(true, true) }
                serialPort.write(probeCmd, 300)
                val sb = StringBuilder()
                val deadline = System.currentTimeMillis() + 350L
                while (System.currentTimeMillis() < deadline) {
                    val len = serialPort.read(buf, 30)
                    if (len > 0) {
                        sb.append(String(buf, 0, len, Charsets.US_ASCII))
                        if (sb.contains("ELM", ignoreCase = true) || sb.contains(">")) return baud
                    }
                }
            } catch (_: Exception) {
                // try next baud
            }
        }
        val fallback = preferredBaudRates.lastOrNull() ?: 38400
        runCatching {
            serialPort.setParameters(fallback, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
        }
        return fallback
    }

    private fun closeQuietly() {
        runCatching { port?.close() }
        port = null
    }

    override suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        closeQuietly()
        _connectionState.value = ObdConnectionState.Disconnected
    }

    override suspend fun sendCommand(rawCommand: String, timeoutMs: Long): Result<String> = withContext(Dispatchers.IO) {
        val p = port ?: return@withContext Result.failure(IllegalStateException("USB not connected"))
        try {
            runCatching { p.purgeHwBuffers(true, false) }
            val cmd = (rawCommand.trim() + "\r").toByteArray(Charsets.US_ASCII)
            p.write(cmd, 500)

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
            val buffer = ByteArray(256)

            while (System.currentTimeMillis() < deadlineMs) {
                val len = p.read(buffer, 15)
                if (len > 0) {
                    val text = String(buffer, 0, len, Charsets.US_ASCII)
                    sb.append(text)
                    if (text.indexOf('>') >= 0) break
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

            Result.success(sb.toString().replace(">", "").replace("\r", "\n").trim())
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            closeQuietly()
            _connectionState.value = ObdConnectionState.Error("USB cable disconnected")
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun sendRaw(data: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        val p = port ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        try {
            p.write(data, 500)
            Result.success(Unit)
        } catch (e: IOException) {
            closeQuietly()
            _connectionState.value = ObdConnectionState.Error("USB cable disconnected")
            Result.failure(e)
        }
    }

    override suspend fun readRaw(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Long): Result<Int> = withContext(Dispatchers.IO) {
        val p = port ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        try {
            val read = p.read(buffer, timeoutMs.toInt())
            Result.success(read)
        } catch (e: IOException) {
            closeQuietly()
            _connectionState.value = ObdConnectionState.Error("USB cable disconnected")
            Result.failure(e)
        }
    }
}
