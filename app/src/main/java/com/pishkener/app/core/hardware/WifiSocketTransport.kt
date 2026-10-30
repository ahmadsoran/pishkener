package com.pishkener.app.core.hardware

import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.TransportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

class WifiSocketTransport(
    private val defaultHost: String = "192.168.0.10",
    private val defaultPort: Int = 35000
) : ObdTransport {

    override val transportType: TransportType = TransportType.WIFI_TCP

    private val _connectionState = MutableStateFlow<ObdConnectionState>(ObdConnectionState.Disconnected)
    override val connectionState: StateFlow<ObdConnectionState> = _connectionState.asStateFlow()

    override val isConnected: Boolean
        get() = _connectionState.value is ObdConnectionState.Connected && socket?.isConnected == true

    private var socket: Socket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null

    override suspend fun connect(targetAddressOrParam: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val (host, port) = if (targetAddressOrParam.contains(":")) {
                val parts = targetAddressOrParam.split(":")
                Pair(parts[0], parts[1].toIntOrNull() ?: defaultPort)
            } else if (targetAddressOrParam.isNotBlank()) {
                Pair(targetAddressOrParam, defaultPort)
            } else {
                Pair(defaultHost, defaultPort)
            }

            _connectionState.value = ObdConnectionState.Connecting("Connecting to TCP $host:$port...")
            val s = Socket()
            s.connect(InetSocketAddress(host, port), 5000)
            s.soTimeout = 3000

            socket = s
            inputStream = s.getInputStream()
            outputStream = s.getOutputStream()

            _connectionState.value = ObdConnectionState.Connected(
                transport = TransportType.WIFI_TCP,
                adapterName = "WiFi OBD-II ($host:$port)",
                protocolName = "WiFi TCP Stream"
            )
            Result.success(Unit)
        } catch (e: Exception) {
            disconnect()
            _connectionState.value = ObdConnectionState.Error(e.message ?: "WiFi TCP connection failed")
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
