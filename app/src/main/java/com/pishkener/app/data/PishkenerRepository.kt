package com.pishkener.app.data

import android.content.Context
import androidx.room.withTransaction
import com.pishkener.app.core.database.PishkenerDatabase
import com.pishkener.app.core.database.VehicleDatabaseSeeder
import com.pishkener.app.core.database.entity.AIChatMessageEntity
import com.pishkener.app.core.database.entity.AIReportEntity
import com.pishkener.app.core.database.entity.CommandCategory
import com.pishkener.app.core.database.entity.DTCRecordEntity
import com.pishkener.app.core.database.entity.DriveTestProgressEntity
import com.pishkener.app.core.database.entity.DriveTestSessionEntity
import com.pishkener.app.core.database.entity.DriveTestStepEntity
import com.pishkener.app.core.database.entity.FreezeFrameEntity
import com.pishkener.app.core.database.entity.ScanSessionEntity
import com.pishkener.app.core.database.entity.TelemetryPointEntity
import com.pishkener.app.core.database.entity.EcuTuningProfileEntity
import com.pishkener.app.core.database.entity.VehicleCommandEntity
import com.pishkener.app.core.database.entity.VehicleEntity
import com.pishkener.app.core.hardware.BleUartTransport
import com.pishkener.app.core.hardware.BluetoothSppTransport
import com.pishkener.app.core.hardware.MockObdTransport
import com.pishkener.app.core.hardware.ObdTransport
import com.pishkener.app.core.hardware.UsbSerialTransport
import com.pishkener.app.core.hardware.WifiSocketTransport
import com.pishkener.app.core.model.AIDiagnosisResponse
import com.pishkener.app.core.model.BluetoothDeviceInfo
import com.pishkener.app.core.model.CarLogSummary
import com.pishkener.app.core.model.DtcCategory
import com.pishkener.app.core.model.DtcState
import com.pishkener.app.core.model.LiveSensorValue
import com.pishkener.app.core.model.MessageRole
import com.pishkener.app.core.model.ObdConnectionHealth
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.PidDefinition
import com.pishkener.app.core.model.SessionType
import com.pishkener.app.core.model.Severity
import com.pishkener.app.core.model.TuningCommandStep
import com.pishkener.app.core.model.TuningSuitability
import com.pishkener.app.core.model.TransportType
import com.pishkener.app.core.model.VehicleTuningSearchResult
import com.pishkener.app.core.preferences.AppPreferences
import com.pishkener.app.domain.ai.AiModelCatalog
import com.pishkener.app.domain.ai.AiModelOption
import com.pishkener.app.domain.ai.AiProvider
import com.pishkener.app.domain.ai.ChatMessage
import com.pishkener.app.domain.ai.DiagnosticEnvelope
import com.pishkener.app.domain.ai.GeminiAiService
import com.pishkener.app.domain.ai.GeminiModel
import com.pishkener.app.domain.ai.MechanicChatAssistant
import com.pishkener.app.domain.ai.VehicleProfileAiGenerator
import com.pishkener.app.domain.ai.VehicleProfileGenerationResult
import com.pishkener.app.domain.ai.VehicleTuningAiGenerator
import com.pishkener.app.domain.drivetest.DriveTestSnapshot
import com.pishkener.app.domain.drivetest.DriveTestState
import com.pishkener.app.domain.drivetest.DriveTestStateMachine
import com.pishkener.app.domain.drivetest.DriveTestStatus
import com.pishkener.app.domain.drivetest.DriveTestTelemetryInput
import com.pishkener.app.domain.ai.AiObdCommandAgent
import com.pishkener.app.domain.ai.PendingAiObdCommand
import com.pishkener.app.domain.obd.Elm327Engine
import com.pishkener.app.domain.obd.ObdProtocol
import com.pishkener.app.domain.obd.StandardObdSupportResult
import com.pishkener.app.domain.obd.TorqueStandardObdCatalog
import kotlinx.coroutines.CompletableDeferred
import com.pishkener.app.domain.pid.DtcDatabase
import com.pishkener.app.domain.pid.PidEquationParser
import com.pishkener.app.domain.pid.StandardPids
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

class PishkenerRepository(private val context: Context) {

    private val db = PishkenerDatabase.getInstance(context)
    val preferences = AppPreferences(context)
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private val limitedDispatcher = Dispatchers.IO.limitedParallelism(1)

    // Hardware transport & ELM327 Engine - initialized from user preferences (defaults to Bluetooth SPP)
    var currentTransport: ObdTransport = createTransport(preferences.transportType.value, preferences.deviceAddress.value)
        private set
    private var elmEngine = Elm327Engine(currentTransport)
    val equationParser = PidEquationParser()

    // State flows
    val connectionState: StateFlow<ObdConnectionState>
        get() = currentTransport.connectionState

    private val _connectionHealth = MutableStateFlow(ObdConnectionHealth())
    val connectionHealth: StateFlow<ObdConnectionHealth> = _connectionHealth.asStateFlow()

    private val _liveSensors = MutableStateFlow<Map<String, LiveSensorValue>>(emptyMap())
    val liveSensors: StateFlow<Map<String, LiveSensorValue>> = _liveSensors.asStateFlow()

    private val _activeVehicle = MutableStateFlow<VehicleEntity?>(null)
    val activeVehicle: StateFlow<VehicleEntity?> = _activeVehicle.asStateFlow()

    private val _activeSession = MutableStateFlow<ScanSessionEntity?>(null)
    val activeSession: StateFlow<ScanSessionEntity?> = _activeSession.asStateFlow()

    private val _availableCarLogs = MutableStateFlow<List<CarLogSummary>>(emptyList())
    val availableCarLogs: StateFlow<List<CarLogSummary>> = _availableCarLogs.asStateFlow()

    private val _standardObdSupportStatus = MutableStateFlow<StandardObdSupportResult?>(null)
    val standardObdSupportStatus: StateFlow<StandardObdSupportResult?> = _standardObdSupportStatus.asStateFlow()

    private val _pendingAiObdCommand = MutableStateFlow<PendingAiObdCommand?>(null)
    val pendingAiObdCommand: StateFlow<PendingAiObdCommand?> = _pendingAiObdCommand.asStateFlow()
    private var obdApprovalDeferred: CompletableDeferred<Boolean>? = null

