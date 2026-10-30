package com.pishkener.app.core.hardware

import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.TransportType
import kotlinx.coroutines.flow.StateFlow

interface ObdTransport {
    val transportType: TransportType
    val connectionState: StateFlow<ObdConnectionState>
    val isConnected: Boolean

    suspend fun connect(targetAddressOrParam: String = ""): Result<Unit>
    suspend fun disconnect()
    suspend fun sendCommand(rawCommand: String, timeoutMs: Long = 2000): Result<String>
    suspend fun sendRaw(data: ByteArray): Result<Unit>
    suspend fun readRaw(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Long = 2000): Result<Int>
}
