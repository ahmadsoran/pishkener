package com.pishkener.app.ui.screens.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.R
import com.pishkener.app.core.model.BluetoothDeviceInfo
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.TransportType
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.ai.AiProvider
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.ProviderModelSelector
import com.pishkener.app.ui.components.ObdConnectionHealthDialog
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.DarkBackground
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    repository: PishkenerRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Preferences & Repository state
    val activeProvider by repository.preferences.aiProvider.collectAsState()
    val savedGeminiKey by repository.preferences.geminiApiKey.collectAsState()
    val savedOpenAiKey by repository.preferences.openAiApiKey.collectAsState()
    val savedAnthropicKey by repository.preferences.anthropicApiKey.collectAsState()

    val savedGeminiModel by repository.preferences.geminiModel.collectAsState()
    val savedOpenAiModel by repository.preferences.openAiModel.collectAsState()
    val savedAnthropicModel by repository.preferences.anthropicModel.collectAsState()

    val savedTransport by repository.preferences.transportType.collectAsState()
    val savedAddress by repository.preferences.deviceAddress.collectAsState()
    val savedWifiHost by repository.preferences.wifiHost.collectAsState()
    val savedWifiPort by repository.preferences.wifiPort.collectAsState()
    val googleSearchEnabled by repository.preferences.googleSearchEnabled.collectAsState()
    val liveToolsEnabled by repository.preferences.liveToolsEnabled.collectAsState()
    val isDarkMode by repository.preferences.darkMode.collectAsState()
    val connState by repository.connectionState.collectAsState()

    var selectedProvider by remember(activeProvider) { mutableStateOf(activeProvider) }

    val currentSavedKeyForSelectedProvider = when (selectedProvider) {
        AiProvider.GEMINI -> savedGeminiKey
        AiProvider.OPENAI -> savedOpenAiKey
        AiProvider.ANTHROPIC -> savedAnthropicKey
    }
    val currentSavedModelForSelectedProvider = when (selectedProvider) {
        AiProvider.GEMINI -> savedGeminiModel
        AiProvider.OPENAI -> savedOpenAiModel
        AiProvider.ANTHROPIC -> savedAnthropicModel
    }

    var apiKeyText by remember(selectedProvider, currentSavedKeyForSelectedProvider) {
        mutableStateOf(currentSavedKeyForSelectedProvider)
    }
    var isApiKeyMasked by remember { mutableStateOf(true) }
    var isTestingApiKey by remember { mutableStateOf(false) }
    var apiKeyValidationResult by remember(selectedProvider) { mutableStateOf<String?>(null) }
    var isApiKeyValid by remember(selectedProvider) { mutableStateOf<Boolean?>(null) }

    var selectedTransport by remember(savedTransport) { mutableStateOf(savedTransport) }
    val selectedModelId = currentSavedModelForSelectedProvider

    var showInspectorDialog by remember { mutableStateOf(false) }
    var bluetoothDevices by remember { mutableStateOf<List<BluetoothDeviceInfo>>(emptyList()) }
    var showDeviceDropdown by remember { mutableStateOf(false) }

    var wifiHostText by remember(savedWifiHost) { mutableStateOf(savedWifiHost) }
    var wifiPortText by remember(savedWifiPort) { mutableStateOf(savedWifiPort.toString()) }

    if (showInspectorDialog) {
        ObdConnectionHealthDialog(
            repository = repository,
            onDismiss = { showInspectorDialog = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Toolbar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Pishkener Settings",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Hardware transports, theme & Multi-AI Providers",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { repository.preferences.saveDarkMode(!isDarkMode) }) {
                Icon(
                    if (isDarkMode) Icons.Default.DarkMode else Icons.Default.LightMode,
                    contentDescription = "Toggle Dark Mode",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Appearance & Display Theme Card with Switch
        DiagnosticCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (isDarkMode) Icons.Default.DarkMode else Icons.Default.LightMode,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Dark Mode",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isDarkMode) "Cyber-Automotive dark slate theme active" else "Clean technical paper light theme active",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = isDarkMode,
                    onCheckedChange = { repository.preferences.saveDarkMode(it) }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Quick OBD Connection Health & Inspector Banner
        DiagnosticCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Cable, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "OBD LINK STATUS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when (connState) {
                                is ObdConnectionState.Connected -> "Connected: ${(connState as ObdConnectionState.Connected).adapterName}"
                                is ObdConnectionState.Connecting -> "Connecting..."
                                is ObdConnectionState.Error -> "Connection Error"
                                ObdConnectionState.Disconnected -> "Disconnected"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Button(
                    onClick = { showInspectorDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Test Link", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Hardware Transport Selection
        DiagnosticCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Router, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "HARDWARE OBD-II ADAPTER TYPE",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(10.dp))

            // Bluetooth Classic SPP
            TransportOption(
                title = "Bluetooth Classic (RFCOMM SPP) [Standard OBD]",
                description = "Recommended for OBDLink MX+, vLinker MC, and generic ELM327 Bluetooth dongles",
                selected = selectedTransport == TransportType.BLUETOOTH_SPP,
                onClick = {
                    selectedTransport = TransportType.BLUETOOTH_SPP
                    repository.setTransport(TransportType.BLUETOOTH_SPP)
                }
            )

            if (selectedTransport == TransportType.BLUETOOTH_SPP) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 32.dp, top = 4.dp, bottom = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (savedAddress.isNotBlank()) "Target: $savedAddress" else "No specific device selected (Auto-pair)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedButton(
                            onClick = {
                                bluetoothDevices = repository.getPairedBluetoothDevices()
                                showDeviceDropdown = true
                            }
                        ) {
                            Text("Pick Device", fontSize = 11.sp)
                        }
                    }

                    DropdownMenu(
                        expanded = showDeviceDropdown,
                        onDismissRequest = { showDeviceDropdown = false }
                    ) {
                        if (bluetoothDevices.isEmpty()) {
                            DropdownMenuItem(
                                text = { Text("No paired Bluetooth devices found") },
                                onClick = {
                                    showDeviceDropdown = false
                                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                }
                            )
                        } else {
                            bluetoothDevices.forEach { dev ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(dev.name, fontWeight = if (dev.isLikelyObd) FontWeight.Bold else FontWeight.Normal)
                                            Text(dev.address, fontSize = 10.sp, color = Color.Gray)
                                        }
                                    },
                                    onClick = {
                                        showDeviceDropdown = false
                                        repository.setTransport(TransportType.BLUETOOTH_SPP, dev.address)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // WiFi TCP Socket
            TransportOption(
                title = "WiFi TCP Socket",
                description = "For WiFi ELM327 transceivers emitting their own network (e.g. 192.168.0.10:35000)",
                selected = selectedTransport == TransportType.WIFI_TCP,
                onClick = {
                    selectedTransport = TransportType.WIFI_TCP
                    repository.setTransport(TransportType.WIFI_TCP)
                }
            )

            if (selectedTransport == TransportType.WIFI_TCP) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 32.dp, top = 4.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = wifiHostText,
                        onValueChange = {
                            wifiHostText = it
                            repository.preferences.saveWifiConfig(it, wifiPortText.toIntOrNull() ?: 35000)
                        },
                        label = { Text("IP Host", fontSize = 11.sp) },
                        modifier = Modifier.weight(2f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = wifiPortText,
                        onValueChange = {
                            wifiPortText = it
                            repository.preferences.saveWifiConfig(wifiHostText, it.toIntOrNull() ?: 35000)
                        },
                        label = { Text("Port", fontSize = 11.sp) },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
            }

            // Bluetooth Low Energy
            TransportOption(
                title = "Bluetooth Low Energy (BLE GATT UART)",
                description = "Nordic Semiconductor & HM-10 Low Energy OBD adapters",
                selected = selectedTransport == TransportType.BLE_UART,
                onClick = {
                    selectedTransport = TransportType.BLE_UART
                    repository.setTransport(TransportType.BLE_UART)
                }
            )

            // USB Serial Host
            TransportOption(
                title = "USB Serial Host (Wired Cable)",
                description = "FTDI, CP2102, CH340, and PL2303 USB OBD cables via USB OTG",
                selected = selectedTransport == TransportType.USB_SERIAL,
                onClick = {
                    selectedTransport = TransportType.USB_SERIAL
                    repository.setTransport(TransportType.USB_SERIAL)
                }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Multi-Provider AI Integration & Model Selection (Gemini, OpenAI, Anthropic)
        DiagnosticCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "MULTI-PROVIDER AI CONFIGURATION",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Active Provider: ${selectedProvider.displayName} • ${selectedModelId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            // 3-Provider Selector Row (Gemini, OpenAI, Anthropic)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AiProvider.values().forEach { provider ->
                    val isSelected = selectedProvider == provider
                    val hasSavedKey = when (provider) {
                        AiProvider.GEMINI -> savedGeminiKey.isNotBlank()
                        AiProvider.OPENAI -> savedOpenAiKey.isNotBlank()
                        AiProvider.ANTHROPIC -> savedAnthropicKey.isNotBlank()
                    }
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            selectedProvider = provider
                            repository.saveAiProvider(provider)
                        },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (hasSavedKey) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(CleanGreenDark)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                Text(
                                    text = provider.shortName,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // API Key Input for Selected Provider
            OutlinedTextField(
                value = apiKeyText,
                onValueChange = {
                    apiKeyText = it
                    apiKeyValidationResult = null
                    isApiKeyValid = null
                },
                label = { Text("${selectedProvider.displayName} API Key") },
                placeholder = { Text(selectedProvider.keyPlaceholder) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                visualTransformation = if (isApiKeyMasked) PasswordVisualTransformation() else VisualTransformation.None,
                trailingIcon = {
                    IconButton(onClick = { isApiKeyMasked = !isApiKeyMasked }) {
                        Icon(
                            if (isApiKeyMasked) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = "Toggle Key Visibility"
                        )
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary
                ),
                singleLine = true
            )

            // Save and Test Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        repository.saveAiProvider(selectedProvider)
                        repository.saveApiKeyForProvider(selectedProvider, apiKeyText)
                        scope.launch {
                            isTestingApiKey = true
                            val testRes = repository.validateAiProviderKey(
                                provider = selectedProvider,
                                key = apiKeyText
                            )
                            isTestingApiKey = false
                            if (testRes.isSuccess) {
                                val modelsRes = repository.refreshModelsForProvider(selectedProvider, apiKeyText)
                                isApiKeyValid = true
                                apiKeyValidationResult = modelsRes.fold(
                                    onSuccess = { "API Key verified! Loaded ${it.size} ${selectedProvider.shortName} models." },
                                    onFailure = { "API Key verified, but models failed to load: ${it.message}" }
                                )
                            } else {
                                isApiKeyValid = false
                                apiKeyValidationResult = testRes.exceptionOrNull()?.message ?: "Validation failed"
                            }
                        }
                    },
                    enabled = !isTestingApiKey && apiKeyText.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    if (isTestingApiKey) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Verifying...")
                    } else {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save & Verify ${selectedProvider.shortName} Key")
                    }
                }

                if (apiKeyText.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            apiKeyText = ""
                            repository.saveApiKeyForProvider(selectedProvider, "")
                            apiKeyValidationResult = "${selectedProvider.displayName} key cleared."
                            isApiKeyValid = null
                        }
                    ) {
                        Text("Clear")
                    }
                }
            }

            // Validation Feedback
            if (apiKeyValidationResult != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isApiKeyValid == true) CleanGreenDark.copy(alpha = 0.15f)
                            else if (isApiKeyValid == false) ErrorRedDark.copy(alpha = 0.15f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isApiKeyValid == true) Icons.Default.CheckCircle else Icons.Default.Error,
                        contentDescription = null,
                        tint = if (isApiKeyValid == true) CleanGreenDark else ErrorRedDark,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = apiKeyValidationResult!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isApiKeyValid == true) CleanGreenDark else ErrorRedDark
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Keys are securely stored per-provider in local SharedPreferences. Get your API key from ${selectedProvider.docsHint}. Switch providers anytime — all saved keys are preserved.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 16.sp
            )

            Spacer(modifier = Modifier.height(14.dp))

            // AI Capabilities & Tools Toggles
            Text(
                text = "AI CAPABILITIES & DIAGNOSTIC TOOLS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Google Search Grounding Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.TravelExplore, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Web Search Grounding",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Enables live web search for TSB bulletins, OEM recalls, and real-time parts pricing.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = googleSearchEnabled,
                    onCheckedChange = {
                        repository.preferences.saveGoogleSearchEnabled(it)
                        repository.chatAssistant.enableGoogleSearch = it
                    }
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Live Vehicle Telemetry Tools Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Bolt, contentDescription = null, tint = WarningAmberDark, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Live Vehicle Telemetry Context & Tools",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Injects active OBD-II sensors, fuel trims, DTCs, and allows live ECU function queries.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = liveToolsEnabled,
                    onCheckedChange = {
                        repository.preferences.saveLiveToolsEnabled(it)
                        repository.chatAssistant.enableLiveTools = it
                    }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "${selectedProvider.shortName.uppercase()} MODELS (LIVE FROM API)",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(4.dp))

            ProviderModelSelector(repository = repository, provider = selectedProvider)
        }

        Spacer(modifier = Modifier.height(18.dp))

        // About Pishkener Brand & Architecture Card
        DiagnosticCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.size(68.dp)
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.app_logo),
                            contentDescription = "Pishkener Icon",
                            modifier = Modifier.size(56.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pishkener Automotive",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Version 1.0.0 • Build 2026.10",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Real-time OBD-II ELM327 protocol engine, Mitsubishi enhanced telemetry, and AI mechanic diagnostic integration.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
fun TransportOption(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(text = description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