    // AI & Chat services
    val geminiService = GeminiAiService()
    private val aiObdCommandAgent by lazy { AiObdCommandAgent(geminiService) }
    val chatAssistant = MechanicChatAssistant(
        liveSensorProvider = { pid -> _liveSensors.value[pid] },
        allSensorsProvider = { _liveSensors.value },
        activeDtcProvider = {
            val sId = _activeSession.value?.id
            if (sId != null) {
                runCatching {
                    db.dtcDao().getDtcsForSessionSync(sId).map { "${it.dtcCode}: ${it.standardTitle}" }
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
        },
        vehicleInfoProvider = {
            val v = _activeVehicle.value
            if (v != null) "${v.year} ${v.make} ${v.model} ${v.trim} (${v.engineCode})" else "No Vehicle Profile Selected"
        },
        obdLinkProvider = {
            val health = _connectionHealth.value
            when {
                !currentTransport.isConnected -> "Adapter not connected (tap Connect on dashboard)"
                health.isEcuResponding -> "ECU live — ${health.protocolName}, ${"%.1f".format(health.queriesPerSecond)} cmds/s"
                health.isSocketConnected -> "Adapter linked but ECU silent — run Link Diagnostic, ignition ON"
                else -> "Unknown link state"
            }
        }
    )

    // Vehicle Profile AI Generator & Database Access
    val vehicleProfileGenerator: VehicleProfileAiGenerator = VehicleProfileAiGenerator(geminiService, db)
    private val tuningAiGenerator = VehicleTuningAiGenerator(geminiService, db)
    val allVehicles: Flow<List<VehicleEntity>> = db.vehicleDao().getAllVehicles()

    private val _tuningSuitability = MutableStateFlow<TuningSuitability?>(null)
    val tuningSuitability: StateFlow<TuningSuitability?> = _tuningSuitability.asStateFlow()

    // Drive Test state machine - every change is mirrored into SQLite so the test survives restarts
    private val persistDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val driveJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _driveTestSaveError = MutableStateFlow<String?>(null)
    /** Non-null when the finished drive test could not be written to the log history. */
    val driveTestSaveError: StateFlow<String?> = _driveTestSaveError.asStateFlow()

    val driveTestMachine: DriveTestStateMachine = DriveTestStateMachine(
        onPersist = { snapshot ->
            scope.launch(persistDispatcher) {
                runCatching {
                    db.driveTestProgressDao().upsert(
                        DriveTestProgressEntity(snapshotJson = driveJson.encodeToString(snapshot))
                    )
                }
            }
        },
        onClearPersisted = {
            scope.launch(persistDispatcher) { runCatching { db.driveTestProgressDao().clear() } }
        },
        onTestFinished = { session, steps ->
            scope.launch { saveDriveTestLog(session, steps) }
        }
    )

    val driveTestState: StateFlow<DriveTestState>
        get() = driveTestMachine.state

    // Telemetry buffered ingestion queue
    private val telemetryQueue = ConcurrentLinkedQueue<TelemetryPointEntity>()
    private var pollingJob: Job? = null
    private var flushJob: Job? = null

    init {
        // Load stored multi-provider AI API keys, models, and active provider preferences
        AiProvider.values().forEach { provider ->
            val key = preferences.getApiKeyForProvider(provider)
            if (key.isNotBlank()) {
                geminiService.setProviderApiKey(provider, key)
                chatAssistant.setProviderApiKey(provider, key)
            }
            val modelId = preferences.getModelForProvider(provider)
            if (modelId.isNotBlank()) {
                geminiService.setProviderModel(provider, modelId)
                chatAssistant.setProviderModel(provider, modelId)
            }
        }
        val activeProv = preferences.aiProvider.value
        geminiService.setProvider(activeProv)
        chatAssistant.setProvider(activeProv)

        chatAssistant.enableGoogleSearch = preferences.googleSearchEnabled.value
        chatAssistant.enableLiveTools = preferences.liveToolsEnabled.value

        chatAssistant.onMessagePersist = { role, text ->
            scope.launch {
                runCatching {
                    val sId = _activeSession.value?.id
                    db.aiChatDao().insertMessage(
                        AIChatMessageEntity(
                            conversationId = "general",
                            sessionId = sId,
                            role = role,
                            messageText = text,
                            timestampMs = System.currentTimeMillis()
                        )
                    )
                }
            }
        }

        // Load default vehicle profile (without running automatic library check)
        scope.launch {
            VehicleDatabaseSeeder.seedDefaults(db)
            val defaultVehicle = db.vehicleDao().getDefaultVehicle()
            _activeVehicle.value = defaultVehicle
            restoreDriveTestProgress()
            refreshAvailableCarLogs()

            // Restore persistent AI conversation history from SQLite
            runCatching {
                val savedChat = db.aiChatDao().getAllMessagesSync()
                if (savedChat.isNotEmpty()) {
                    chatAssistant.restoreHistory(savedChat.map { entity ->
                        ChatMessage(
                            role = entity.role,
                            text = entity.messageText,
                            timestampMs = entity.timestampMs
                        )
                    })
                }
            }

            // Start telemetry background batch flusher (every 2000 ms)
            startTelemetryFlushLoop()
        }
    }

    private fun createTransport(type: TransportType, param: String = ""): ObdTransport {
        return when (type) {
            TransportType.BLUETOOTH_SPP -> BluetoothSppTransport(context)
            TransportType.BLE_UART -> BleUartTransport(context)
            TransportType.USB_SERIAL -> UsbSerialTransport(context)
            TransportType.WIFI_TCP -> {
                val host = preferences.wifiHost.value
                val port = preferences.wifiPort.value
                WifiSocketTransport(defaultHost = host, defaultPort = port)
            }
            TransportType.MOCK -> MockObdTransport()
        }
    }

    fun setTransport(type: TransportType, param: String = "") {
        preferences.saveTransportType(type)
        if (param.isNotBlank()) preferences.saveDeviceAddress(param)
        driveTestMachine.pauseTest("Adapter type changed")
        scope.launch {
            stopPolling()
            currentTransport.disconnect()
            currentTransport = createTransport(type, param)
            elmEngine = Elm327Engine(currentTransport)
            _connectionHealth.value = ObdConnectionHealth()
        }
    }

    suspend fun connect(targetAddress: String = ""): Result<Unit> {
        val addressToUse = if (targetAddress.isNotBlank()) {
            targetAddress
        } else {
            preferences.deviceAddress.value
        }

        val res = currentTransport.connect(addressToUse)
        if (res.isSuccess) {
            val vehicle = _activeVehicle.value
            val targetProtocol = resolveObdProtocol(vehicle?.preferredProtocol)
            val targetHeader = if (vehicle?.targetHeader.isNullOrBlank() || vehicle?.targetHeader == "AUTO") null else vehicle?.targetHeader
            val initRes = elmEngine.initializeAdapter(
                targetProtocol = targetProtocol,
                customHeader = targetHeader
            )
            if (initRes.isSuccess) {
                vehicle?.customInitCommands?.lines()?.forEach { line ->
                    val trimmed = line.trim()
                    if (trimmed.isBlank()) return@forEach
                    if (trimmed.contains("686AF1", ignoreCase = true)) return@forEach
                    if (trimmed.startsWith("ATZ", ignoreCase = true) || trimmed.startsWith("AT Z", ignoreCase = true)) {
                        return@forEach
                    }
                    if (trimmed.startsWith("ATSP", ignoreCase = true) && !trimmed.equals("ATSP0", ignoreCase = true)) {
                        return@forEach
                    }
                    if (trimmed.startsWith("ATIB", ignoreCase = true)) return@forEach
                    if (trimmed.startsWith("ATSH", ignoreCase = true)) return@forEach
                    elmEngine.sendCommandRaw(trimmed, 2000)
                }

                _connectionHealth.value = elmEngine.runDiagnosticCheck()
                val dt = driveTestMachine.state.value
                val resumeSession = if (dt.isInProgress && dt.scanSessionId > 0) {
                    db.scanSessionDao().getSessionById(dt.scanSessionId)
                } else null
                if (resumeSession != null) {
                    _activeSession.value = resumeSession
                } else {
                    startNewSession()
                }
                if (_connectionHealth.value.isEcuResponding) {
                    startPolling()
                }
            } else {
                _connectionHealth.value = _connectionHealth.value.copy(
                    isSocketConnected = true,
                    adapterVersion = elmEngine.detectedAdapterVersion,
                    isEcuResponding = false,
                    lastError = initRes.exceptionOrNull()?.message
                )
            }
            return if (initRes.isSuccess && _connectionHealth.value.isEcuResponding) {
                Result.success(Unit)
            } else if (res.isSuccess) {
                Result.failure(initRes.exceptionOrNull() ?: IllegalStateException(_connectionHealth.value.lastError ?: "ECU not responding"))
            } else {
                res
            }
        } else {
            _connectionHealth.value = _connectionHealth.value.copy(
                isSocketConnected = false,
                lastError = res.exceptionOrNull()?.message
            )
        }
        return res
    }

    suspend fun disconnect() {
        driveTestMachine.pauseTest("OBD adapter disconnected")
        stopPolling()
        currentTransport.disconnect()
        _connectionHealth.value = ObdConnectionHealth()
        _liveSensors.value = emptyMap()
        _activeSession.value?.let { s ->
            if (s.id > 0) db.scanSessionDao().updateSession(s.copy(endTimeMs = System.currentTimeMillis()))
        }
    }

    private suspend fun startNewSession(sessionType: SessionType = SessionType.LIVE_MONITOR): Long {
        val vehicle = _activeVehicle.value ?: db.vehicleDao().getDefaultVehicle() ?: return 0L
        val session = ScanSessionEntity(
            vehicleId = vehicle.id,
            startTimeMs = System.currentTimeMillis(),
            sessionType = sessionType,
            adapterName = if (currentTransport.isConnected) elmEngine.detectedAdapterVersion else "OBD-II Adapter (Offline/Bench)",
            protocolUsed = vehicle.preferredProtocol ?: elmEngine.currentProtocol.description
        )
        val id = db.scanSessionDao().insertSession(session)
        _activeSession.value = session.copy(id = id)
        refreshAvailableCarLogs()
        return id
    }

    private suspend fun ensureActiveSession(defaultType: SessionType = SessionType.LIVE_MONITOR): Long {
        val existing = _activeSession.value
        val activeVehId = _activeVehicle.value?.id
        if (existing != null && existing.id > 0L && (activeVehId == null || existing.vehicleId == activeVehId)) {
            return existing.id
        }
        return startNewSession(defaultType)
    }

    private fun startPolling() {
        pollingJob?.cancel()
        pollingJob = scope.launch(limitedDispatcher) {
            // Torque polls dashboard PIDs in rotation — not every LIVE_PID row in the library each loop.
            val gaugePids = StandardPids.GAUGE_POLL_PIDS
            var rotateIndex = 0
            var pollCycle = 0

            var lastDriveTestTick = System.currentTimeMillis()
            var queryCounter = 0
            var lastStatsTick = System.currentTimeMillis()
            var ecuHitsThisSecond = 0

            while (isActive && currentTransport.isConnected) {
                val currentSnapshot = _liveSensors.value.toMutableMap()
                val loopStartMs = System.currentTimeMillis()
                val batchSize = 4
                val batch = (0 until batchSize).map { gaugePids[(rotateIndex + it) % gaugePids.size] }
                rotateIndex = (rotateIndex + batchSize) % gaugePids.size
                pollCycle++

                for (pidDef in batch) {
                    val cmd = "${pidDef.mode}${pidDef.pid}"
                    val timeout = if (pidDef.pid == StandardPids.RPM.pid || pidDef.pid == StandardPids.SPEED.pid) {
                        3500L
                    } else {
                        2500L
                    }
                    val response = elmEngine.sendCommandRaw(cmd, timeout).getOrNull() ?: continue
                    queryCounter++
                    val payloadBytes = elmEngine.extractPidPayloadBytes(response, pidDef.mode, pidDef.pid)
                    if (payloadBytes.isEmpty()) continue
                    ecuHitsThisSecond++
                    val parsedAst = equationParser.parse(pidDef.equation)
                    val numericVal = equationParser.evaluate(parsedAst, payloadBytes).toFloat()
                    currentSnapshot[pidDef.pid] = LiveSensorValue(
                        pid = pidDef.pid,
                        label = pidDef.shortLabel,
                        value = numericVal,
                        unit = pidDef.unit,
                        min = pidDef.min,
                        max = pidDef.max
                    )
                }

                if (pollCycle % 6 == 0) {
                    val atrv = elmEngine.sendCommandRaw("ATRV", 2000).getOrNull().orEmpty()
                    elmEngine.parseAdapterVoltageVolts(atrv)?.let { v ->
                        val batt = StandardPids.BATTERY_VOLTAGE
                        currentSnapshot[batt.pid] = LiveSensorValue(
                            pid = batt.pid,
                            label = batt.shortLabel,
                            value = v,
                            unit = batt.unit,
                            min = batt.min,
                            max = batt.max
                        )
                    }
                }

                _liveSensors.value = currentSnapshot

                // Queue time-series point
                val sId = _activeSession.value?.id ?: 0L
                if (sId > 0 && currentSnapshot.isNotEmpty()) {
                    val point = TelemetryPointEntity(
                        sessionId = sId,
                        speedKph = currentSnapshot[StandardPids.SPEED.pid]?.value ?: 0f,
                        engineRpm = currentSnapshot[StandardPids.RPM.pid]?.value ?: 0f,
                        coolantTempC = currentSnapshot[StandardPids.COOLANT_TEMP.pid]?.value ?: 0f,
                        throttlePositionPct = currentSnapshot[StandardPids.THROTTLE_POS.pid]?.value ?: 0f,
                        calculatedLoadPct = currentSnapshot[StandardPids.ENGINE_LOAD.pid]?.value ?: 0f,
                        mafAirflowGps = currentSnapshot[StandardPids.MAF.pid]?.value,
                        mapPressureKpa = currentSnapshot[StandardPids.MAP.pid]?.value,
                        stftB1 = currentSnapshot[StandardPids.STFT_B1.pid]?.value,
                        ltftB1 = currentSnapshot[StandardPids.LTFT_B1.pid]?.value,
                        o2VoltageFront = currentSnapshot[StandardPids.O2_VOLT_FRONT.pid]?.value,
                        batteryVoltage = currentSnapshot[StandardPids.BATTERY_VOLTAGE.pid]?.value ?: 0f,
                        customPidsJson = Json.encodeToString(emptyMap<String, Float>())
                    )
                    telemetryQueue.add(point)
                }

                // Tick Drive Test State Machine once per second
                val now = System.currentTimeMillis()
                if (now - lastDriveTestTick >= 1000) {
                    lastDriveTestTick = now
                    val telemetryInput = DriveTestTelemetryInput(
                        speedKph = currentSnapshot[StandardPids.SPEED.pid]?.value ?: 0f,
                        engineRpm = currentSnapshot[StandardPids.RPM.pid]?.value ?: 0f,
                        coolantTempC = currentSnapshot[StandardPids.COOLANT_TEMP.pid]?.value ?: 0f,
                        throttlePct = currentSnapshot[StandardPids.THROTTLE_POS.pid]?.value ?: 0f,
                        calculatedLoadPct = currentSnapshot[StandardPids.ENGINE_LOAD.pid]?.value ?: 0f,
                        stftPct = currentSnapshot[StandardPids.STFT_B1.pid]?.value ?: 0f,
                        ltftPct = currentSnapshot[StandardPids.LTFT_B1.pid]?.value ?: 0f,
                        mapKpa = currentSnapshot[StandardPids.MAP.pid]?.value ?: 0f,
                        o2FrontVolt = currentSnapshot[StandardPids.O2_VOLT_FRONT.pid]?.value ?: 0f,
                        o2RearVolt = currentSnapshot[StandardPids.O2_VOLT_REAR.pid]?.value ?: 0f,
                        batteryVolt = currentSnapshot[StandardPids.BATTERY_VOLTAGE.pid]?.value ?: 0f,
                        knockSum = 0,
                        karmanMafHz = 0f,
                        ipwMs = 0f,
                        iacSteps = 0,
                        activeGear = 0
                    )
                    driveTestMachine.onTickSecond(telemetryInput)
                }

                // Periodic connection link statistics calculation
                if (now - lastStatsTick >= 1000) {
                    val elapsedSec = (now - lastStatsTick) / 1000f
                    val qps = if (elapsedSec > 0f) queryCounter / elapsedSec else 0f
                    val avgRtt = if (queryCounter > 0) ((now - loopStartMs) / maxOf(1, queryCounter)).toLong() else 0L
                    val battV = currentSnapshot[StandardPids.BATTERY_VOLTAGE.pid]?.value?.let { String.format("%.1fV", it) }
                        ?: _connectionHealth.value.batteryVoltage
                    _connectionHealth.value = _connectionHealth.value.copy(
                        isSocketConnected = true,
                        isEcuResponding = ecuHitsThisSecond > 0,
                        queriesPerSecond = qps,
                        roundTripTimeMs = avgRtt,
                        batteryVoltage = battV
                    )
                    queryCounter = 0
                    ecuHitsThisSecond = 0
                    lastStatsTick = now
                }

                delay(75)
            }

            // Loop ended because the link dropped (not because polling was restarted/cancelled)
            if (isActive && !currentTransport.isConnected) {
                _liveSensors.value = emptyMap()
                driveTestMachine.pauseTest("Connection to the OBD adapter was lost")
            }
        }
    }

    private fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    private fun startTelemetryFlushLoop() {
        flushJob?.cancel()
        flushJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(2000)
                if (telemetryQueue.isNotEmpty()) {
                    val batch = mutableListOf<TelemetryPointEntity>()
                    while (telemetryQueue.isNotEmpty()) {
                        telemetryQueue.poll()?.let { batch.add(it) }
                    }
                    if (batch.isNotEmpty()) {
                        db.telemetryDao().insertTelemetryBatch(batch)
                    }
                }
            }
        }
    }

