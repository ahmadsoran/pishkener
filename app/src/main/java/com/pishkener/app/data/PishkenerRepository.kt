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
import com.pishkener.app.core.model.PollingFocus
import com.pishkener.app.core.model.PollingProfile
import com.pishkener.app.domain.ai.AgentToolExecutor
import com.pishkener.app.domain.ai.AgenticTools
import com.pishkener.app.domain.ai.AiObdCommandAgent
import com.pishkener.app.domain.ai.PendingAiObdCommand
import com.pishkener.app.domain.obd.Elm327Engine
import com.pishkener.app.domain.obd.ObdProtocol
import com.pishkener.app.domain.obd.StandardObdSupportResult
import com.pishkener.app.domain.obd.TorqueStandardObdCatalog
import com.pishkener.app.domain.pid.DtcDatabase
import com.pishkener.app.domain.pid.ExpressionNode
import com.pishkener.app.domain.pid.PidEquationParser
import com.pishkener.app.domain.pid.StandardPids
import com.pishkener.app.service.PishkenerObdService
import com.pishkener.app.translation.TranslationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

class PishkenerRepository(private val context: Context) {

    private val db = PishkenerDatabase.getInstance(context)
    val preferences = AppPreferences(context)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val pollDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val connectionMutex = Mutex()

    // Hardware transport & ELM327 Engine
    @Volatile
    var currentTransport: ObdTransport = createTransport(preferences.transportType.value)
        private set
    @Volatile
    private var elmEngine = Elm327Engine(currentTransport)
    val equationParser = PidEquationParser()

    // Pre-compiled AST cache so live polling never tokenizes/parses equations repeatedly
    private val compiledAstCache: Map<String, ExpressionNode> = StandardPids.ALL_STANDARD_PIDS.associate {
        it.pid to equationParser.parse(it.equation)
    }

    // Single owned connection StateFlow (never goes stale when transport changes!)
    private val _connectionState = MutableStateFlow<ObdConnectionState>(ObdConnectionState.Disconnected)
    val connectionState: StateFlow<ObdConnectionState> = _connectionState.asStateFlow()
    private var transportStateJob: Job? = null
    private var connectJob: Job? = null
    private var reconnectJob: Job? = null
    private var ecuWakeJob: Job? = null
    @Volatile
    private var userWantsConnected = false
    @Volatile
    private var pausePollingForExclusiveOp = false

    private val _connectionHealth = MutableStateFlow(ObdConnectionHealth())
    val connectionHealth: StateFlow<ObdConnectionHealth> = _connectionHealth.asStateFlow()

    private val _liveSensors = MutableStateFlow<Map<String, LiveSensorValue>>(emptyMap())
    val liveSensors: StateFlow<Map<String, LiveSensorValue>> = _liveSensors.asStateFlow()

    // Live sparkline ring buffers (last 48 samples per PID)
    private val waveformBuffers = mutableMapOf<String, ArrayDeque<Float>>()
    private val _sensorWaveforms = MutableStateFlow<Map<String, List<Float>>>(emptyMap())
    val sensorWaveforms: StateFlow<Map<String, List<Float>>> = _sensorWaveforms.asStateFlow()

