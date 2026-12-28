package com.pishkener.app.ui.screens.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.model.BluetoothDeviceInfo
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.PollingProfile
import com.pishkener.app.core.model.TransportType
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.ai.AiProvider
import com.pishkener.app.translation.LtrContent
import com.pishkener.app.translation.TranslationManager
import com.pishkener.app.translation.currentLanguage
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.ObdConnectionHealthDialog
import com.pishkener.app.ui.components.PishkenerDialog
import com.pishkener.app.ui.components.ProviderModelSelector
import com.pishkener.app.ui.components.SectionLabel
import com.pishkener.app.ui.components.StatusDot
import com.pishkener.app.ui.components.StatusPill
import com.pishkener.app.ui.components.VehicleProfileDialog
import com.pishkener.app.ui.theme.LocalPishkenerColors
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    repository: PishkenerRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sem = LocalPishkenerColors.current

    val activeProvider by repository.preferences.aiProvider.collectAsState()
    val savedGeminiKey by repository.preferences.geminiApiKey.collectAsState()
    val savedOpenAiKey by repository.preferences.openAiApiKey.collectAsState()
    val savedAnthropicKey by repository.preferences.anthropicApiKey.collectAsState()
    val savedGeminiModel by repository.preferences.geminiModel.collectAsState()
    val savedOpenAiModel by repository.preferences.openAiModel.collectAsState()
    val savedAnthropicModel by repository.preferences.anthropicModel.collectAsState()
    val savedTransport by repository.preferences.transportType.collectAsState()
    val savedPollingProfile by repository.preferences.pollingProfile.collectAsState()
    val savedAddress by repository.preferences.deviceAddress.collectAsState()
    val savedWifiHost by repository.preferences.wifiHost.collectAsState()
    val savedWifiPort by repository.preferences.wifiPort.collectAsState()
    val autoRunReadOnly by repository.preferences.autoRunReadOnlyAiTools.collectAsState()
    val liveToolsEnabled by repository.preferences.liveToolsEnabled.collectAsState()
    val isDarkMode by repository.preferences.darkMode.collectAsState()
    val connState by repository.connectionState.collectAsState()
    val activeVehicle by repository.activeVehicle.collectAsState()

    var selectedProvider by remember(activeProvider) { mutableStateOf(activeProvider) }
    val currentKey = when (selectedProvider) {
        AiProvider.GEMINI -> savedGeminiKey
        AiProvider.OPENAI -> savedOpenAiKey
        AiProvider.ANTHROPIC -> savedAnthropicKey
    }
    val currentModel = when (selectedProvider) {
        AiProvider.GEMINI -> savedGeminiModel
        AiProvider.OPENAI -> savedOpenAiModel
        AiProvider.ANTHROPIC -> savedAnthropicModel
    }

    var apiKeyText by remember(selectedProvider, currentKey) { mutableStateOf(currentKey) }
    var maskKey by remember { mutableStateOf(true) }
    var testingKey by remember { mutableStateOf(false) }
    var keyFeedback by remember(selectedProvider) { mutableStateOf<Pair<String, Boolean>?>(null) }

    var showInspector by remember { mutableStateOf(false) }
    var showGarage by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var languageError by remember { mutableStateOf<String?>(null) }
    val availableLanguages by TranslationManager.availableLanguages.collectAsState()
    val activeLang = currentLanguage()
    var btDevices by remember { mutableStateOf<List<BluetoothDeviceInfo>>(emptyList()) }
    var showBtMenu by remember { mutableStateOf(false) }
    var wifiHost by remember(savedWifiHost) { mutableStateOf(savedWifiHost) }
    var wifiPort by remember(savedWifiPort) { mutableStateOf(savedWifiPort.toString()) }

    if (showInspector) ObdConnectionHealthDialog(repository = repository, onDismiss = { showInspector = false })
    if (showGarage) VehicleProfileDialog(repository = repository, onDismiss = { showGarage = false })
    if (showLanguageDialog) {
        PishkenerDialog(
            title = tr("settings.language.dialog_title"),
            subtitle = tr("settings.language.dialog_subtitle"),
            icon = Icons.Rounded.Language,
            onDismissRequest = { showLanguageDialog = false },
            actions = {
                OutlinedButton(onClick = { showLanguageDialog = false }, shape = RoundedCornerShape(10.dp)) {
                    Text(tr("common.close"))
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                availableLanguages.forEach { lang ->
                    val selected = lang.path.equals(activeLang.path, ignoreCase = true) &&
                        lang.code.equals(activeLang.code, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val res = TranslationManager.selectLanguage(lang)
                                languageError = if (res.isFailure) lang.path else null
                                showLanguageDialog = false
                            }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = {
                                val res = TranslationManager.selectLanguage(lang)
                                languageError = if (res.isFailure) lang.path else null
                                showLanguageDialog = false
                            }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = lang.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(
                            text = tr(if (lang.isRtl) "settings.language.rtl_badge" else "settings.language.ltr_badge"),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Slim Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr("common.back"))
            }
            Text(tr("settings.title"), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Appearance & Garage
            SectionLabel(tr("settings.section_general"))
            DiagnosticCard(padding = 12.dp) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr("settings.dark_theme"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            tr(if (isDarkMode) "settings.dark_theme_on" else "settings.dark_theme_off"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = isDarkMode, onCheckedChange = { repository.preferences.saveDarkMode(it) })
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showLanguageDialog = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr("settings.language.title"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            "${activeLang.title} · ${tr(if (activeLang.isRtl) "settings.language.rtl_badge" else "settings.language.ltr_badge")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(tr("common.change"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                languageError?.let { failedPath ->
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        tr("settings.language.load_error", "path" to failedPath),
                        style = MaterialTheme.typography.labelSmall,
                        color = sem.fault
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showGarage = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.DirectionsCar, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr("settings.garage"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(activeVehicle?.let { "${it.year} ${it.make} ${it.model}" } ?: tr("settings.manage_vehicles"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(tr("common.open"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }

            // OBD Adapter
            SectionLabel(tr("settings.section_obd"))
            DiagnosticCard(padding = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(
                            color = when (connState) {
                                is ObdConnectionState.Connected -> if ((connState as ObdConnectionState.Connected).isEcuResponding) sem.live else sem.caution
                                is ObdConnectionState.Error -> sem.fault
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when (connState) {
                                is ObdConnectionState.Connected -> (connState as ObdConnectionState.Connected).adapterName
                                is ObdConnectionState.Connecting -> tr("settings.linking")
                                is ObdConnectionState.Error -> tr("settings.link_error")
                                ObdConnectionState.Disconnected -> tr("settings.disconnected")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    OutlinedButton(onClick = { showInspector = true }, shape = RoundedCornerShape(8.dp)) {
                        Icon(Icons.Rounded.Cable, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(tr("settings.inspector"), style = MaterialTheme.typography.labelMedium)
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

                TransportRow(tr("settings.transport_bt_spp_title"), tr("settings.transport_bt_spp_sub"), savedTransport == TransportType.BLUETOOTH_SPP) {
                    repository.setTransport(TransportType.BLUETOOTH_SPP)
                }
                if (savedTransport == TransportType.BLUETOOTH_SPP || savedTransport == TransportType.BLE_UART) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 42.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (savedAddress.isNotBlank()) savedAddress else tr("settings.auto_detect_device"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(onClick = { btDevices = repository.getPairedBluetoothDevices(); showBtMenu = true }, shape = RoundedCornerShape(8.dp)) {
                            Text(tr("settings.pick_device"), fontSize = 11.sp)
                        }
                    }
                    DropdownMenu(expanded = showBtMenu, onDismissRequest = { showBtMenu = false }) {
                        if (btDevices.isEmpty()) {
                            DropdownMenuItem(
                                text = { Text(tr("settings.no_paired_devices")) },
                                onClick = {
                                    showBtMenu = false
                                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                }
                            )
                        } else {
                            btDevices.forEach { dev ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(dev.name, fontWeight = if (dev.isLikelyObd) FontWeight.SemiBold else FontWeight.Normal)
                                            Text(dev.address, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    },
                                    onClick = {
                                        showBtMenu = false
                                        repository.setTransport(savedTransport, dev.address)
                                    }
                                )
                            }
                        }
                    }
                }

                TransportRow(tr("settings.transport_ble_title"), tr("settings.transport_ble_sub"), savedTransport == TransportType.BLE_UART) {
                    repository.setTransport(TransportType.BLE_UART)
                }
                TransportRow(tr("settings.transport_wifi_title"), tr("settings.transport_wifi_sub"), savedTransport == TransportType.WIFI_TCP) {
                    repository.setTransport(TransportType.WIFI_TCP)
                }
                if (savedTransport == TransportType.WIFI_TCP) {
                    LtrContent {
                        Row(modifier = Modifier.fillMaxWidth().padding(start = 42.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = wifiHost,
                                onValueChange = { wifiHost = it; repository.preferences.saveWifiConfig(it, wifiPort.toIntOrNull() ?: 35000) },
                                label = { Text(tr("settings.wifi_host")) },
                                singleLine = true,
                                modifier = Modifier.weight(2f)
                            )
                            OutlinedTextField(
                                value = wifiPort,
                                onValueChange = { wifiPort = it; repository.preferences.saveWifiConfig(wifiHost, it.toIntOrNull() ?: 35000) },
                                label = { Text(tr("settings.wifi_port")) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                TransportRow(tr("settings.transport_usb_title"), tr("settings.transport_usb_sub"), savedTransport == TransportType.USB_SERIAL) {
                    repository.setTransport(TransportType.USB_SERIAL)
                }
                TransportRow(tr("settings.transport_mock_title"), tr("settings.transport_mock_sub"), savedTransport == TransportType.MOCK) {
                    repository.setTransport(TransportType.MOCK)
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                Text(tr("settings.polling_profile"), style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    PollingProfile.entries.forEachIndexed { idx, prof ->
                        SegmentedButton(
                            selected = savedPollingProfile == prof,
                            onClick = { repository.preferences.savePollingProfile(prof) },
                            shape = SegmentedButtonDefaults.itemShape(idx, PollingProfile.entries.size),
                            label = { Text(tr(prof.labelKey), style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(tr(savedPollingProfile.subtitleKey), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // AI Provider Settings
            SectionLabel(tr("settings.section_ai"))
            DiagnosticCard(padding = 12.dp) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiProvider.entries.forEach { p ->
                        FilterChip(
                            selected = selectedProvider == p,
                            onClick = { selectedProvider = p; repository.saveAiProvider(p) },
                            label = { Text(p.localizedShortName(), fontSize = 11.sp, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                LtrContent {
                    OutlinedTextField(
                        value = apiKeyText,
                        onValueChange = { apiKeyText = it; keyFeedback = null },
                        label = { Text(tr("settings.api_key_label", "provider" to selectedProvider.localizedShortName())) },
                        placeholder = { Text(selectedProvider.keyPlaceholder) },
                        visualTransformation = if (maskKey) PasswordVisualTransformation() else VisualTransformation.None,
                        leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            IconButton(onClick = { maskKey = !maskKey }) {
                                Icon(if (maskKey) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                val verifiedSavedText = tr("settings.verified_saved")
                val invalidKeyText = tr("settings.invalid_key")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = {
                            repository.saveApiKeyForProvider(selectedProvider, apiKeyText)
                            scope.launch {
                                testingKey = true
                                val res = repository.validateAiProviderKey(selectedProvider, apiKeyText)
                                testingKey = false
                                keyFeedback = if (res.isSuccess) verifiedSavedText to false
                                else (res.exceptionOrNull()?.message ?: invalidKeyText) to true
                            }
                        },
                        enabled = !testingKey && apiKeyText.isNotBlank(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (testingKey) CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        else Text(tr("settings.save_verify"))
                    }
                    keyFeedback?.let { (msg, err) ->
                        Text(msg, style = MaterialTheme.typography.labelSmall, color = if (err) sem.fault else sem.live)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                ProviderModelSelector(
                    repository = repository,
                    provider = selectedProvider
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr("settings.live_tools_title"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(tr("settings.live_tools_sub"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = liveToolsEnabled,
                        onCheckedChange = {
                            repository.preferences.saveLiveToolsEnabled(it)
                            repository.chatAssistant.enableLiveTools = it
                        }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr("settings.auto_run_title"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(tr("settings.auto_run_sub"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = autoRunReadOnly,
                        enabled = liveToolsEnabled,
                        onCheckedChange = { repository.preferences.saveAutoRunReadOnlyAiTools(it) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun TransportRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.width(4.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