    // OBD Link Testing & Diagnostics
    suspend fun runConnectionDiagnostic(): ObdConnectionHealth {
        val health = elmEngine.runDiagnosticCheck()
        _connectionHealth.value = health
        if (health.isEcuResponding && (pollingJob == null || pollingJob?.isActive != true)) {
            startPolling()
        }
        return health
    }

    suspend fun sendRawAtCommand(cmd: String): Result<String> {
        return elmEngine.sendCommandRaw(cmd, 2500)
    }

    fun getPairedBluetoothDevices(): List<BluetoothDeviceInfo> {
        return BluetoothSppTransport.getPairedDevices(context)
    }

    fun saveAiProvider(provider: AiProvider) {
        preferences.saveAiProvider(provider)
        geminiService.setProvider(provider)
        chatAssistant.setProvider(provider)
    }

    fun saveApiKeyForProvider(provider: AiProvider, key: String) {
        if (key.isBlank()) preferences.saveFetchedModels(provider, emptyList())
        preferences.saveApiKeyForProvider(provider, key)
        geminiService.setProviderApiKey(provider, key)
        chatAssistant.setProviderApiKey(provider, key)
    }

    fun saveModelForProvider(provider: AiProvider, modelId: String) {
        preferences.saveModelForProvider(provider, modelId)
        geminiService.setProviderModel(provider, modelId)
        chatAssistant.setProviderModel(provider, modelId)
    }

    suspend fun clearAiChatHistory() = withContext(Dispatchers.IO) {
        chatAssistant.clearHistory()
        runCatching {
            db.aiChatDao().clearAllMessages()
        }
    }

    /** Live models fetched from each provider's API (cached in preferences). */
    val fetchedModels get() = preferences.fetchedModels

    /**
     * Calls the provider's models endpoint with the saved key, caches the result, and keeps the
     * user's previously selected model if it is still offered (otherwise selects the first one).
     */
    suspend fun refreshModelsForProvider(
        provider: AiProvider,
        keyOverride: String? = null
    ): Result<List<AiModelOption>> {
        val key = keyOverride ?: preferences.getApiKeyForProvider(provider)
        val res = AiModelCatalog.fetchModels(provider, key)
        res.onSuccess { models ->
            preferences.saveFetchedModels(provider, models)
            val saved = preferences.getModelForProvider(provider)
            if (models.isNotEmpty() && models.none { it.modelId == saved }) {
                saveModelForProvider(provider, models.first().modelId)
            }
        }
        return res
    }

