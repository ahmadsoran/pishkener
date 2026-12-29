package com.pishkener.app.core.hardware

import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.TransportType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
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
        get() = _connectionState.value is ObdConnectionState.Connected && socket?.isConnected == true && socket?.isClosed == false

    @Volatile
    private var socket: Socket? = null
    @Volatile
    private var pendingSocket: Socket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null

    override suspend fun connect(targetAddressOrParam: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val (host, port) = if (targetAddressOrParam.contains(":")) {
                val parts = targetAddressOrParam.split(":")
                parts[0].trim() to (parts.getOrNull(1)?.trim()?.toIntOrNull() ?: defaultPort)
            } else if (targetAddressOrParam.isNotBlank()) {
                targetAddressOrParam.trim() to defaultPort
            } else {
                defaultHost.trim() to defaultPort
            }

            if (host.isBlank()) {
                val msg = "Enter WiFi OBD host IP in Settings"
                _connectionState.value = ObdConnectionState.Error(msg)
                return@withContext Result.failure(IllegalArgumentException(msg))
            }

            _connectionState.value = ObdConnectionState.Connecting("Linking $host:$port...", targetLabel = "$host:$port")
            val s = Socket()
            pendingSocket = s
            s.tcpNoDelay = true // Disable Nagle's algorithm to eliminate 40-200ms stalls per PID
            s.connect(InetSocketAddress(host, port), 4_000)
            s.soTimeout = 3_000

            pendingSocket = null
            socket = s
            inputStream = s.getInputStream()
            outputStream = s.getOutputStream()

            _connectionState.value = ObdConnectionState.Connected(
                transport = TransportType.WIFI_TCP,
                adapterName = "WiFi OBD ($host:$port)",
                protocolName = "WiFi TCP Stream",
                isEcuResponding = false
            )
            Result.success(Unit)
        } catch (ce: CancellationException) {
            closeQuietly()
            _connectionState.value = ObdConnectionState.Disconnected
            throw ce
        } catch (e: Exception) {
            closeQuietly()
            val msg = e.message ?: "WiFi OBD adapter unreachable"
            _connectionState.value = ObdConnectionState.Error(msg)
            Result.failure(e)
        }
    }

    private fun closeQuietly() {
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
        closeQuietly()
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
            closeQuietly()
            _connectionState.value = ObdConnectionState.Error("WiFi OBD link lost")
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
            closeQuietly()
            _connectionState.value = ObdConnectionState.Error("WiFi OBD link lost")
            Result.failure(e)
        }
    }

    override suspend fun readRaw(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Long): Result<Int> = withContext(Dispatchers.IO) {
        val input = inputStream ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        try {
            val read = input.read(buffer, offset, length)
            if (read == -1) throw IOException("WiFi OBD stream closed")
            Result.success(read)
        } catch (e: IOException) {
            closeQuietly()
            _connectionState.value = ObdConnectionState.Error("WiFi OBD link lost")
            Result.failure(e)
        }
    }
}