    @Volatile
    private var activePollingFocus: PollingFocus = PollingFocus.DASHBOARD_DRIVE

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
    val geminiService = GeminiAiService(languageProvider = { TranslationManager.currentLanguage })
    private val aiObdCommandAgent by lazy {
        AiObdCommandAgent(geminiService, languageProvider = { TranslationManager.currentLanguage })
    }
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
            if (v != null) "${v.year} ${v.make} ${v.model} ${v.trim} (${v.engineCode})"
            else TranslationManager.t("repository.no_vehicle_selected")
        },
        obdLinkProvider = {
            val health = _connectionHealth.value
            when {
                !currentTransport.isConnected -> TranslationManager.t("repository.link_offline_adapter")
                health.isEcuResponding -> TranslationManager.t(
                    "repository.link_ecu_live",
                    "protocol" to health.protocolName,
                    "voltage" to health.batteryVoltage,
                    "qps" to "%.1f".format(health.queriesPerSecond)
                )
                health.isSocketConnected -> TranslationManager.t("repository.link_ecu_silent")
                else -> TranslationManager.t("repository.link_offline")
            }
        },
        languageProvider = { TranslationManager.currentLanguage }
    )

    // Vehicle Profile AI Generator & Database Access
    val vehicleProfileGenerator: VehicleProfileAiGenerator =
        VehicleProfileAiGenerator(geminiService, db, languageProvider = { TranslationManager.currentLanguage })
    private val tuningAiGenerator =
        VehicleTuningAiGenerator(geminiService, db, languageProvider = { TranslationManager.currentLanguage })
    val allVehicles: Flow<List<VehicleEntity>> = db.vehicleDao().getAllVehicles()

    private val _tuningSuitability = MutableStateFlow<TuningSuitability?>(null)
    val tuningSuitability: StateFlow<TuningSuitability?> = _tuningSuitability.asStateFlow()

    // Drive Test state machine
    private val persistDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val driveJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _driveTestSaveError = MutableStateFlow<String?>(null)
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
    private val MAX_WAVEFORM_SAMPLES = 48

    init {
        attachTransportStateObserver(currentTransport)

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
        chatAssistant.toolExecutor = buildAgentToolExecutor()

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

        // Seed defaults safely and reconcile active vehicle with Room DB truth
        scope.launch {
            VehicleDatabaseSeeder.seedDefaults(db)
            val all = db.vehicleDao().getAllVehiclesSync()
            val defaultVehicle = db.vehicleDao().getDefaultVehicle() ?: all.firstOrNull()?.also {
                db.vehicleDao().setDefaultVehicle(it.id)
            }
            _activeVehicle.value = defaultVehicle
            preferences.saveHasConfiguredCarProfile(all.isNotEmpty())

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

            startTelemetryFlushLoop()
        }
    }

    private fun buildAgentToolExecutor(): AgentToolExecutor = AgentToolExecutor(
        getVehicleProfileJson = {
            val v = _activeVehicle.value ?: db.vehicleDao().getDefaultVehicle()
            if (v == null) {
                JSONObject().put("error", "No vehicle profile configured").toString()
            } else {
                val counts = getCommandCountsForVehicle(v.id)
                JSONObject()
                    .put("vehicle", "${v.year} ${v.make} ${v.model} ${v.trim}")
                    .put("engine", v.engineCode)
                    .put("displacementL", v.engineDisplacementLiters)
                    .put("fuelType", v.fuelType)
                    .put("protocol", v.preferredProtocol ?: "AUTO")
                    .put("targetHeader", v.targetHeader ?: "AUTO")
                    .put("standardCommands", counts.first)
                    .put("oemCommands", counts.second)
                    .put("notes", v.notes.orEmpty())
                    .toString()
            }
        },
        getLiveTelemetryJson = {
            val health = _connectionHealth.value
            val sensors = _liveSensors.value
            val sensorsObj = JSONObject()
            sensors.values.forEach { s ->
                sensorsObj.put(s.label, "${if (s.value == s.value.toInt().toFloat()) s.value.toInt() else String.format(Locale.US, "%.2f", s.value)} ${s.unit}")
            }
            JSONObject()
                .put("connected", currentTransport.isConnected)
                .put("ecuResponding", health.isEcuResponding)
                .put("protocol", health.protocolName)
                .put("batteryVoltage", health.batteryVoltage)
                .put("pollRateQps", String.format(Locale.US, "%.1f", health.queriesPerSecond))
                .put("pollMode", health.pollModeLabel)
                .put("sensors", sensorsObj)
                .toString()
        },
        readDtcsJson = {
            if (currentTransport.isConnected && _connectionHealth.value.isEcuResponding && !driveTestMachine.state.value.isInProgress) {
                val dtcs = scanDiagnosticTroubleCodes()
                val arr = JSONArray()
                dtcs.forEach {
                    arr.put(
                        JSONObject()
                            .put("code", it.dtcCode)
                            .put("state", it.state.name)
                            .put("title", it.standardTitle)
                            .put("severity", it.severityLevel.name)
                    )
                }
                JSONObject().put("source", "live_ecu").put("count", dtcs.size).put("dtcs", arr).toString()
            } else {
                val latestId = _activeSession.value?.id ?: db.scanSessionDao().getAllSessionsSync().firstOrNull()?.id
                val cached = if (latestId != null) db.dtcDao().getDtcsForSessionSync(latestId) else emptyList()
                val arr = JSONArray()
                cached.forEach {
                    arr.put(
                        JSONObject()
                            .put("code", it.dtcCode)
                            .put("state", it.state.name)
                            .put("title", it.standardTitle)
                            .put("severity", it.severityLevel.name)
                    )
                }
                JSONObject().put("source", "saved_session").put("connected", currentTransport.isConnected).put("count", cached.size).put("dtcs", arr).toString()
            }
        },
        getSavedLogsJson = { limit ->
            val logs = refreshAvailableCarLogs().take(limit)
            val arr = JSONArray()
            logs.forEach { log ->
                arr.put(
                    JSONObject()
                        .put("sessionId", log.sessionId)
                        .put("date", log.formattedDate)
                        .put("vehicle", log.carDisplayTitle)
                        .put("type", log.testTypeLabel)
                        .put("dtcs", JSONArray(log.dtcCodes))
                        .put("telemetry", log.telemetrySummary)
                        .put("driveTestScore", log.driveTestScore)
                )
            }
            JSONObject().put("count", logs.size).put("logs", arr).toString()
        },
        executeObdCommand = { cmd, purpose, isReadOnly ->
            if (!currentTransport.isConnected) {
                return@AgentToolExecutor Result.failure(IllegalStateException(TranslationManager.t("repository.obd_not_connected")))
            }
            if (driveTestMachine.state.value.isInProgress) {
                return@AgentToolExecutor Result.failure(IllegalStateException(TranslationManager.t("repository.drive_test_busy")))
            }
            val needsApproval = !isReadOnly || !preferences.autoRunReadOnlyAiTools.value
            if (needsApproval) {
                _pendingAiObdCommand.value = PendingAiObdCommand(
                    command = cmd,
                    purpose = purpose,
                    attemptIndex = 1,
                    maxAttempts = 1
                )
                val deferred = CompletableDeferred<Boolean>()
                obdApprovalDeferred = deferred
                val approved = deferred.await()
                _pendingAiObdCommand.value = null
                obdApprovalDeferred = null
                if (!approved) {
                    return@AgentToolExecutor Result.failure(
                        IllegalStateException(TranslationManager.t("repository.command_declined", "command" to cmd))
                    )
                }
            }
            sendRawObdCommand(cmd)
        },
        autoRunReadOnlyProvider = { preferences.autoRunReadOnlyAiTools.value }
    )

    private fun attachTransportStateObserver(transport: ObdTransport) {
        transportStateJob?.cancel()
        transportStateJob = scope.launch {
            transport.connectionState.collect { st ->
                _connectionState.value = st
                if (st is ObdConnectionState.Error && userWantsConnected && pollingJob?.isActive != true) {
                    scheduleAutoReconnect(st.message)
                }
            }
        }
    }

    private fun createTransport(type: TransportType): ObdTransport {
        return when (type) {
            TransportType.BLUETOOTH_SPP -> BluetoothSppTransport(context)
            TransportType.BLE_UART -> BleUartTransport(context)
            TransportType.USB_SERIAL -> UsbSerialTransport(context)
            TransportType.WIFI_TCP -> WifiSocketTransport(
                defaultHost = preferences.wifiHost.value,
                defaultPort = preferences.wifiPort.value
            )
            TransportType.MOCK -> MockObdTransport()
        }
    }

    fun setActivePollingFocus(focus: PollingFocus) {
        activePollingFocus = focus
    }

    fun setTransport(type: TransportType, param: String = "") {
        preferences.saveTransportType(type)
        if (param.isNotBlank()) preferences.saveDeviceAddress(param)
        driveTestMachine.pauseTest("Adapter type changed")
        userWantsConnected = false
        reconnectJob?.cancel()
        connectJob?.cancel()
        ecuWakeJob?.cancel()
        scope.launch {
            connectionMutex.withLock {
                stopPolling()
                PishkenerObdService.stopService(context)
                currentTransport.disconnect()
                val next = createTransport(type)
                currentTransport = next
                elmEngine = Elm327Engine(next)
                _connectionHealth.value = ObdConnectionHealth()
                _liveSensors.value = emptyMap()
                clearWaveforms()
                attachTransportStateObserver(next)
                _connectionState.value = ObdConnectionState.Disconnected
            }
        }
    }

    fun cancelConnect() {
        userWantsConnected = false
        reconnectJob?.cancel()
        connectJob?.cancel()
        ecuWakeJob?.cancel()
        connectJob = null
        scope.launch {
            stopPolling()
            currentTransport.disconnect()
            PishkenerObdService.stopService(context)
            _connectionHealth.value = ObdConnectionHealth()
            _connectionState.value = ObdConnectionState.Disconnected
        }
    }

    suspend fun connect(targetAddress: String = ""): Result<Unit> {
        userWantsConnected = true
        reconnectJob?.cancel()

        // Wait cleanly if a previous connect attempt is winding down
        if (connectionMutex.isLocked) {
            return Result.failure(IllegalStateException("Connection already in progress"))
        }

        val job = scope.launch { } // placeholder superseded below
        job.cancel()

        val deferred = CompletableDeferred<Result<Unit>>()
        connectJob = scope.launch {
            val result = performConnect(targetAddress)
            deferred.complete(result)
        }
        return deferred.await()
    }

    private suspend fun performConnect(targetAddress: String): Result<Unit> = connectionMutex.withLock {
        try {
            stopPolling()
            val addressToUse = targetAddress.ifBlank { preferences.deviceAddress.value }
            val transportRes = currentTransport.connect(addressToUse)
            if (transportRes.isFailure) {
                userWantsConnected = false
                val msg = transportRes.exceptionOrNull()?.message ?: "Adapter not reachable"
                _connectionHealth.value = ObdConnectionHealth(isSocketConnected = false, lastError = msg)
                if (_connectionState.value !is ObdConnectionState.Error) {
                    _connectionState.value = ObdConnectionState.Error(msg)
                }
                return@withLock Result.failure(transportRes.exceptionOrNull() ?: IllegalStateException(msg))
            }

            _connectionState.value = ObdConnectionState.Connecting("Handshaking ELM327...", targetLabel = "ECU Init")
            val vehicle = _activeVehicle.value
            val targetProtocol = resolveObdProtocol(vehicle?.preferredProtocol)
            val targetHeader = vehicle?.targetHeader?.takeIf { it.isNotBlank() && !it.equals("AUTO", ignoreCase = true) }

            val initRes = elmEngine.initializeAdapter(targetProtocol, targetHeader)
            if (initRes.isFailure) {
                // Physical socket opened, but device is NOT responding as ELM327 -> disconnect cleanly!
                val errMsg = initRes.exceptionOrNull()?.message ?: "Device is not responding as an ELM327 adapter"
                currentTransport.disconnect()
                userWantsConnected = false
                _connectionHealth.value = ObdConnectionHealth(isSocketConnected = false, lastError = errMsg)
                _connectionState.value = ObdConnectionState.Error(errMsg)
                return@withLock Result.failure(IllegalStateException(errMsg))
            }

            val health = initRes.getOrThrow()
            _connectionHealth.value = health

            val adapterLabel = if (currentTransport.transportType == TransportType.MOCK) {
                "Demo Simulator (CAN)"
            } else {
                elmEngine.detectedAdapterVersion.ifBlank { currentTransport.transportType.name }
            }
            _connectionState.value = ObdConnectionState.Connected(
                transport = currentTransport.transportType,
                adapterName = adapterLabel,
                protocolName = health.protocolName,
                isEcuResponding = health.isEcuResponding
            )

            // Run safe non-destructive vehicle custom init commands (if any)
            if (health.isEcuResponding) {
                vehicle?.customInitCommands?.lines()?.forEach { line ->
                    val trimmed = line.trim()
                    if (trimmed.isBlank()) return@forEach
                    if (trimmed.contains("686AF1", ignoreCase = true)) return@forEach
                    if (trimmed.startsWith("ATZ", ignoreCase = true) || trimmed.startsWith("AT Z", ignoreCase = true)) return@forEach
                    if (trimmed.startsWith("ATSP", ignoreCase = true) && !trimmed.equals("ATSP0", ignoreCase = true)) return@forEach
                    if (trimmed.startsWith("ATIB", ignoreCase = true) || trimmed.startsWith("ATSH", ignoreCase = true)) return@forEach
                    elmEngine.sendCommandRaw(trimmed, 800L)
                }
            }

            val dt = driveTestMachine.state.value
            val resumeSession = if (dt.isInProgress && dt.scanSessionId > 0) {
                db.scanSessionDao().getSessionById(dt.scanSessionId)
            } else null
            if (resumeSession != null) {
                _activeSession.value = resumeSession
            } else if (health.isEcuResponding) {
                startNewSession()
            }

            PishkenerObdService.startService(context)
            if (health.isEcuResponding) {
                ecuWakeJob?.cancel()
                startPolling()
                Result.success(Unit)
            } else {
                scheduleEcuWakeProbe()
                Result.failure(IllegalStateException(health.lastError ?: "Adapter linked — turn ignition ON to reach ECU"))
            }
        } catch (ce: CancellationException) {
            ecuWakeJob?.cancel()
            currentTransport.disconnect()
            _connectionHealth.value = ObdConnectionHealth()
            _connectionState.value = ObdConnectionState.Disconnected
            throw ce
        }
    }

    private fun scheduleEcuWakeProbe() {
        ecuWakeJob?.cancel()
        ecuWakeJob = scope.launch(pollDispatcher) {
            while (isActive && currentTransport.isConnected && userWantsConnected && !_connectionHealth.value.isEcuResponding) {
                delay(5_000L)
                if (!isActive || !currentTransport.isConnected || pausePollingForExclusiveOp) continue
                val woke = elmEngine.probeAndActivateEcu()
                if (woke) {
                    val adapterLabel = elmEngine.detectedAdapterVersion.ifBlank { currentTransport.transportType.name }
                    _connectionHealth.value = _connectionHealth.value.copy(
                        isSocketConnected = true,
                        isEcuResponding = true,
                        protocolName = elmEngine.detectedProtocolName,
                        pollModeLabel = elmEngine.activePollModeLabel,
                        supportedPidCount = elmEngine.supportedPids.size,
                        lastError = null
                    )
                    _connectionState.value = ObdConnectionState.Connected(
                        transport = currentTransport.transportType,
                        adapterName = adapterLabel,
                        protocolName = elmEngine.detectedProtocolName,
                        isEcuResponding = true
                    )
                    if (_activeSession.value == null) startNewSession()
                    startPolling()
                    return@launch
                }
            }
        }
    }

    private fun scheduleAutoReconnect(reason: String) {
        if (reconnectJob?.isActive == true || !userWantsConnected) return
        if (currentTransport.transportType == TransportType.MOCK) return
        reconnectJob = scope.launch {
            val backoffs = listOf(1_500L, 3_000L, 6_000L)
            for ((idx, waitMs) in backoffs.withIndex()) {
                if (!userWantsConnected || currentTransport.isConnected) return@launch
                _connectionState.value = ObdConnectionState.Connecting(
                    "Reconnecting (${idx + 1}/${backoffs.size})...",
                    targetLabel = reason
                )
                delay(waitMs)
                if (!userWantsConnected || currentTransport.isConnected) return@launch
                val res = performConnect("")
                if (res.isSuccess) return@launch
            }
            userWantsConnected = false
            _connectionState.value = ObdConnectionState.Error("Link lost after 3 reconnect attempts")
        }
    }

    suspend fun disconnect() {
        userWantsConnected = false
        reconnectJob?.cancel()
        connectJob?.cancel()
        ecuWakeJob?.cancel()
        driveTestMachine.pauseTest("OBD adapter disconnected")
        connectionMutex.withLock {
            stopPolling()
            PishkenerObdService.stopService(context)
            currentTransport.disconnect()
            _connectionHealth.value = ObdConnectionHealth()
            _connectionState.value = ObdConnectionState.Disconnected
            _liveSensors.value = emptyMap()
            clearWaveforms()
            _activeSession.value?.let { s ->
                if (s.id > 0) db.scanSessionDao().updateSession(s.copy(endTimeMs = System.currentTimeMillis()))
            }
        }
    }

    private fun clearWaveforms() {
        synchronized(waveformBuffers) { waveformBuffers.clear() }
        _sensorWaveforms.value = emptyMap()
    }

    private fun appendWaveformSample(pid: String, value: Float) {
        synchronized(waveformBuffers) {
            val dq = waveformBuffers.getOrPut(pid) { ArrayDeque(MAX_WAVEFORM_SAMPLES) }
            if (dq.size >= MAX_WAVEFORM_SAMPLES) dq.removeFirst()
            dq.addLast(value)
        }
    }

    private fun snapshotWaveforms(): Map<String, List<Float>> {
        return synchronized(waveformBuffers) {
            waveformBuffers.mapValues { (_, dq) -> dq.toList() }
        }
    }

    private suspend fun startNewSession(sessionType: SessionType = SessionType.LIVE_MONITOR): Long {
        val vehicle = _activeVehicle.value ?: db.vehicleDao().getDefaultVehicle() ?: return 0L
        val session = ScanSessionEntity(
            vehicleId = vehicle.id,
            startTimeMs = System.currentTimeMillis(),
            sessionType = sessionType,
            adapterName = if (currentTransport.isConnected) elmEngine.detectedAdapterVersion else "OBD-II Adapter",
            protocolUsed = elmEngine.detectedProtocolName.ifBlank { vehicle.preferredProtocol ?: "OBD-II" }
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

    private fun filterSupported(pids: List<PidDefinition>): List<PidDefinition> {
        val sup = elmEngine.supportedPids
        if (sup.isEmpty()) return pids
        val filtered = pids.filter { it.pid in sup }
        return filtered.ifEmpty { pids }
    }

    private fun startPolling() {
        pollingJob?.cancel()
        pollingJob = scope.launch(pollDispatcher) {
            var pollCycle = 0
            var lastDriveTestTick = System.currentTimeMillis()
            var lastStatsTick = System.currentTimeMillis()
            var queryCounter = 0
            var ecuHitsInWindow = 0
            var rttSumMs = 0L
            var rttCount = 0
            var droppedFrames = 0
            var multiPidFailures = 0
            var countSuffixFailures = 0

            val fastBase = filterSupported(StandardPids.FAST_POLL_PIDS)
            val medBase = filterSupported(StandardPids.MEDIUM_POLL_PIDS)
            val slowBase = filterSupported(StandardPids.SLOW_POLL_PIDS)
            var medIndex = 0
            var slowIndex = 0
            var lastTelemetryEmitMs = 0L

            while (isActive && currentTransport.isConnected) {
                if (pausePollingForExclusiveOp) {
                    delay(60L)
                    continue
                }
                val profile = preferences.pollingProfile.value
                val timeoutMs = profile.liveTimeoutMs
                val allowMultiPid = profile.allowMultiPid && elmEngine.supportsMultiPid && multiPidFailures < 3
                val focus = activePollingFocus
                pollCycle++

                val currentSnapshot = _liveSensors.value.toMutableMap()

                // Select fast-tier PIDs based on active screen focus
                val fastTargets = when (focus) {
                    PollingFocus.HUD -> filterSupported(listOf(StandardPids.SPEED, StandardPids.RPM, StandardPids.ENGINE_LOAD))
                    PollingFocus.DASHBOARD_FUEL_AIR -> filterSupported(listOf(StandardPids.STFT_B1, StandardPids.LTFT_B1, StandardPids.MAF, StandardPids.O2_VOLT_FRONT))
                    PollingFocus.DRIVE_TEST -> filterSupported(listOf(StandardPids.RPM, StandardPids.SPEED, StandardPids.THROTTLE_POS, StandardPids.STFT_B1))
                    PollingFocus.BACKGROUND -> filterSupported(listOf(StandardPids.RPM, StandardPids.SPEED))
                    else -> fastBase
                }

                // 1. Poll FAST tier (single CAN multi-PID frame when supported!)
                if (allowMultiPid && fastTargets.size >= 2) {
                    val multiCmd = elmEngine.buildMultiPidCommand(fastTargets)
                    val resp = elmEngine.sendCommandRaw(multiCmd, timeoutMs).getOrNull()
                    queryCounter++
                    rttSumMs += elmEngine.lastCommandRttMs
                    rttCount++
                    val parsedMap = if (resp != null) elmEngine.parseMultiPidPayload(resp, fastTargets) else emptyMap()
                    if (parsedMap.isNotEmpty()) {
                        multiPidFailures = 0
                        for (pidDef in fastTargets) {
                            val bytes = parsedMap[pidDef.pid] ?: continue
                            val valFloat = evaluatePid(pidDef, bytes) ?: continue
                            ecuHitsInWindow++
                            updateSensorMap(currentSnapshot, pidDef, valFloat)
                        }
                        _liveSensors.value = currentSnapshot.toMap()
                    } else {
                        multiPidFailures++
                        if (multiPidFailures >= 3) elmEngine.disableMultiPid()
                        droppedFrames++
                    }
                } else {
                    for (pidDef in fastTargets) {
                        if (!isActive || !currentTransport.isConnected || pausePollingForExclusiveOp) break
                        val usingSuffix = elmEngine.supportsCountSuffix
                        val cmd = elmEngine.buildSinglePidCommand(pidDef, usingSuffix)
                        val resp = elmEngine.sendCommandRaw(cmd, timeoutMs).getOrNull()
                        queryCounter++
                        rttSumMs += elmEngine.lastCommandRttMs
                        rttCount++
                        val bytes = if (resp != null) elmEngine.extractPidPayloadBytes(resp, pidDef.mode, pidDef.pid) else emptyList()
                        val valFloat = if (bytes.isNotEmpty()) evaluatePid(pidDef, bytes) else null
                        if (valFloat != null) {
                            countSuffixFailures = 0
                            ecuHitsInWindow++
                            updateSensorMap(currentSnapshot, pidDef, valFloat)
                            _liveSensors.value = currentSnapshot.toMap()
                        } else {
                            droppedFrames++
                            if (usingSuffix) {
                                countSuffixFailures++
                                if (countSuffixFailures >= 3) {
                                    elmEngine.disableCountSuffix()
                                }
                            }
                        }
                    }
                }

                // 2. Poll 1 MEDIUM-tier PID every 3rd cycle (keeps fast tier blazing)
                if (pollCycle % 3 == 0 && medBase.isNotEmpty() && isActive && currentTransport.isConnected && !pausePollingForExclusiveOp) {
                    val pidDef = medBase[medIndex % medBase.size]
                    medIndex++
                    val cmd = elmEngine.buildSinglePidCommand(pidDef)
                    val resp = elmEngine.sendCommandRaw(cmd, timeoutMs).getOrNull()
                    queryCounter++
                    rttSumMs += elmEngine.lastCommandRttMs
                    rttCount++
                    val bytes = if (resp != null) elmEngine.extractPidPayloadBytes(resp, pidDef.mode, pidDef.pid) else emptyList()
                    val valFloat = if (bytes.isNotEmpty()) evaluatePid(pidDef, bytes) else null
                    if (valFloat != null) {
                        ecuHitsInWindow++
                        updateSensorMap(currentSnapshot, pidDef, valFloat)
                        _liveSensors.value = currentSnapshot.toMap()
                    }
                }

                // 3. Poll 1 SLOW-tier PID every 8th cycle, or ATRV every 24th cycle
                if (pollCycle % 8 == 0 && isActive && currentTransport.isConnected && !pausePollingForExclusiveOp) {
                    if (pollCycle % 24 == 0) {
                        val atrv = elmEngine.sendCommandRaw("ATRV", 1_500L).getOrNull().orEmpty()
                        queryCounter++
                        elmEngine.parseAdapterVoltageVolts(atrv)?.let { v ->
                            val batt = StandardPids.BATTERY_VOLTAGE
                            updateSensorMap(currentSnapshot, batt, v)
                            _liveSensors.value = currentSnapshot.toMap()
                        }
                    } else if (slowBase.isNotEmpty()) {
                        val pidDef = slowBase[slowIndex % slowBase.size]
                        slowIndex++
                        val cmd = elmEngine.buildSinglePidCommand(pidDef)
                        val resp = elmEngine.sendCommandRaw(cmd, timeoutMs).getOrNull()
                        queryCounter++
                        val bytes = if (resp != null) elmEngine.extractPidPayloadBytes(resp, pidDef.mode, pidDef.pid) else emptyList()
                        val valFloat = if (bytes.isNotEmpty()) evaluatePid(pidDef, bytes) else null
                        if (valFloat != null) {
                            ecuHitsInWindow++
                            updateSensorMap(currentSnapshot, pidDef, valFloat)
                            _liveSensors.value = currentSnapshot.toMap()
                        }
                    }
                }

                val now = System.currentTimeMillis()
                // Refresh waveform snapshots ~6x/sec for smooth sparklines without excess allocations
                if (now - lastTelemetryEmitMs >= 160L && currentSnapshot.isNotEmpty()) {
                    lastTelemetryEmitMs = now
                    _sensorWaveforms.value = snapshotWaveforms()

                    val sId = _activeSession.value?.id ?: 0L
                    if (sId > 0) {
                        telemetryQueue.add(
                            TelemetryPointEntity(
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
                                customPidsJson = "{}"
                            )
                        )
                    }
                }

                // Tick Drive Test State Machine at 1 Hz
                if (now - lastDriveTestTick >= 1000L) {
                    lastDriveTestTick = now
                    driveTestMachine.onTickSecond(
                        DriveTestTelemetryInput(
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
                    )
                }

                // Rolling 1-second link health statistics
                if (now - lastStatsTick >= 1000L) {
                    val elapsedSec = (now - lastStatsTick) / 1000f
                    val qps = if (elapsedSec > 0f) queryCounter / elapsedSec else 0f
                    val avgRtt = if (rttCount > 0) rttSumMs / rttCount else 0L
                    val battV = currentSnapshot[StandardPids.BATTERY_VOLTAGE.pid]?.value?.let {
                        String.format(Locale.US, "%.1fV", it)
                    } ?: _connectionHealth.value.batteryVoltage
                    val modeLabel = if (allowMultiPid) "CAN Multi-PID" else elmEngine.activePollModeLabel
                    _connectionHealth.value = _connectionHealth.value.copy(
                        isSocketConnected = true,
                        isEcuResponding = ecuHitsInWindow > 0 || _connectionHealth.value.isEcuResponding,
                        queriesPerSecond = qps,
                        roundTripTimeMs = avgRtt,
                        batteryVoltage = battV,
                        pollModeLabel = modeLabel,
                        supportedPidCount = elmEngine.supportedPids.size,
                        droppedFrames = droppedFrames
                    )
                    queryCounter = 0
                    ecuHitsInWindow = 0
                    rttSumMs = 0L
                    rttCount = 0
                    lastStatsTick = now
                }

                if (profile.fastDelayMs > 0L) delay(profile.fastDelayMs) else yield()
            }

            if (isActive && !currentTransport.isConnected) {
                _liveSensors.value = emptyMap()
                clearWaveforms()
                driveTestMachine.pauseTest("Connection to OBD adapter was lost")
            }
        }
    }

    private fun evaluatePid(pidDef: PidDefinition, payloadBytes: List<Int>): Float? {
        return runCatching {
            val ast = compiledAstCache[pidDef.pid] ?: equationParser.parse(pidDef.equation)
            equationParser.evaluate(ast, payloadBytes).toFloat()
        }.getOrNull()?.takeIf { it.isFinite() }
    }

    private fun updateSensorMap(
        map: MutableMap<String, LiveSensorValue>,
        pidDef: PidDefinition,
        value: Float
    ) {
        map[pidDef.pid] = LiveSensorValue(
            pid = pidDef.pid,
            label = pidDef.shortLabel,
            value = value,
            unit = pidDef.unit,
            min = pidDef.min,
            max = pidDef.max
        )
        appendWaveformSample(pidDef.pid, value)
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
        if (currentTransport.isConnected) {
            _connectionState.value = ObdConnectionState.Connected(
                transport = currentTransport.transportType,
                adapterName = elmEngine.detectedAdapterVersion.ifBlank { currentTransport.transportType.name },
                protocolName = health.protocolName,
                isEcuResponding = health.isEcuResponding
            )
        }
        if (health.isEcuResponding && (pollingJob == null || pollingJob?.isActive != true)) {
            startPolling()
        }
        return health
    }

    suspend fun sendRawAtCommand(cmd: String): Result<String> {
        return elmEngine.sendCommandRaw(cmd, 2_000L)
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

    data class DtcScanResult(
        val dtcs: List<DTCRecordEntity>,
        val hadValidEcuReply: Boolean,
        val errorMessage: String? = null,
        val partialWarning: String? = null,
        val rawMode03: String = "",
        val rawMode07: String = "",
        val rawMode0A: String = ""
    )

    // Diagnostics & DTC scanning
    suspend fun scanDiagnosticTroubleCodes(): List<DTCRecordEntity> =
        scanDiagnosticTroubleCodesDetailed().dtcs

    suspend fun scanDiagnosticTroubleCodesDetailed(): DtcScanResult = withContext(Dispatchers.IO) {
        if (!currentTransport.isConnected) {
            return@withContext DtcScanResult(
                dtcs = emptyList(),
                hadValidEcuReply = false,
                errorMessage = "OBD-II adapter is not connected."
            )
        }
        if (driveTestMachine.state.value.isInProgress) {
            return@withContext DtcScanResult(
                dtcs = emptyList(),
                hadValidEcuReply = false,
                errorMessage = "Pause the active Drive Test before scanning DTCs."
            )
        }

        val detected = mutableListOf<DTCRecordEntity>()
        val seenKeys = mutableSetOf<String>()
        var resp03 = ""
        var resp07 = ""
        var resp0A = ""
        var ok03 = false
        var ok07 = false
        var ok0A = false
        var sId = 0L

        pausePollingForExclusiveOp = true
        try {
            sId = startNewSession(SessionType.QUICK_SCAN)

            // 1. Query Mode 03 (Confirmed DTCs)
            resp03 = elmEngine.sendCommandRaw("03", 8_000L).getOrNull() ?: ""
            ok03 = elmEngine.isValidDtcReply(resp03, 0x43)
            appendParsedDtcs(resp03, 0x43, DtcState.CONFIRMED, sId, detected, seenKeys)

            // 2. Query Mode 07 (Pending DTCs)
            resp07 = elmEngine.sendCommandRaw("07", 8_000L).getOrNull() ?: ""
            ok07 = elmEngine.isValidDtcReply(resp07, 0x47)
            appendParsedDtcs(resp07, 0x47, DtcState.PENDING, sId, detected, seenKeys)

            // 3. Query Mode 0A (Permanent DTCs — older ISO 9141-2 cars may return ? / NO DATA)
            resp0A = elmEngine.sendCommandRaw("0A", 8_000L).getOrNull() ?: ""
            ok0A = elmEngine.isValidDtcReply(resp0A, 0x4A)
            appendParsedDtcs(resp0A, 0x4A, DtcState.PERMANENT, sId, detected, seenKeys)

            val hadAnyValid = ok03 || ok07 || ok0A

            if (hadAnyValid && !_connectionHealth.value.isEcuResponding) {
                _connectionHealth.value = _connectionHealth.value.copy(
                    isSocketConnected = true,
                    isEcuResponding = true,
                    lastError = null
                )
                _connectionState.value = ObdConnectionState.Connected(
                    transport = currentTransport.transportType,
                    adapterName = elmEngine.detectedAdapterVersion.ifBlank { currentTransport.transportType.name },
                    protocolName = elmEngine.detectedProtocolName,
                    isEcuResponding = true
                )
                if (pollingJob == null || pollingJob?.isActive != true) {
                    startPolling()
                }
            }

            if (sId > 0L) {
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
                    val ffResp = elmEngine.sendCommandRaw("020200", 6_000L).getOrNull() ?: ""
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

            val errorMsg = if (!hadAnyValid || (!ok03 && detected.isEmpty())) {
                "Mode 03: ${resp03.ifBlank { "timeout" }} · Mode 07: ${resp07.ifBlank { "timeout" }} · Mode 0A: ${resp0A.ifBlank { "timeout" }}. Verify ignition is ON/RUN."
            } else null

            val partialWarn = if (hadAnyValid && (!ok03 || !ok07 || !ok0A)) {
                val missing = buildList {
                    if (!ok03) add("03 (${resp03.ifBlank { "timeout" }})")
                    if (!ok07) add("07 (${resp07.ifBlank { "timeout" }})")
                    if (!ok0A) add("0A (${resp0A.ifBlank { "unsupported" }})")
                }
                "Checked ECU · No reply on Mode ${missing.joinToString(", ")}."
            } else null

            return@withContext DtcScanResult(
                dtcs = detected,
                hadValidEcuReply = hadAnyValid,
                errorMessage = errorMsg,
                partialWarning = partialWarn,
                rawMode03 = resp03,
                rawMode07 = resp07,
                rawMode0A = resp0A
            )
        } finally {
            pausePollingForExclusiveOp = false
        }
    }

    private fun appendParsedDtcs(
        response: String,
        expectedResponseModeByte: Int,
        state: DtcState,
        sessionId: Long,
        outList: MutableList<DTCRecordEntity>,
        seenKeys: MutableSet<String>
    ) {
        val codes = elmEngine.parseDtcCodes(response, expectedResponseModeByte, elmEngine.isCanBus)
        for (codeNum in codes) {
            val key = "${codeNum}_${state.name}"
            if (!seenKeys.add(key)) continue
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

    // OBD-II Generic Mode 04 DTC Clear
    suspend fun clearDiagnosticCodesGeneric(): Result<String> = withContext(Dispatchers.IO) {
        blockedReason()?.let { return@withContext Result.failure(IllegalStateException(it)) }
        val sId = _activeSession.value?.id ?: 1L
        pausePollingForExclusiveOp = true
        val resp = try {
            elmEngine.sendCommandRaw("04", 8_000L).getOrNull() ?: ""
        } finally {
            pausePollingForExclusiveOp = false
        }
        if (resp.contains("44") || resp.contains("OK") || resp.contains("NO DATA")) {
            db.dtcDao().clearDtcsForSession(sId)
            Result.success("SAE J1979 Mode 04: Diagnostic Trouble Codes and Freeze Frames cleared successfully. ECU Response: $resp")
        } else {
            Result.failure(IllegalStateException("ECU refused Mode 04 Clear (${resp.ifBlank { "timeout" }}). Verify ignition is ON with engine OFF."))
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
            trimmed.equals("ATZ", ignoreCase = true) -> 3_500L
            trimmed.startsWith("03") || trimmed.startsWith("04") || trimmed.startsWith("07") || trimmed.startsWith("0A") -> 8_000L
            trimmed.startsWith("09") || trimmed.startsWith("02") -> 6_000L
            trimmed.startsWith("01") -> 2_000L
            else -> 2_000L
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
            val targetHeader = selected.targetHeader?.takeIf { it.isNotBlank() && !it.equals("AUTO", ignoreCase = true) }
            val initRes = elmEngine.initializeAdapter(targetProtocol, targetHeader)
            if (initRes.isSuccess) {
                val health = initRes.getOrThrow()
                _connectionHealth.value = health
                if (health.isEcuResponding) startPolling()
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

    @OptIn(ExperimentalCoroutinesApi::class)
    fun getCommandsForActiveVehicle(): Flow<List<VehicleCommandEntity>> =
        _activeVehicle.flatMapLatest { vehicle ->
            val vId = vehicle?.id ?: 0L
            if (vId <= 0L) flowOf(emptyList()) else db.vehicleCommandDao().getCommandsForVehicle(vId)
        }

    /** AI-saved OEM commands only (no universal catalog); for Diagnostics → OEM tab. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun getOemCommandsForActiveVehicle(): Flow<List<VehicleCommandEntity>> =
        _activeVehicle.flatMapLatest { vehicle ->
            val vId = vehicle?.id ?: 0L
            if (vId <= 0L) flowOf(emptyList()) else db.vehicleCommandDao().getExecutableOemCommandsForVehicle(vId)
        }

    suspend fun getCommandsForActiveVehicleSync(): List<VehicleCommandEntity> = withContext(Dispatchers.IO) {
        val vId = _activeVehicle.value?.id ?: db.vehicleDao().getDefaultVehicle()?.id ?: return@withContext emptyList()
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
            val resp = elmEngine.sendCommandRaw(step.commandHex, 2500L).getOrNull() ?: "NO RESPONSE"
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
            if (currentTransport.isConnected && _connectionHealth.value.isEcuResponding) {
                startPolling()
            }
        }
        res
    }

    /**
     * Atomically saves or updates a Car Profile in SQLite and makes it active.
     * When editing an existing vehicle, preserves custom protocol/header/init/weight specs and notes.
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
            val cleanMake = make.trim()
            val cleanModel = model.trim()
            require(cleanMake.isNotBlank() && cleanModel.isNotBlank()) { "Make and model are required." }
            require(year in 1980..2030) { "Enter a valid model year (1980–2030)." }
            require(displacementLiters > 0.0 && displacementLiters <= 20.0) { "Enter a valid engine displacement in liters." }

            val existing = if (existingVehicleId != null && existingVehicleId > 0L) {
                db.vehicleDao().getVehicleById(existingVehicleId)
            } else null

            val inferredProto = existing?.preferredProtocol?.takeIf { it.isNotBlank() } ?: "Automatic OBD-II (ATSP0)"
            val inferredInit = existing?.customInitCommands?.takeIf { it.isNotBlank() } ?: "ATSP0"
            val savedVehicle = db.withTransaction {
                db.vehicleDao().clearDefaultVehicle()
                val vehicleEntity = (existing ?: VehicleEntity(
                    make = cleanMake,
                    model = cleanModel,
                    year = year,
                    trim = trim.trim().ifBlank { "Base" },
                    engineDisplacementLiters = displacementLiters,
                    engineCode = engine.trim().ifBlank { "Standard Engine" }
                )).copy(
                    id = existing?.id ?: 0L,
                    make = cleanMake,
                    model = cleanModel,
                    year = year,
                    trim = trim.trim().ifBlank { existing?.trim ?: "Base" },
                    engineDisplacementLiters = displacementLiters,
                    engineCode = engine.trim().ifBlank { existing?.engineCode ?: "Standard Engine" },
                    preferredProtocol = inferredProto,
                    targetHeader = existing?.targetHeader ?: "AUTO",
                    customInitCommands = inferredInit,
                    fuelType = fuelType.trim().uppercase(Locale.US).ifBlank { "GASOLINE" },
                    isDefault = true,
                    notes = notes.trim().ifBlank { existing?.notes.orEmpty() }
                )

                val savedId = if (existing != null) {
                    db.vehicleDao().updateVehicle(vehicleEntity)
                    existing.id
                } else {
                    db.vehicleDao().insertVehicle(vehicleEntity)
                }
                vehicleEntity.copy(id = savedId)
            }

            _activeVehicle.value = savedVehicle
            _standardObdSupportStatus.value = null
            preferences.saveHasConfiguredCarProfile(true)
            refreshAvailableCarLogs()

            if (currentTransport.isConnected && _connectionHealth.value.isEcuResponding) {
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

    fun cancelAssistantTurn() {
        chatAssistant.cancelActiveTurn()
        obdApprovalDeferred?.complete(false)
        _pendingAiObdCommand.value = null
        obdApprovalDeferred = null
    }

    suspend fun sendAssistantMessage(userText: String): Result<String> = withContext(Dispatchers.IO) {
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