    suspend fun validateAiProviderKey(
        provider: AiProvider,
        key: String
    ): Result<String> {
        return geminiService.validateApiKey(key, provider)
    }

    fun saveGeminiApiKey(key: String) {
        saveApiKeyForProvider(AiProvider.GEMINI, key)
    }

    fun saveGeminiModel(model: GeminiModel) {
        saveModelForProvider(AiProvider.GEMINI, model.modelId)
    }

    suspend fun validateGeminiApiKey(key: String): Result<String> {
        return validateAiProviderKey(AiProvider.GEMINI, key)
    }

    // Diagnostics & DTC scanning
    suspend fun scanDiagnosticTroubleCodes(): List<DTCRecordEntity> = withContext(Dispatchers.IO) {
        if (!currentTransport.isConnected || driveTestMachine.state.value.isInProgress) return@withContext emptyList()
        val sId = startNewSession(SessionType.QUICK_SCAN)
        val detected = mutableListOf<DTCRecordEntity>()

        // 1. Query Mode 03 (Confirmed DTCs)
        val resp03 = elmEngine.sendCommandRaw("03").getOrNull() ?: ""
        parseDtcResponse(resp03, DtcState.CONFIRMED, sId, detected)

        // 2. Query Mode 07 (Pending DTCs)
        val resp07 = elmEngine.sendCommandRaw("07").getOrNull() ?: ""
        parseDtcResponse(resp07, DtcState.PENDING, sId, detected)

        // 3. Query Mode 0A (Permanent DTCs)
        val resp0A = elmEngine.sendCommandRaw("0A").getOrNull() ?: ""
        parseDtcResponse(resp0A, DtcState.PERMANENT, sId, detected)

        if (sId > 0L) {
            // Persist to Room
            db.dtcDao().clearDtcsForSession(sId)
            db.dtcDao().insertDtcs(detected)

            db.scanSessionDao().getSessionById(sId)?.let { sess ->
                val updated = sess.copy(
                    endTimeMs = System.currentTimeMillis(),
                    milActive = detected.any { it.state == DtcState.CONFIRMED },
                    confirmedDtcCount = detected.count { it.state == DtcState.CONFIRMED },
                    pendingDtcCount = detected.count { it.state == DtcState.PENDING },
                    permanentDtcCount = detected.count { it.state == DtcState.PERMANENT }
                )
                db.scanSessionDao().updateSession(updated)
                _activeSession.value = updated
            }

            // Check Mode 02 Freeze Frame
            if (detected.isNotEmpty()) {
                val ffResp = elmEngine.sendCommandRaw("020200").getOrNull() ?: ""
                val ff = FreezeFrameEntity(
                    sessionId = sId,
                    triggeringDtc = detected.first().dtcCode,
                    engineRpm = _liveSensors.value[StandardPids.RPM.pid]?.value?.toDouble() ?: 0.0,
                    vehicleSpeedKph = _liveSensors.value[StandardPids.SPEED.pid]?.value?.toDouble() ?: 0.0,
                    coolantTempC = _liveSensors.value[StandardPids.COOLANT_TEMP.pid]?.value?.toDouble() ?: 0.0,
                    calculatedLoadPct = _liveSensors.value[StandardPids.ENGINE_LOAD.pid]?.value?.toDouble() ?: 0.0,
                    shortTermFuelTrimB1 = _liveSensors.value[StandardPids.STFT_B1.pid]?.value?.toDouble() ?: 0.0,
                    longTermFuelTrimB1 = _liveSensors.value[StandardPids.LTFT_B1.pid]?.value?.toDouble() ?: 0.0,
                    intakePressureKpa = _liveSensors.value[StandardPids.MAP.pid]?.value?.toDouble() ?: 0.0,
                    rawPayloadHex = ffResp
                )
                db.freezeFrameDao().insertFreezeFrame(ff)
            }
            refreshAvailableCarLogs()
        }

        detected
    }

    private fun parseDtcResponse(
        response: String,
        state: DtcState,
        sessionId: Long,
        outList: MutableList<DTCRecordEntity>
    ) {
        val bytes = elmEngine.parseHexBytes(response)
        if (bytes.size >= 2) {
            val payload = bytes.drop(1) // Drop mode echo (43/47/4A + count)
            for (i in 0 until payload.size - 1 step 2) {
                val b1 = payload[i]
                val b2 = payload[i + 1]
                if (b1 == 0 && b2 == 0) continue

                val prefix = when ((b1 and 0xC0) shr 6) {
                    0 -> "P"
                    1 -> "C"
                    2 -> "B"
                    3 -> "U"
                    else -> "P"
                }
                val codeNum = String.format("%s%01X%02X", prefix, (b1 and 0x3F), b2)
                val def = DtcDatabase.lookup(codeNum)

                outList.add(
                    DTCRecordEntity(
                        sessionId = sessionId,
                        dtcCode = codeNum,
                        category = def.category,
                        state = state,
                        standardTitle = def.standardTitle,
                        technicalExplanation = def.technicalExplanation,
                        severityLevel = def.severityLevel
                    )
                )
            }
        }
    }

    // OBD-II Generic Mode 04 DTC Clear
    suspend fun clearDiagnosticCodesGeneric(): Result<String> = withContext(Dispatchers.IO) {
        blockedReason()?.let { return@withContext Result.failure(IllegalStateException(it)) }
        val sId = _activeSession.value?.id ?: 1L
        val resp = elmEngine.sendCommandRaw("04", 3000).getOrNull() ?: ""
        if (resp.contains("44") || resp.contains("OK") || resp.contains("NO DATA")) {
            db.dtcDao().clearDtcsForSession(sId)
            Result.success("SAE J1979 Mode 04: Diagnostic Trouble Codes and Freeze Frames cleared successfully. ECU Response: $resp")
        } else {
            Result.failure(IllegalStateException("ECU refused Mode 04 Clear ($resp). Verify ignition is ON with engine OFF."))
        }
    }

    suspend fun clearDiagnosticCodes(): Result<Unit> = withContext(Dispatchers.IO) {
        val res = clearDiagnosticCodesGeneric()
        if (res.isSuccess) Result.success(Unit) else Result.failure(res.exceptionOrNull() ?: Exception("Clear failed"))
    }

