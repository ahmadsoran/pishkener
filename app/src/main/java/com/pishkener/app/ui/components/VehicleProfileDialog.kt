package com.pishkener.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pishkener.app.core.database.entity.VehicleEntity
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.ai.AiProvider
import com.pishkener.app.domain.ai.VehicleProfileGenerationResult
import com.pishkener.app.domain.obd.StandardObdSupportResult
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark
import kotlinx.coroutines.launch

/**
 * Forced startup Car Profile Setup screen shown before the user enters the app.
 * Saves the user's real car profile details into SQLite (`vehicles` table) and uses
 * the universal Torque Pro SAE J1979 commands (`vehicle_commands` where `isGeneral = true`)
 * by default without requiring an AI API key or running automatic checks.
 */
@Composable
fun ForcedInitialCarProfileSetupScreen(
    repository: PishkenerRepository,
    onProfileConfirmed: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val vehicles by repository.allVehicles.collectAsState(initial = emptyList())

    var make by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var yearStr by remember { mutableStateOf("2015") }
    var trim by remember { mutableStateOf("Base") }
    var engine by remember { mutableStateOf("2.0L 4-Cylinder") }
    var displacementStr by remember { mutableStateOf("2.0") }
    var fuelType by remember { mutableStateOf("GASOLINE") }
    var notes by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.DirectionsCar,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Setup Your Car Profile",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Required before starting Pishkener monitoring & diagnostics",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Enter your car details below to save your vehicle profile in the database. All screens, live telemetry, drive tests, and diagnostic logs will be based on this car profile using the built-in OBD-2 Kotlin Library commands by default (no AI API key required).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // If a real car profile already exists in DB (e.g. 2000 Mitsubishi Galant ES), allow 1-tap selection
            if (vehicles.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "SAVED CAR PROFILES IN DATABASE (${vehicles.size}):",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        vehicles.forEachIndexed { idx, v ->
                            if (idx > 0) Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${v.year} ${v.make} ${v.model} ${v.trim}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${v.engineCode} • ${v.engineDisplacementLiters}L • ${v.fuelType}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        scope.launch {
                                            repository.selectActiveVehicle(v.id)
                                            onProfileConfirmed()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Continue with Car", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // New Car Profile Form Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "CREATE & SAVE YOUR CAR PROFILE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = CleanGreenDark
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = make,
                        onValueChange = { make = it },
                        label = { Text("Brand / Make * (e.g. Mitsubishi, Toyota, Honda, Ford)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text("Model * (e.g. Galant, Camry, Civic, Mustang)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = yearStr,
                            onValueChange = { yearStr = it },
                            label = { Text("Year * (e.g. 2000)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = trim,
                            onValueChange = { trim = it },
                            label = { Text("Trim (e.g. ES, SE, GT)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = engine,
                        onValueChange = { engine = it },
                        label = { Text("Engine Code / Spec (e.g. 4G64 SOHC 16V, 2.5L A25A)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = displacementStr,
                            onValueChange = { displacementStr = it },
                            label = { Text("Displacement (L)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = fuelType,
                            onValueChange = { fuelType = it },
                            label = { Text("Fuel (GASOLINE/DIESEL)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes (Optional: USDM, JDM, Transmission, etc.)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    errorMessage?.let { err ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "⚠️ $err",
                            style = MaterialTheme.typography.bodySmall,
                            color = ErrorRedDark
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = {
                            if (make.isBlank() || model.isBlank()) {
                                errorMessage = "Please enter your car's Brand/Make and Model."
                                return@Button
                            }
                            val parsedYear = yearStr.toIntOrNull() ?: 2015
                            val parsedDisp = displacementStr.toDoubleOrNull() ?: 2.0
                            isSaving = true
                            errorMessage = null
                            scope.launch {
                                val res = repository.saveCarProfile(
                                    make = make.trim(),
                                    model = model.trim(),
                                    year = parsedYear,
                                    trim = trim.trim().ifBlank { "Base" },
                                    engine = engine.trim().ifBlank { "Standard Engine" },
                                    displacementLiters = parsedDisp,
                                    fuelType = fuelType.trim().ifBlank { "GASOLINE" },
                                    notes = notes.trim()
                                )
                                isSaving = false
                                if (res.isSuccess) {
                                    onProfileConfirmed()
                                } else {
                                    errorMessage = res.exceptionOrNull()?.message ?: "Failed to save profile"
                                }
                            }
                        },
                        enabled = !isSaving,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = CleanGreenDark, contentColor = Color.White)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Car Profile & Start App", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Dialog opened from the Dashboard "Check Car Support" button.
 * Manually checks whether the default Torque Pro SAE J1979 commands support the user's
 * active car profile, and if not (or if OEM commands are missing), offers an option to search
 * online with Gemini AI (with inline API key setup if not configured yet).
 */
@Composable
fun CarSupportCheckDialog(
    repository: PishkenerRepository,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val activeVehicle by repository.activeVehicle.collectAsState()
    val activeProvider by repository.preferences.aiProvider.collectAsState()
    val savedGeminiKey by repository.preferences.geminiApiKey.collectAsState()
    val savedOpenAiKey by repository.preferences.openAiApiKey.collectAsState()
    val savedAnthropicKey by repository.preferences.anthropicApiKey.collectAsState()
    val savedApiKey = when (activeProvider) {
        AiProvider.GEMINI -> savedGeminiKey
        AiProvider.OPENAI -> savedOpenAiKey
        AiProvider.ANTHROPIC -> savedAnthropicKey
    }

    var isChecking by remember { mutableStateOf(true) }
    var checkResult by remember { mutableStateOf<StandardObdSupportResult?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var showInlineApiKeyInput by remember { mutableStateOf(false) }
    var apiKeyDraft by remember(activeProvider, savedApiKey) { mutableStateOf(savedApiKey) }
    var isSearchingAiOnline by remember { mutableStateOf(false) }
    var aiSuccessResult by remember { mutableStateOf<VehicleProfileGenerationResult?>(null) }

    LaunchedEffect(activeVehicle?.id) {
        isChecking = true
        errorMessage = null
        val res = repository.checkStandardObdSupportForCar(activeVehicle?.id)
        isChecking = false
        if (res.isSuccess) {
            checkResult = res.getOrThrow()
        } else {
            errorMessage = res.exceptionOrNull()?.message ?: "Failed to check car support"
        }
    }

    Dialog(
        onDismissRequest = { if (!isSearchingAiOnline) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 24.dp),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            Icons.AutoMirrored.Filled.FactCheck,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Car Command Support Check",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = activeVehicle?.let { "${it.year} ${it.make} ${it.model} ${it.trim} (${it.engineCode})" }
                                    ?: "No Car Profile Selected",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, enabled = !isSearchingAiOnline) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(12.dp))

                if (isChecking) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Checking Torque Pro SAE J1979 command compatibility...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (checkResult != null) {
                    val result = checkResult!!
                    val statusColor = if (result.recommendsAiOnlineSearch) WarningAmberDark else CleanGreenDark

                    // Status Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(statusColor.copy(alpha = 0.12f))
                            .border(1.dp, statusColor.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            .padding(14.dp)
                    ) {
                        Text(
                            text = result.statusHeadline,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = statusColor
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = result.detailedMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Breakdown Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    "Standard PIDs: ${result.supportedPidsCount}/${result.totalLibraryPidsCount}",
                                    fontSize = 11.sp
                                )
                            }
                        )
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    if (result.hasEnhancedOemCommands) "OEM Commands: Installed" else "OEM Commands: Missing",
                                    fontSize = 11.sp
                                )
                            }
                        )
                    }

                    // AI Online Discovery Section if library does not support all features
                    if (result.recommendsAiOnlineSearch && aiSuccessResult == null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                .padding(14.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Find Car Commands Online with AI",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Since the standard OBD-2 library does not cover manufacturer-specific PIDs, ECU resets, or bi-directional actuators for ${result.carTitle}, you can use ${activeProvider.displayName} to search online and save them to your car profile.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (savedApiKey.isBlank() || showInlineApiKeyInput) {
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = apiKeyDraft,
                                    onValueChange = { apiKeyDraft = it },
                                    label = { Text("${activeProvider.displayName} API Key (Required for AI Search)") },
                                    placeholder = { Text(activeProvider.keyPlaceholder) },
                                    leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                            }

                            if (isSearchingAiOnline) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Searching online for ${result.carTitle} OBD-II & OEM commands via ${activeProvider.shortName}...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Button(
                                onClick = {
                                    val v = activeVehicle ?: return@Button
                                    val keyToUse = apiKeyDraft.trim().ifBlank { savedApiKey.trim() }
                                    if (keyToUse.isBlank()) {
                                        showInlineApiKeyInput = true
                                        errorMessage = "Please enter your ${activeProvider.displayName} API Key above first to search online with AI."
                                        return@Button
                                    }
                                    if (apiKeyDraft.isNotBlank() && apiKeyDraft != savedApiKey) {
                                        repository.saveApiKeyForProvider(activeProvider, apiKeyDraft.trim())
                                    }
                                    errorMessage = null
                                    isSearchingAiOnline = true
                                    scope.launch {
                                        val aiRes = repository.generateCarProfileWithAi(
                                            make = v.make,
                                            model = v.model,
                                            year = v.year,
                                            trim = v.trim,
                                            engine = v.engineCode,
                                            notes = v.notes ?: "",
                                            targetVehicleId = v.id
                                        )
                                        isSearchingAiOnline = false
                                        if (aiRes.isSuccess) {
                                            aiSuccessResult = aiRes.getOrThrow()
                                            val refreshed = repository.checkStandardObdSupportForCar(v.id)
                                            if (refreshed.isSuccess) {
                                                checkResult = refreshed.getOrThrow()
                                            }
                                        } else {
                                            errorMessage = aiRes.exceptionOrNull()?.message ?: "AI online command search failed"
                                        }
                                    }
                                },
                                enabled = !isSearchingAiOnline,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Search Online with AI & Save Commands")
                            }
                        }
                    }

                    aiSuccessResult?.let { gen ->
                        Spacer(modifier = Modifier.height(12.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(CleanGreenDark.copy(alpha = 0.14f))
                                .border(1.dp, CleanGreenDark, RoundedCornerShape(10.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "✓ AI Online Commands Saved for ${gen.vehicle.year} ${gen.vehicle.make} ${gen.vehicle.model}!",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = CleanGreenDark
                            )
                            Text(
                                text = "Added ${gen.supportedLivePidsCount} live PIDs, ${gen.supportedModuleDiagnosticsCount} module diagnostics (SRS/ABS/…), ${gen.supportedResetsCount} resets, ${gen.supportedActuatorsCount} actuators. All AI commands are tagged unverified with source — confirm before use.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "⚠️ $err",
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorRedDark
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isChecking = true
                                errorMessage = null
                                val res = repository.checkStandardObdSupportForCar(activeVehicle?.id)
                                isChecking = false
                                if (res.isSuccess) {
                                    checkResult = res.getOrThrow()
                                } else {
                                    errorMessage = res.exceptionOrNull()?.message
                                }
                            }
                        },
                        enabled = !isChecking && !isSearchingAiOnline
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Re-Check", fontSize = 12.sp)
                    }

                    Button(
                        onClick = onDismiss,
                        enabled = !isSearchingAiOnline
                    ) {
                        Text("Done")
                    }
                }
            }
        }
    }
}

@Composable
fun VehicleProfileDialog(
    repository: PishkenerRepository,
    initialShowCreateForm: Boolean = false,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val vehicles by repository.allVehicles.collectAsState(initial = emptyList())
    val activeVehicle by repository.activeVehicle.collectAsState()
    val driveTestState by repository.driveTestState.collectAsState()
    val isDriveTestInProgress = driveTestState.isInProgress

    var showCreateOrAiForm by remember { mutableStateOf(initialShowCreateForm) }
    var prefillVehicle by remember { mutableStateOf<VehicleEntity?>(null) }
    var detailVehicle by remember { mutableStateOf<VehicleEntity?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    val commandCounts = remember { mutableStateMapOf<Long, Pair<Int, Int>>() }
    LaunchedEffect(vehicles) {
        vehicles.forEach { v ->
            commandCounts[v.id] = repository.getCommandCountsForVehicle(v.id)
        }
    }

    PishkenerDialog(
        onDismissRequest = onDismiss,
        icon = Icons.Default.DirectionsCar,
        title = "Garage",
        subtitle = "${vehicles.size} saved profile${if (vehicles.size == 1) "" else "s"} · tap one for details",
        maxHeightFraction = 0.88f,
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Close")
                }
                Button(
                    onClick = {
                        prefillVehicle = null
                        showCreateOrAiForm = true
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = CleanGreenDark)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add vehicle")
                }
            }
        }
    ) {
        statusMessage?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.labelMedium,
                color = if (isError) ErrorRedDark else CleanGreenDark,
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }

        activeVehicle?.let { active ->
            ActiveVehicleHeroCard(
                vehicle = active,
                generalCmdCount = commandCounts[active.id]?.first ?: 0,
                oemCmdCount = commandCounts[active.id]?.second ?: 0,
                onOpenDetails = { detailVehicle = active }
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        if (isDriveTestInProgress) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(WarningAmberDark.copy(alpha = 0.12f))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = WarningAmberDark, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Drive test in progress — finish before switching profiles.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        Text(
            text = "All vehicles",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (vehicles.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    Icons.Default.DirectionsCar,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(52.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "No vehicles yet",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Add your car to tie OBD commands, logs, and AI to the right ECU.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                vehicles.forEach { vehicle ->
                    val counts = commandCounts[vehicle.id]
                    VehicleProfileListRow(
                        vehicle = vehicle,
                        isActive = activeVehicle?.id == vehicle.id,
                        oemCmdCount = counts?.second ?: 0,
                        onClick = { detailVehicle = vehicle }
                    )
                }
            }
        }
    }

    detailVehicle?.let { vehicle ->
        val counts = commandCounts[vehicle.id]
        VehicleProfileDetailDialog(
            vehicle = vehicle,
            isActive = activeVehicle?.id == vehicle.id,
            generalCmdCount = counts?.first ?: 0,
            oemCmdCount = counts?.second ?: 0,
            selectionEnabled = !isDriveTestInProgress,
            canDelete = vehicles.size > 1 && !isDriveTestInProgress,
            onDismiss = { detailVehicle = null },
            onSelect = {
                scope.launch {
                    val res = repository.selectActiveVehicle(vehicle.id)
                    if (res.isSuccess) {
                        statusMessage = "Now using ${vehicle.year} ${vehicle.make} ${vehicle.model}."
                        isError = false
                        detailVehicle = null
                    } else {
                        statusMessage = res.exceptionOrNull()?.message
                        isError = true
                    }
                }
            },
            onEdit = {
                detailVehicle = null
                prefillVehicle = vehicle
                showCreateOrAiForm = true
            },
            onAiCommands = {
                detailVehicle = null
                prefillVehicle = vehicle
                showCreateOrAiForm = true
            },
            onDelete = {
                scope.launch {
                    val res = repository.deleteVehicleProfile(vehicle.id)
                    if (res.isFailure) {
                        statusMessage = res.exceptionOrNull()?.message
                        isError = true
                    } else {
                        statusMessage = "Profile removed."
                        isError = false
                        detailVehicle = null
                    }
                }
            }
        )
    }

    if (showCreateOrAiForm) {
        AiCarConfigFormDialog(
            repository = repository,
            initialVehicle = prefillVehicle,
            onDismiss = { showCreateOrAiForm = false },
            onCarProfileSaved = { vehicle ->
                showCreateOrAiForm = false
                scope.launch {
                    commandCounts[vehicle.id] = repository.getCommandCountsForVehicle(vehicle.id)
                }
                statusMessage = "Saved ${vehicle.year} ${vehicle.make} ${vehicle.model}."
                isError = false
            },
            onProfileGenerated = { res ->
                showCreateOrAiForm = false
                scope.launch {
                    commandCounts[res.vehicle.id] = repository.getCommandCountsForVehicle(res.vehicle.id)
                }
                statusMessage =
                    "AI added ${res.supportedLivePidsCount} PIDs, ${res.supportedModuleDiagnosticsCount} module commands, ${res.supportedResetsCount} resets, ${res.supportedActuatorsCount} actuators."
                isError = false
            }
        )
    }
}

@Composable
private fun ActiveVehicleHeroCard(
    vehicle: VehicleEntity,
    generalCmdCount: Int,
    oemCmdCount: Int,
    onOpenDetails: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenDetails)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                StatusPill(text = "Active now", color = CleanGreenDark)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "${vehicle.year} ${vehicle.make} ${vehicle.model}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${vehicle.trim} · ${vehicle.engineCode}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "View details",
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(
                onClick = {},
                label = { Text("${vehicle.engineDisplacementLiters}L ${vehicle.fuelType}", fontSize = 11.sp) }
            )
            AssistChip(
                onClick = {},
                label = {
                    Text(
                        if (oemCmdCount > 0) "$generalCmdCount std + $oemCmdCount OEM" else "$generalCmdCount OBD commands",
                        fontSize = 11.sp
                    )
                }
            )
        }
    }
}

@Composable
private fun VehicleProfileListRow(
    vehicle: VehicleEntity,
    isActive: Boolean,
    oemCmdCount: Int,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            )
            .border(
                1.dp,
                if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${vehicle.year} ${vehicle.make} ${vehicle.model}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = buildString {
                    append(vehicle.trim)
                    append(" · ")
                    append(vehicle.engineCode)
                    if (oemCmdCount > 0) append(" · $oemCmdCount OEM cmds")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        if (isActive) {
            StatusPill(text = "Active", color = CleanGreenDark, modifier = Modifier.padding(end = 4.dp))
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun VehicleProfileDetailDialog(
    vehicle: VehicleEntity,
    isActive: Boolean,
    generalCmdCount: Int,
    oemCmdCount: Int,
    selectionEnabled: Boolean,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onAiCommands: () -> Unit,
    onDelete: () -> Unit
) {
    val protocolShort = (vehicle.preferredProtocol ?: "Automatic OBD-II")
        .substringBefore("(")
        .trim()
    val headerLine = vehicle.targetHeader?.takeIf { it.isNotBlank() && !it.equals("AUTO", ignoreCase = true) }

    PishkenerDialog(
        onDismissRequest = onDismiss,
        icon = Icons.Default.Speed,
        title = "${vehicle.make} ${vehicle.model}",
        subtitle = "${vehicle.year} · ${vehicle.trim}",
        maxHeightFraction = 0.9f,
        footer = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isActive) {
                    Button(
                        onClick = onSelect,
                        enabled = selectionEnabled,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (selectionEnabled) "Use this vehicle" else "Unavailable during drive test")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Edit")
                    }
                    OutlinedButton(onClick = onAiCommands, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("AI cmds")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDelete, enabled = canDelete) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Delete", color = if (canDelete) ErrorRedDark else MaterialTheme.colorScheme.outline)
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close")
                    }
                }
            }
        }
    ) {
        if (isActive) {
            StatusPill(text = "Active profile", color = CleanGreenDark)
            Spacer(modifier = Modifier.height(12.dp))
        }

        ProfileDetailSectionTitle("Powertrain")
        ProfileSpecGrid(
            ProfileSpec("Engine", vehicle.engineCode),
            ProfileSpec("Displacement", "${vehicle.engineDisplacementLiters} L"),
            ProfileSpec("Fuel", vehicle.fuelType)
        )

        Spacer(modifier = Modifier.height(16.dp))
        ProfileDetailSectionTitle("OBD & commands")
        ProfileSpecGrid(
            ProfileSpec("Protocol", protocolShort),
            ProfileSpec("ECU header", headerLine ?: "Auto (7E0 / standard)"),
            ProfileSpec("Command library", if (oemCmdCount > 0) "$generalCmdCount standard + $oemCmdCount OEM" else "$generalCmdCount standard (Torque J1979)")
        )

        vehicle.customInitCommands?.lines()?.firstOrNull { it.isNotBlank() }?.let { firstInit ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Init: ${firstInit.trim()}${if ((vehicle.customInitCommands?.lines()?.count { it.isNotBlank() } ?: 0) > 1) "…" else ""}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.Monospace
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        ProfileDetailSectionTitle("Performance model")
        ProfileSpecGrid(
            ProfileSpec("Weight", "${vehicle.curbWeightKg.toInt()} kg"),
            ProfileSpec("Drag Cd", vehicle.dragCoefficient.toString()),
            ProfileSpec("VE", "${vehicle.volumetricEfficiencyPct.toInt()}%")
        )

        vehicle.notes?.takeIf { it.isNotBlank() }?.let { notes ->
            Spacer(modifier = Modifier.height(16.dp))
            ProfileDetailSectionTitle("Notes")
            Text(
                text = notes,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        vehicle.vin?.takeIf { it.isNotBlank() }?.let { vin ->
            Spacer(modifier = Modifier.height(12.dp))
            ProfileSpecRow(label = "VIN", value = vin)
        }
    }
}

private data class ProfileSpec(val label: String, val value: String)

@Composable
private fun ProfileDetailSectionTitle(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            letterSpacing = 0.8.sp
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun ProfileSpecGrid(vararg specs: ProfileSpec) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        specs.forEach { spec ->
            ProfileSpecRow(label = spec.label, value = spec.value)
        }
    }
}

@Composable
private fun ProfileSpecRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(110.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun AiCarConfigFormDialog(
    repository: PishkenerRepository,
    initialVehicle: VehicleEntity? = null,
    onDismiss: () -> Unit,
    onCarProfileSaved: (VehicleEntity) -> Unit = {},
    onProfileGenerated: (VehicleProfileGenerationResult) -> Unit
) {
    val scope = rememberCoroutineScope()
    val activeProvider by repository.preferences.aiProvider.collectAsState()
    val savedGeminiKey by repository.preferences.geminiApiKey.collectAsState()
    val savedOpenAiKey by repository.preferences.openAiApiKey.collectAsState()
    val savedAnthropicKey by repository.preferences.anthropicApiKey.collectAsState()
    val savedApiKey = when (activeProvider) {
        AiProvider.GEMINI -> savedGeminiKey
        AiProvider.OPENAI -> savedOpenAiKey
        AiProvider.ANTHROPIC -> savedAnthropicKey
    }

    var make by remember(initialVehicle) { mutableStateOf(initialVehicle?.make ?: "") }
    var model by remember(initialVehicle) { mutableStateOf(initialVehicle?.model ?: "") }
    var yearStr by remember(initialVehicle) { mutableStateOf(initialVehicle?.year?.toString() ?: "2018") }
    var trim by remember(initialVehicle) { mutableStateOf(initialVehicle?.trim ?: "") }
    var engine by remember(initialVehicle) { mutableStateOf(initialVehicle?.engineCode ?: "") }
    var displacementStr by remember(initialVehicle) { mutableStateOf(initialVehicle?.engineDisplacementLiters?.toString() ?: "2.0") }
    var fuelType by remember(initialVehicle) { mutableStateOf(initialVehicle?.fuelType ?: "GASOLINE") }
    var extraNotes by remember(initialVehicle) { mutableStateOf("") }

    var showApiKeyField by remember { mutableStateOf(false) }
    var apiKeyDraft by remember(activeProvider, savedApiKey) { mutableStateOf(savedApiKey) }
    var isGenerating by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    PishkenerDialog(
        onDismissRequest = { if (!isGenerating) onDismiss() },
        dismissible = !isGenerating,
        icon = if (initialVehicle != null) Icons.Default.Edit else Icons.Default.Add,
        title = if (initialVehicle != null) "Edit vehicle" else "New vehicle",
        subtitle = "Torque-style OBD by default · AI optional for OEM commands",
        maxHeightFraction = 0.92f,
        footer = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val parsedYear = yearStr.toIntOrNull() ?: 2015
                        val parsedDisp = displacementStr.toDoubleOrNull() ?: 2.0
                        if (make.isBlank() || model.isBlank()) {
                            errorMessage = "Make and model are required."
                            return@Button
                        }
                        errorMessage = null
                        scope.launch {
                            val res = repository.saveCarProfile(
                                make = make.trim(),
                                model = model.trim(),
                                year = parsedYear,
                                trim = trim.trim().ifBlank { "Base" },
                                engine = engine.trim().ifBlank { "Standard Engine" },
                                displacementLiters = parsedDisp,
                                fuelType = fuelType.trim().ifBlank { "GASOLINE" },
                                notes = extraNotes.trim(),
                                existingVehicleId = initialVehicle?.id
                            )
                            if (res.isSuccess) {
                                onCarProfileSaved(res.getOrThrow())
                            } else {
                                errorMessage = res.exceptionOrNull()?.message
                            }
                        }
                    },
                    enabled = !isGenerating && make.isNotBlank() && model.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = CleanGreenDark)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save profile (standard OBD)")
                }
                OutlinedButton(
                    onClick = {
                        val parsedYear = yearStr.toIntOrNull() ?: 2015
                        if (make.isBlank() || model.isBlank()) {
                            errorMessage = "Make and model are required."
                            return@OutlinedButton
                        }
                        val keyToUse = apiKeyDraft.trim().ifBlank { savedApiKey.trim() }
                        if (keyToUse.isBlank()) {
                            showApiKeyField = true
                            errorMessage = "Add ${activeProvider.displayName} API key for deep OEM / module diagnostic search."
                            return@OutlinedButton
                        }
                        if (apiKeyDraft.isNotBlank() && apiKeyDraft != savedApiKey) {
                            repository.saveApiKeyForProvider(activeProvider, apiKeyDraft.trim())
                        }
                        isGenerating = true
                        errorMessage = null
                        scope.launch {
                            val res = repository.generateCarProfileWithAi(
                                make = make.trim(),
                                model = model.trim(),
                                year = parsedYear,
                                trim = trim.trim(),
                                engine = engine.trim(),
                                notes = extraNotes.trim(),
                                targetVehicleId = initialVehicle?.id
                            )
                            isGenerating = false
                            if (res.isSuccess) {
                                onProfileGenerated(res.getOrThrow())
                            } else {
                                errorMessage = res.exceptionOrNull()?.message ?: "AI profile generation failed"
                            }
                        }
                    },
                    enabled = !isGenerating && make.isNotBlank() && model.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Deep OEM & module search (AI)")
                }
                TextButton(onClick = onDismiss, enabled = !isGenerating, modifier = Modifier.align(Alignment.End)) {
                    Text("Cancel")
                }
            }
        }
    ) {
        ProfileDetailSectionTitle("Identity")
        OutlinedTextField(
            value = make,
            onValueChange = { make = it },
            label = { Text("Make") },
            placeholder = { Text("Toyota, Ford, BMW…") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("Model") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = yearStr,
                onValueChange = { yearStr = it },
                label = { Text("Year") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            OutlinedTextField(
                value = trim,
                onValueChange = { trim = it },
                label = { Text("Trim") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        ProfileDetailSectionTitle("Powertrain")
        OutlinedTextField(
            value = engine,
            onValueChange = { engine = it },
            label = { Text("Engine") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = displacementStr,
                onValueChange = { displacementStr = it },
                label = { Text("Displacement (L)") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            OutlinedTextField(
                value = fuelType,
                onValueChange = { fuelType = it },
                label = { Text("Fuel") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        ProfileDetailSectionTitle("Notes")
        OutlinedTextField(
            value = extraNotes,
            onValueChange = { extraNotes = it },
            label = { Text("Market, turbo, transmission…") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2
        )

        if (showApiKeyField) {
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = apiKeyDraft,
                onValueChange = { apiKeyDraft = it },
                label = { Text("${activeProvider.displayName} API key") },
                placeholder = { Text(activeProvider.keyPlaceholder) },
                leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }

        errorMessage?.let { err ->
            Spacer(modifier = Modifier.height(10.dp))
            Text(text = err, style = MaterialTheme.typography.bodySmall, color = ErrorRedDark)
        }

        if (isGenerating) {
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Deep web search (1–3 min) for ${yearStr} ${make} ${model}…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