    suspend fun sendRawObdCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
        blockedReason()?.let { return@withContext Result.failure(IllegalStateException(it)) }
        val trimmed = command.trim()
        val timeout = when {
            trimmed.equals("ATZ", ignoreCase = true) -> 3500L
            trimmed.startsWith("01") || trimmed.startsWith("03") || trimmed.startsWith("04") ||
                trimmed.startsWith("07") || trimmed.startsWith("09") -> 12_000L
            else -> 4000L
        }
        elmEngine.sendCommandRaw(trimmed, timeout)
    }

    // AI Vehicle Health Analysis
    suspend fun generateAiDiagnosticReport(): Result<AIDiagnosisResponse> = withContext(Dispatchers.IO) {
        val vehicle = _activeVehicle.value ?: db.vehicleDao().getDefaultVehicle()
            ?: return@withContext Result.failure(IllegalStateException("No active vehicle profile selected"))

        val attachedSessionId = chatAssistant.attachedLogs.value.firstOrNull()?.sessionId
        val activeSessionId = _activeSession.value?.id ?: attachedSessionId
        if (!currentTransport.isConnected && activeSessionId == null) {
            return@withContext Result.failure(
                IllegalStateException("Connect an OBD-II device or attach a saved car log before running AI Health Analysis.")
            )
        }
        val dtcs = if (activeSessionId != null) db.dtcDao().getDtcsForSessionSync(activeSessionId) else emptyList()
        val freezeFrame = if (activeSessionId != null) db.freezeFrameDao().getPrimaryFreezeFrame(activeSessionId) else null
        val driveSteps = driveTestMachine.state.value.steps
        val driveScore = driveTestMachine.state.value.overallScore

        val envelope = DiagnosticEnvelope(
            vehicle = vehicle,
            dtcs = dtcs,
            freezeFrame = freezeFrame,
            driveTestSteps = driveSteps,
            driveTestScore = driveScore,
            liveSensors = _liveSensors.value,
            isObdConnected = currentTransport.isConnected
        )

        val reportResult = geminiService.analyzeVehicleHealth(envelope)
        if (reportResult.isSuccess && activeSessionId != null) {
            runCatching {
                val report = reportResult.getOrThrow()
                val entity = AIReportEntity(
                    sessionId = activeSessionId,
                    overallHealthScore = report.overallHealthScore,
                    executiveSummary = report.executiveSummary,
                    rootCauseMarkdown = report.rootCauseAnalysis,
                    repairStepsJson = Json.encodeToString(report.stepByStepRepairGuide),
                    estimatedCostUsdMin = report.estimatedCostUsd.minUsd,
                    estimatedCostUsdMax = report.estimatedCostUsd.maxUsd,
                    difficultyRating = report.difficultyRating.name,
                    partsRequiredJson = Json.encodeToString(report.partsRequired)
                )
                db.aiReportDao().insertReport(entity)
            }
        }
        reportResult
    }

    // Database flow accessors
    fun getSessions(): Flow<List<ScanSessionEntity>> = db.scanSessionDao().getAllSessions()
    fun getDtcsForSession(sessionId: Long): Flow<List<DTCRecordEntity>> = db.dtcDao().getDtcsForSession(sessionId)
    fun getTelemetryStream(sessionId: Long): Flow<List<TelemetryPointEntity>> = db.telemetryDao().getTelemetryStream(sessionId)
    fun getAiReportForSession(sessionId: Long): Flow<AIReportEntity?> = db.aiReportDao().getReportForSession(sessionId)

    // Vehicle Profile Management & AI Generator
    suspend fun selectActiveVehicle(vehicleId: Long): Result<VehicleEntity> = withContext(Dispatchers.IO) {
        if (driveTestMachine.state.value.isInProgress) {
            return@withContext Result.failure(IllegalStateException("A drive test is in progress. Finish or reset it before switching car profiles."))
        }
        db.vehicleDao().clearDefaultVehicle()
        db.vehicleDao().setDefaultVehicle(vehicleId)
        val selected = db.vehicleDao().getVehicleById(vehicleId)
            ?: return@withContext Result.failure(IllegalStateException("Vehicle profile not found"))
        _activeVehicle.value = selected
        _standardObdSupportStatus.value = null
        preferences.saveHasConfiguredCarProfile(true)
        refreshAvailableCarLogs()

        if (currentTransport.isConnected) {
            val targetProtocol = resolveObdProtocol(selected.preferredProtocol)
            val targetHeader = if (selected.targetHeader.isNullOrBlank() || selected.targetHeader == "AUTO") null else selected.targetHeader
            val initOk = elmEngine.initializeAdapter(targetProtocol, targetHeader).isSuccess
            if (initOk) {
                _connectionHealth.value = elmEngine.runDiagnosticCheck()
                if (_connectionHealth.value.isEcuResponding) startPolling()
            }
        }
        Result.success(selected)
    }

    suspend fun deleteVehicleProfile(vehicleId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        val all = db.vehicleDao().getAllVehiclesSync()
        if (all.size <= 1) {
            return@withContext Result.failure(IllegalStateException("Cannot delete the only remaining car profile."))
        }
        db.vehicleCommandDao().deleteCommandsForVehicle(vehicleId)
        db.vehicleDao().deleteVehicle(vehicleId)

        if (_activeVehicle.value?.id == vehicleId) {
            val next = db.vehicleDao().getAllVehiclesSync().firstOrNull()
            if (next != null) {
                selectActiveVehicle(next.id)
            }
        }
        Result.success(Unit)
    }

    fun getCommandsForActiveVehicle(): Flow<List<VehicleCommandEntity>> {
        val vId = _activeVehicle.value?.id ?: 1L
        return db.vehicleCommandDao().getCommandsForVehicle(vId)
    }

    /** AI-saved OEM commands only (no universal catalog); for Diagnostics → My Car tab. */
    fun getOemCommandsForActiveVehicle(): Flow<List<VehicleCommandEntity>> {
        val vId = _activeVehicle.value?.id
        if (vId == null || vId <= 0L) {
            return kotlinx.coroutines.flow.flowOf(emptyList())
        }
        return db.vehicleCommandDao().getExecutableOemCommandsForVehicle(vId)
    }

    suspend fun getCommandsForActiveVehicleSync(): List<VehicleCommandEntity> = withContext(Dispatchers.IO) {
        val vId = _activeVehicle.value?.id ?: 1L
        db.vehicleCommandDao().getCommandsForVehicleSync(vId)
    }

    suspend fun getCommandCountsForVehicle(vehicleId: Long): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val generalCount = db.vehicleCommandDao().getGeneralCommandCount()
        val specificCount = db.vehicleCommandDao().getSpecificCommandCountForVehicle(vehicleId)
        Pair(generalCount, specificCount)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun getTuningProfilesForActiveVehicle(): Flow<List<EcuTuningProfileEntity>> =
        _activeVehicle.flatMapLatest { vehicle ->
            val vId = vehicle?.id ?: 0L
            if (vId == 0L) flowOf(emptyList()) else db.tuningProfileDao().getProfilesForVehicle(vId)
        }

    suspend fun searchTuningProfilesWithAi(userGoals: String = ""): Result<VehicleTuningSearchResult> =
        withContext(Dispatchers.IO) {
            val vehicle = _activeVehicle.value ?: db.vehicleDao().getDefaultVehicle()
                ?: return@withContext Result.failure(IllegalStateException("Select a vehicle in Garage first."))
            val res = tuningAiGenerator.searchTuningProfiles(vehicle, userGoals)
            if (res.isSuccess) {
                _tuningSuitability.value = res.getOrThrow().suitability
            }
            res
        }

    suspend fun executeTuningProfile(profile: EcuTuningProfileEntity): Result<String> = withContext(Dispatchers.IO) {
        blockedReason()?.let { return@withContext Result.failure(IllegalStateException(it)) }
        if (profile.commandStepsJson.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Profile has no command steps."))
        }
        val steps = runCatching {
            driveJson.decodeFromString<List<TuningCommandStep>>(profile.commandStepsJson)
        }.getOrElse {
            return@withContext Result.failure(IllegalStateException("Invalid tuning step data."))
        }
        if (steps.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Profile has no executable steps."))
        }
        ensureActiveSession(SessionType.QUICK_SCAN)
        val log = StringBuilder()
        for (step in steps) {
            if (!step.commandHex.startsWith("AT", ignoreCase = true)) {
                maybeApplyDefaultEcmHeader(
                    VehicleCommandEntity(
                        vehicleId = profile.vehicleId,
                        isGeneral = false,
                        category = CommandCategory.ACTUATOR_TEST,
                        commandKey = "tuning_step",
                        name = step.label,
                        description = profile.description,
                        commandHex = step.commandHex
                    )
                )
            }
            val resp = elmEngine.sendCommandRaw(step.commandHex, 3000).getOrNull() ?: "NO RESPONSE"
            log.appendLine("${step.label}: ${step.commandHex} → $resp")
            delay(step.delayMs.coerceIn(100L, 5000L))
        }
        refreshAvailableCarLogs()
        Result.success(log.toString().trim())
    }

    suspend fun generateCarProfileWithAi(
        make: String,
        model: String,
        year: Int,
        trim: String,
        engine: String,
        notes: String,
        targetVehicleId: Long? = null
    ): Result<VehicleProfileGenerationResult> = withContext(Dispatchers.IO) {
        val res = vehicleProfileGenerator.generateAndSaveProfile(
            make = make,
            model = model,
            year = year,
            trim = trim,
            engine = engine,
            notes = notes,
            targetVehicleId = targetVehicleId
        )
        if (res.isSuccess) {
            val generated = res.getOrThrow()
            _activeVehicle.value = generated.vehicle
            preferences.saveHasConfiguredCarProfile(true)
            refreshAvailableCarLogs()
            if (currentTransport.isConnected) {
                startPolling()
            }
        }
        res
    }

    /**
     * Saves the user's real Car Profile (Make, Model, Year, Trim, Engine, Displacement, Fuel Type)
     * into the `vehicles` SQLite table and sets it as the active car profile.
     * Universal Torque-style SAE J1979 commands remain in `vehicle_commands` (`isGeneral = true`)
     * as the default command set without requiring an AI API key or running an automatic check.
     */
    suspend fun saveCarProfile(
        make: String,
        model: String,
        year: Int,
        trim: String,
        engine: String,
        displacementLiters: Double = 2.0,
        fuelType: String = "GASOLINE",
        notes: String = "",
        existingVehicleId: Long? = null
    ): Result<VehicleEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val inferredProto = when {
                year >= 2008 -> "ISO 15765-4 CAN (11 bit ID, 500 kbaud)"
                year >= 2001 -> "ISO 14230-4 KWP (fast init)"
                else -> "ISO 9141-2 (5 baud init)"
            }
            val inferredInit = when {
                year >= 2008 -> "AT Z\nAT E0\nAT L0\nATS0\nATH0\nAT SP 6\nAT AT1"
                else -> "AT Z\nAT E0\nAT L0\nATS0\nATH0\nAT SP 0\nAT AT1"
            }

            db.vehicleDao().clearDefaultVehicle()
            val vehicleEntity = VehicleEntity(
                id = existingVehicleId ?: 0L,
                make = make.trim(),
                model = model.trim(),
                year = year,
                trim = trim.trim().ifBlank { "Base" },
                engineDisplacementLiters = displacementLiters,
                engineCode = engine.trim().ifBlank { "Standard Engine" },
                preferredProtocol = inferredProto,
                targetHeader = "AUTO",
                customInitCommands = inferredInit,
                fuelType = fuelType.ifBlank { "GASOLINE" },
                isDefault = true,
                notes = notes.trim().ifBlank {
                    "Uses Torque Pro–aligned SAE J1979 commands. Use 'Check Car Support' on the Dashboard to verify ECU support or find OEM commands online with AI."
                }
            )
            val savedId = if (existingVehicleId != null && existingVehicleId > 0L) {
                db.vehicleDao().updateVehicle(vehicleEntity)
                existingVehicleId
            } else {
                db.vehicleDao().insertVehicle(vehicleEntity)
            }
            val savedVehicle = vehicleEntity.copy(id = savedId)

            _activeVehicle.value = savedVehicle
            _standardObdSupportStatus.value = null
            preferences.saveHasConfiguredCarProfile(true)
            refreshAvailableCarLogs()

            if (currentTransport.isConnected) {
                startPolling()
            }
            savedVehicle
        }
    }

    suspend fun checkStandardObdSupportForCar(vehicleId: Long? = null): Result<StandardObdSupportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val targetId = vehicleId ?: _activeVehicle.value?.id ?: 1L
            val vehicle = db.vehicleDao().getVehicleById(targetId)
                ?: _activeVehicle.value
                ?: throw IllegalStateException("Vehicle profile not found")

            val result = TorqueStandardObdCatalog.checkAndConfigureCarSupport(
                elmEngine = elmEngine,
                vehicle = vehicle,
                db = db,
                isHardwareConnected = currentTransport.isConnected
            )
            _standardObdSupportStatus.value = result
            result
        }
    }

    fun approvePendingAiObdCommand() {
        obdApprovalDeferred?.complete(true)
    }

    fun rejectPendingAiObdCommand() {
        obdApprovalDeferred?.complete(false)
        _pendingAiObdCommand.value = null
    }

    private fun isObdAgentTaskMessage(text: String): Boolean {
        val t = text.lowercase()
        return listOf(
            "dtc", "trouble code", "error code", "fault code", "clear code", "scan code",
            "read code", "find code", "check engine", "mil", "mode 03", "mode 04", "mode 07",
            "obd command", "elm327", "0100", "freeze frame", "read vin", "clear dtc",
            "debug the car", "debug my car", "diagnose", "diagnosis", "what's wrong",
            "whats wrong", "scan obd", "read sensor", "live data", "pid ", "rpm", "coolant",
            "engine light", "codes", "obd-ii", "obd2", "ecu"
        ).any { t.contains(it) }
    }

    suspend fun sendAssistantMessage(userText: String): Result<String> = withContext(Dispatchers.IO) {
        if (chatAssistant.enableLiveTools && isObdAgentTaskMessage(userText)) {
            val v = _activeVehicle.value
            val vehicleSummary = if (v != null) {
                "${v.year} ${v.make} ${v.model} ${v.trim} (${v.engineCode})"
            } else {
                "No Vehicle Profile Selected"
            }
            aiObdCommandAgent.runTask(
                userGoal = userText,
                vehicleSummary = vehicleSummary,
                isTransportConnected = currentTransport.isConnected,
                connectionState = connectionState.value,
                elmEngine = elmEngine,
                sendRawCommand = { cmd -> sendRawObdCommand(cmd) },
                onAssistantStatus = { status ->
                    val msg = ChatMessage(MessageRole.ASSISTANT, status)
                    chatAssistant.appendAssistantMessage(msg)
                    chatAssistant.onMessagePersist?.invoke(MessageRole.ASSISTANT, status)
                },
                requestCommandApproval = { pending ->
                    _pendingAiObdCommand.value = pending
                    obdApprovalDeferred = CompletableDeferred()
                    val approved = obdApprovalDeferred!!.await()
                    _pendingAiObdCommand.value = null
                    obdApprovalDeferred = null
                    approved
                }
            )
        }
        chatAssistant.sendMessage(userText)
    }

    private fun resolveObdProtocol(preferredProtocol: String?): ObdProtocol {
        val proto = preferredProtocol.orEmpty()
        if (proto.isBlank() ||
            proto.contains("automatic", ignoreCase = true) ||
            proto.contains("ATSP0", ignoreCase = true) ||
            proto.equals("AUTO", ignoreCase = true) ||
            proto.equals("Standard OBD-II", ignoreCase = true)
        ) {
            return ObdProtocol.AUTO
        }
        return when {
            proto.contains("CAN", ignoreCase = true) && proto.contains("29", ignoreCase = true) ->
                ObdProtocol.ISO_15765_4_CAN_29_500
            proto.contains("CAN", ignoreCase = true) && proto.contains("250", ignoreCase = true) ->
                ObdProtocol.ISO_15765_4_CAN_11_250
            proto.contains("CAN", ignoreCase = true) -> ObdProtocol.ISO_15765_4_CAN_11_500
            proto.contains("KWP", ignoreCase = true) && proto.contains("fast", ignoreCase = true) ->
                ObdProtocol.ISO_14230_4_KWP_FAST
            proto.contains("KWP", ignoreCase = true) -> ObdProtocol.ISO_14230_4_KWP_5BAUD
            proto.contains("9141", ignoreCase = true) -> ObdProtocol.ISO_9141_2
            proto.contains("VPW", ignoreCase = true) -> ObdProtocol.SAE_J1850_VPW
            proto.contains("PWM", ignoreCase = true) -> ObdProtocol.SAE_J1850_PWM
            else -> ObdProtocol.AUTO
        }
    }

    private suspend fun maybeApplyDefaultEcmHeader(command: VehicleCommandEntity) {
        if (command.category == CommandCategory.INITIALIZATION) return
        if (command.category == CommandCategory.DTC_READ && !command.isGeneral) return
        if (command.commandHex.startsWith("AT", ignoreCase = true)) return
        val header = _activeVehicle.value?.targetHeader
        if (!header.isNullOrBlank() && header != "AUTO") {
            elmEngine.sendCommandRaw("ATSH $header", 1000)
        }
    }

    suspend fun executeVehicleResetCommand(command: VehicleCommandEntity): Result<String> = withContext(Dispatchers.IO) {
        blockedReason()?.let { return@withContext Result.failure(IllegalStateException(it)) }
        if (!command.isSupported || command.commandHex.isBlank()) {
            return@withContext Result.failure(IllegalStateException(command.description.ifBlank { "Command not supported on this vehicle." }))
        }
        ensureActiveSession(SessionType.QUICK_SCAN)
        maybeApplyDefaultEcmHeader(command)
        val resp = elmEngine.sendCommandRaw(command.commandHex, command.timeoutMs).getOrNull() ?: ""
        refreshAvailableCarLogs()
        Result.success("${command.name} sent (${command.commandHex}). ECU response: $resp")
    }

    suspend fun executeVehicleActuatorCommand(command: VehicleCommandEntity): Result<String> = withContext(Dispatchers.IO) {
        blockedReason()?.let { return@withContext Result.failure(IllegalStateException(it)) }
        if (!command.isSupported || command.commandHex.isBlank()) {
            return@withContext Result.failure(IllegalStateException(command.description.ifBlank { "Actuator not supported on this vehicle." }))
        }
        ensureActiveSession(SessionType.QUICK_SCAN)
        maybeApplyDefaultEcmHeader(command)
        val resp = elmEngine.sendCommandRaw(command.commandHex, command.timeoutMs).getOrNull() ?: ""
        refreshAvailableCarLogs()
        Result.success("${command.name} sent (${command.commandHex}). ECU response: $resp")
    }

    // Car Diagnostic & Test Log Management for AI Knowledge Injection
    suspend fun saveCurrentDiagnosticSnapshotLog(): CarLogSummary? = withContext(Dispatchers.IO) {
        val vehicle = _activeVehicle.value ?: db.vehicleDao().getDefaultVehicle() ?: return@withContext null
        val dtState = driveTestMachine.state.value
        val hasDriveTestProgress = !dtState.isIdle && !dtState.logSaved && dtState.steps.any { it.isAutoChecked || it.anomalyDetected }
        if (!currentTransport.isConnected && !hasDriveTestProgress) {
            return@withContext null
        }
        val sessionType = if (hasDriveTestProgress) SessionType.DRIVE_TEST else SessionType.LIVE_MONITOR

        val session = ScanSessionEntity(
            vehicleId = vehicle.id,
            startTimeMs = System.currentTimeMillis(),
            endTimeMs = System.currentTimeMillis(),
            sessionType = sessionType,
            adapterName = if (currentTransport.isConnected) elmEngine.detectedAdapterVersion else "OBD-II Adapter (Offline/Bench)",
            protocolUsed = vehicle.preferredProtocol ?: elmEngine.currentProtocol.description
        )
        val sId = db.scanSessionDao().insertSession(session)
        _activeSession.value = session.copy(id = sId)

        // If live sensors are streaming, capture a telemetry point snapshot
        val currentSnapshot = _liveSensors.value
        if (currentSnapshot.isNotEmpty()) {
            val point = TelemetryPointEntity(
                sessionId = sId,
                speedKph = currentSnapshot[StandardPids.SPEED.pid]?.value ?: 0f,
                engineRpm = currentSnapshot[StandardPids.RPM.pid]?.value ?: 0f,
                coolantTempC = currentSnapshot[StandardPids.COOLANT_TEMP.pid]?.value ?: 0f,
                throttlePositionPct = currentSnapshot[StandardPids.THROTTLE_POS.pid]?.value ?: 0f,
                calculatedLoadPct = currentSnapshot[StandardPids.ENGINE_LOAD.pid]?.value ?: 0f,
                mafAirflowGps = currentSnapshot[StandardPids.MAF.pid]?.value,
                mapPressureKpa = currentSnapshot[StandardPids.MAP.pid]?.value,
                stftB1 = currentSnapshot[StandardPids.STFT_B1.pid]?.value,
                ltftB1 = currentSnapshot[StandardPids.LTFT_B1.pid]?.value,
                o2VoltageFront = currentSnapshot[StandardPids.O2_VOLT_FRONT.pid]?.value,
                batteryVoltage = currentSnapshot[StandardPids.BATTERY_VOLTAGE.pid]?.value ?: 0f
            )
            db.telemetryDao().insertTelemetryBatch(listOf(point))
        }

        // If drive test state has steps, persist them to this log session
        if (hasDriveTestProgress) {
            val passedCount = dtState.steps.count { it.stepPassed }
            val dtEntity = DriveTestSessionEntity(
                sessionId = sId,
                vehicleId = vehicle.id,
                startTimeMs = System.currentTimeMillis() - (dtState.totalElapsedSeconds * 1000L),
                endTimeMs = System.currentTimeMillis(),
                isCompleted = dtState.isFinished,
                overallScore = if (dtState.overallScore > 0) dtState.overallScore else (passedCount * 14).coerceIn(40, 98),
                completedStepsCount = passedCount,
                engineHealthGrade = dtState.engineGrade.name,
                transmissionHealthGrade = dtState.transmissionGrade.name,
                emissionsReadinessGrade = dtState.emissionsGrade.name
            )
            val dtId = db.driveTestDao().insertDriveTestSession(dtEntity)
            db.driveTestDao().insertSteps(dtState.steps.map { it.copy(id = 0, testSessionId = dtId) })
        }

        val logs = refreshAvailableCarLogs()
        logs.firstOrNull { it.sessionId == sId }
    }

    // ---------------------------------------------------------------------------------------------
    // Drive test control (all state is persisted to SQLite by the state machine)
    // ---------------------------------------------------------------------------------------------

    /** Reason a live ECU action must not run right now, or null when it is allowed. */
    fun blockedReason(): String? = when {
        !currentTransport.isConnected -> "Connect your OBD-II adapter first."
        driveTestMachine.state.value.isInProgress -> "A drive test is in progress. Pause and finish it before sending ECU commands."
        else -> null
    }

    private suspend fun restoreDriveTestProgress() {
        val row = runCatching { db.driveTestProgressDao().get() }.getOrNull() ?: return
        val snapshot = runCatching { driveJson.decodeFromString<DriveTestSnapshot>(row.snapshotJson) }.getOrNull()
        if (snapshot == null) {
            db.driveTestProgressDao().clear()
            return
        }
        driveTestMachine.restore(snapshot)
        val restored = driveTestMachine.state.value
        // The drive test log is written automatically if the app died right after the last step
        if (restored.isFinished && !restored.logSaved) driveTestMachine.retrySave()
    }

    suspend fun startDriveTest(): Result<Unit> = withContext(Dispatchers.IO) {
        if (!currentTransport.isConnected) {
            return@withContext Result.failure(IllegalStateException("Connect your OBD-II adapter before starting the drive test."))
        }
        if (driveTestMachine.state.value.isInProgress) {
            return@withContext Result.failure(IllegalStateException("A drive test is already in progress."))
        }
        val vehicle = _activeVehicle.value ?: db.vehicleDao().getDefaultVehicle()
            ?: return@withContext Result.failure(IllegalStateException("Select a car profile first."))
        _driveTestSaveError.value = null
        val sessionId = startNewSession(SessionType.DRIVE_TEST)
        if (sessionId <= 0L) {
            return@withContext Result.failure(IllegalStateException("Could not create a log session."))
        }
        driveTestMachine.startTest(sessionId, vehicle.id)
        Result.success(Unit)
    }

    suspend fun resumeDriveTest(): Result<Unit> = withContext(Dispatchers.IO) {
        if (!currentTransport.isConnected) {
            return@withContext Result.failure(IllegalStateException("Reconnect your OBD-II adapter to resume the drive test."))
        }
        val state = driveTestMachine.state.value
        if (state.scanSessionId > 0 && _activeSession.value?.id != state.scanSessionId) {
            val existing = db.scanSessionDao().getSessionById(state.scanSessionId)
            if (existing != null) {
                _activeSession.value = existing
            } else {
                driveTestMachine.attachScanSession(startNewSession(SessionType.DRIVE_TEST))
            }
        }
        driveTestMachine.resumeTest()
        Result.success(Unit)
    }

    fun pauseDriveTest() = driveTestMachine.pauseTest()

    fun finishDriveTestEarly() {
        _driveTestSaveError.value = null
        driveTestMachine.finishEarly()
    }

    fun retrySaveDriveTest() {
        _driveTestSaveError.value = null
        driveTestMachine.retrySave()
    }

    /** User-initiated reset. An unsaved test also drops its half-recorded log session. */
    suspend fun resetDriveTest() = withContext(Dispatchers.IO) {
        val state = driveTestMachine.state.value
        driveTestMachine.resetTest()
        _driveTestSaveError.value = null
        if (!state.logSaved && state.scanSessionId > 0) {
            db.scanSessionDao().deleteSession(state.scanSessionId)
            if (_activeSession.value?.id == state.scanSessionId) {
                _activeSession.value = null
                if (currentTransport.isConnected) startNewSession()
            }
            refreshAvailableCarLogs()
        }
    }

    private suspend fun saveDriveTestLog(session: DriveTestSessionEntity, steps: List<DriveTestStepEntity>) {
        runCatching {
            val vehicle = _activeVehicle.value ?: db.vehicleDao().getDefaultVehicle()
            val vehicleId = session.vehicleId.takeIf { it > 0 } ?: vehicle?.id
                ?: throw IllegalStateException("No car profile available for this log.")
            db.withTransaction {
                val now = System.currentTimeMillis()
                var scanSessionId = session.sessionId
                val existing = if (scanSessionId > 0) db.scanSessionDao().getSessionById(scanSessionId) else null
                if (existing != null) {
                    db.scanSessionDao().updateSession(existing.copy(sessionType = SessionType.DRIVE_TEST, endTimeMs = now))
                } else {
                    scanSessionId = db.scanSessionDao().insertSession(
                        ScanSessionEntity(
                            vehicleId = vehicleId,
                            startTimeMs = session.startTimeMs,
                            endTimeMs = now,
                            sessionType = SessionType.DRIVE_TEST,
                            adapterName = if (currentTransport.isConnected) elmEngine.detectedAdapterVersion else "OBD-II Adapter (Offline/Bench)",
                            protocolUsed = vehicle?.preferredProtocol ?: elmEngine.currentProtocol.description
                        )
                    )
                }
                db.driveTestDao().deleteDriveTestForSession(scanSessionId)
                val testSessionId = db.driveTestDao().insertDriveTestSession(
                    session.copy(id = 0, sessionId = scanSessionId, vehicleId = vehicleId)
                )
                db.driveTestDao().insertSteps(steps.map { it.copy(id = 0, testSessionId = testSessionId) })
            }
            driveTestMachine.markLogSaved()
            refreshAvailableCarLogs()
        }.onFailure { e ->
            _driveTestSaveError.value = e.message ?: "Could not save the drive test log."
        }
    }

    suspend fun deleteCarLog(sessionId: Long) = withContext(Dispatchers.IO) {
        db.scanSessionDao().deleteSession(sessionId)
        chatAssistant.removeAttachedLog(sessionId)
        refreshAvailableCarLogs()
    }

    suspend fun refreshAvailableCarLogs(): List<CarLogSummary> = withContext(Dispatchers.IO) {
        val inProgressSessionId = driveTestMachine.state.value.let { if (it.isInProgress) it.scanSessionId else 0L }
        val sessions = db.scanSessionDao().getAllSessionsSync().filterNot { it.id == inProgressSessionId }
        val vehiclesMap = db.vehicleDao().getAllVehiclesSync().associateBy { it.id }
        val dateFormat = SimpleDateFormat("MMM dd, yyyy • hh:mm:ss a", Locale.US)

        val summaries = sessions.mapNotNull { session ->
            val vehicle = vehiclesMap[session.vehicleId]
                ?: _activeVehicle.value
                ?: db.vehicleDao().getDefaultVehicle()
                ?: return@mapNotNull null

            if (session.vehicleId != vehicle.id) {
                db.scanSessionDao().updateSession(session.copy(vehicleId = vehicle.id))
            }

            val dtcs = db.dtcDao().getDtcsForSessionSync(session.id)
            val freezeFrame = db.freezeFrameDao().getPrimaryFreezeFrame(session.id)
            val driveTest = db.driveTestDao().getDriveTestSessionSync(session.id)
            val driveSteps = if (driveTest != null) {
                db.driveTestDao().getStepsForDriveTestSync(driveTest.id)
            } else {
                emptyList()
            }
            val telemetryCount = db.telemetryDao().getTelemetryCountForSession(session.id)
            val recentPoints = db.telemetryDao().getRecentPoints(session.id, 100)

            val formattedDate = dateFormat.format(Date(session.startTimeMs))
            val carTitle = "${vehicle.year} ${vehicle.make} ${vehicle.model} ${vehicle.trim} (${vehicle.engineCode} • ${vehicle.engineDisplacementLiters}L ${vehicle.fuelType})"
            val protocol = vehicle.preferredProtocol ?: session.protocolUsed ?: "OBD-II"

            val testTypeLabel = when {
                driveTest != null || session.sessionType == SessionType.DRIVE_TEST -> "10-Min Dynamic Drive Test"
                session.sessionType == SessionType.QUICK_SCAN -> "DTC & ECU Diagnostic Scan"
                session.sessionType == SessionType.EMISSIONS -> "Emissions Readiness Check"
                else -> "Live OBD-II Telemetry Session"
            }

            val dtcFormattedList = dtcs.map { "${it.dtcCode} (${it.state.name}): ${it.standardTitle}" }
            val anomaliesList = driveSteps.filter { it.anomalyDetected && !it.anomalyNotes.isNullOrBlank() }
                .map { "Step ${it.stepIndex} (${it.stepTitle}): ${it.anomalyNotes}" }

            val telemetryStats = if (recentPoints.isNotEmpty()) {
                val maxRpm = recentPoints.maxOf { it.engineRpm }.toInt()
                val maxSpeed = recentPoints.maxOf { it.speedKph }.toInt()
                val maxCoolant = recentPoints.maxOf { it.coolantTempC }.toInt()
                val avgStft = recentPoints.mapNotNull { it.stftB1 }.average().takeIf { !it.isNaN() }
                val avgLtft = recentPoints.mapNotNull { it.ltftB1 }.average().takeIf { !it.isNaN() }
                val minBatt = recentPoints.map { it.batteryVoltage }.filter { it > 0f }.minOrNull()
                buildString {
                    append("$telemetryCount samples • Peak RPM: $maxRpm • Max Speed: $maxSpeed km/h • Max ECT: ${maxCoolant}°C")
                    avgStft?.let { append(" • Avg STFT: ${String.format(Locale.US, "%+.1f%%", it)}") }
                    avgLtft?.let { append(" • Avg LTFT: ${String.format(Locale.US, "%+.1f%%", it)}") }
                    minBatt?.let { append(" • Min Batt: ${String.format(Locale.US, "%.1fV", it)}") }
                }
            } else {
                "0 live sensor samples recorded (OBD-II hardware disconnected during log)"
            }

            val driveGrades = driveTest?.let {
                "Engine: ${it.engineHealthGrade} • Trans: ${it.transmissionHealthGrade} • Emissions: ${it.emissionsReadinessGrade}"
            }

            val knowledgeReport = buildString {
                appendLine("Log Timestamp: $formattedDate")
                appendLine("Vehicle Details: $carTitle | Displacement: ${vehicle.engineDisplacementLiters}L | Fuel: ${vehicle.fuelType}")
                appendLine("Protocol & Header: $protocol (Header: ${vehicle.targetHeader ?: "AUTO"}) | Adapter: ${session.adapterName}")
                appendLine("Test Type: $testTypeLabel")
                appendLine("Trouble Codes (DTCs): ${if (dtcFormattedList.isEmpty()) "0 DTCs detected" else dtcFormattedList.joinToString("; ")}")
                if (freezeFrame != null) {
                    appendLine(
                        "Freeze Frame (${freezeFrame.triggeringDtc}): RPM=${freezeFrame.engineRpm.toInt()}, " +
                            "Speed=${freezeFrame.vehicleSpeedKph.toInt()} km/h, ECT=${freezeFrame.coolantTempC.toInt()}°C, " +
                            "STFT=${freezeFrame.shortTermFuelTrimB1}%, LTFT=${freezeFrame.longTermFuelTrimB1}%"
                    )
                }
                if (driveTest != null) {
                    appendLine(
                        "10-Min Dynamic Drive Test Summary: Score ${driveTest.overallScore}/100 " +
                            "(${driveTest.completedStepsCount}/${driveSteps.size.coerceAtLeast(7)} steps passed) | $driveGrades"
                    )
                    driveSteps.forEach { step ->
                        val status = when {
                            step.anomalyDetected -> "ANOMALY (${step.anomalyNotes})"
                            step.stepPassed -> "PASSED"
                            else -> "NOT COMPLETED"
                        }
                        appendLine("  - Step ${step.stepIndex} [${step.stepTitle}]: $status")
                    }
                }
                appendLine("Telemetry Summary: $telemetryStats")
            }

            CarLogSummary(
                sessionId = session.id,
                vehicleId = vehicle.id,
                vehicleYear = vehicle.year,
                vehicleMake = vehicle.make,
                vehicleModel = vehicle.model,
                vehicleTrim = vehicle.trim,
                vehicleEngine = vehicle.engineCode,
                protocolUsed = protocol,
                adapterName = session.adapterName,
                sessionType = session.sessionType,
                startTimeMs = session.startTimeMs,
                endTimeMs = session.endTimeMs,
                formattedDate = formattedDate,
                carDisplayTitle = carTitle,
                testTypeLabel = testTypeLabel,
                dtcCodes = dtcFormattedList,
                driveTestScore = driveTest?.overallScore,
                driveTestStepsPassed = driveTest?.completedStepsCount,
                driveTestTotalSteps = if (driveSteps.isNotEmpty()) driveSteps.size else if (driveTest != null) 7 else null,
                driveTestGrades = driveGrades,
                driveTestAnomalies = anomaliesList,
                telemetryPointCount = telemetryCount,
                telemetrySummary = telemetryStats,
                knowledgeReport = knowledgeReport
            )
        }

        _availableCarLogs.value = summaries
        summaries
    }

    /** Every telemetry sample of a session, oldest first (used for CSV export). */
    suspend fun getAllTelemetry(sessionId: Long): List<TelemetryPointEntity> = withContext(Dispatchers.IO) {
        db.telemetryDao().getAllPointsSync(sessionId)
    }

    suspend fun getFullLogDetails(sessionId: Long): LogFullDetails? = withContext(Dispatchers.IO) {
        val session = db.scanSessionDao().getSessionById(sessionId) ?: return@withContext null
        val vehicle = db.vehicleDao().getVehicleById(session.vehicleId)
            ?: _activeVehicle.value
            ?: db.vehicleDao().getDefaultVehicle()
        val summaries = refreshAvailableCarLogs()
        val summary = summaries.firstOrNull { it.sessionId == sessionId } ?: return@withContext null
        val dtcs = db.dtcDao().getDtcsForSessionSync(sessionId)
        val freezeFrame = db.freezeFrameDao().getPrimaryFreezeFrame(sessionId)
        val driveTest = db.driveTestDao().getDriveTestSessionSync(sessionId)
        val driveSteps = if (driveTest != null) db.driveTestDao().getStepsForDriveTestSync(driveTest.id) else emptyList()
        val points = db.telemetryDao().getRecentPoints(sessionId, 50)

        LogFullDetails(
            session = session,
            vehicle = vehicle,
            summary = summary,
            dtcs = dtcs,
            freezeFrame = freezeFrame,
            driveTest = driveTest,
            driveSteps = driveSteps,
            telemetryPoints = points
        )
    }
}

data class LogFullDetails(
    val session: ScanSessionEntity,
    val vehicle: VehicleEntity?,
    val summary: CarLogSummary,
    val dtcs: List<DTCRecordEntity>,
    val freezeFrame: FreezeFrameEntity?,
    val driveTest: DriveTestSessionEntity?,
    val driveSteps: List<DriveTestStepEntity>,
    val telemetryPoints: List<TelemetryPointEntity>
)
