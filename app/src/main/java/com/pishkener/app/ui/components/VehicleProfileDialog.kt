package com.pishkener.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pishkener.app.core.database.entity.VehicleEntity
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.ai.AiProvider
import com.pishkener.app.domain.ai.VehicleProfileGenerationResult
import com.pishkener.app.domain.obd.K03RatSupportResult
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark
import kotlinx.coroutines.launch

/**
 * Forced startup Car Profile Setup screen shown before the user enters the app.
 * Saves the user's real car profile details into SQLite (`vehicles` table) and uses
 * the universal K03Rat/OBD-2-Kotlin-Library commands (`vehicle_commands` where `isGeneral = true`)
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
 * Manually checks whether the default K03Rat/OBD-2-Kotlin-Library commands support the user's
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
    var checkResult by remember { mutableStateOf<K03RatSupportResult?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var showInlineApiKeyInput by remember { mutableStateOf(false) }
    var apiKeyDraft by remember(activeProvider, savedApiKey) { mutableStateOf(savedApiKey) }
    var isSearchingAiOnline by remember { mutableStateOf(false) }
    var aiSuccessResult by remember { mutableStateOf<VehicleProfileGenerationResult?>(null) }

    LaunchedEffect(activeVehicle?.id) {
        isChecking = true
        errorMessage = null
        val res = repository.checkK03RatLibrarySupportForCar(activeVehicle?.id)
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
            shape = RoundedCornerShape(18.dp),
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
                            Icons.Default.FactCheck,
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
                            text = "Checking K03Rat/OBD-2-Kotlin-Library command compatibility...",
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
                                            val refreshed = repository.checkK03RatLibrarySupportForCar(v.id)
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
                                text = "Added ${gen.supportedLivePidsCount} Live PIDs, ${gen.supportedResetsCount} ECU Resets, and ${gen.supportedActuatorsCount} Actuator Tests to SQLite.",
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
                                val res = repository.checkK03RatLibrarySupportForCar(activeVehicle?.id)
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

    var showCreateOrAiForm by remember { mutableStateOf(initialShowCreateForm) }
    var prefillVehicle by remember { mutableStateOf<VehicleEntity?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    val commandCounts = remember { mutableStateMapOf<Long, Pair<Int, Int>>() }
    LaunchedEffect(vehicles) {
        vehicles.forEach { v ->
            commandCounts[v.id] = repository.getCommandCountsForVehicle(v.id)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {
                // Top Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.DirectionsCar,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Car Profiles",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Saved vehicle details & ECU configurations",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Action Buttons: Add Car Profile or Get Commands with AI
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            prefillVehicle = null
                            showCreateOrAiForm = true
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = CleanGreenDark, contentColor = Color.White)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Add Car Profile", fontSize = 11.sp, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            prefillVehicle = activeVehicle
                            showCreateOrAiForm = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("AI Commands", fontSize = 11.sp, maxLines = 1)
                    }
                }

                statusMessage?.let { msg ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isError) ErrorRedDark else CleanGreenDark
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "SAVED CAR PROFILES (${vehicles.size}):",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (vehicles.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.DirectionsCar,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "No car profiles saved yet",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(vehicles, key = { it.id }) { vehicle ->
                            val counts = commandCounts[vehicle.id]
                            VehicleCardItem(
                                vehicle = vehicle,
                                isActive = activeVehicle?.id == vehicle.id,
                                generalCmdCount = counts?.first ?: 36,
                                oemCmdCount = counts?.second ?: 0,
                                onSelect = {
                                    scope.launch {
                                        val res = repository.selectActiveVehicle(vehicle.id)
                                        if (res.isSuccess) {
                                            statusMessage = "Activated ${vehicle.year} ${vehicle.make} ${vehicle.model} ${vehicle.trim}."
                                            isError = false
                                        }
                                    }
                                },
                                onDelete = {
                                    scope.launch {
                                        val res = repository.deleteVehicleProfile(vehicle.id)
                                        if (res.isFailure) {
                                            statusMessage = res.exceptionOrNull()?.message
                                            isError = true
                                        } else {
                                            statusMessage = "Car profile deleted."
                                            isError = false
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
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
                statusMessage = "Saved ${vehicle.year} ${vehicle.make} ${vehicle.model} ${vehicle.trim} profile!"
                isError = false
            },
            onProfileGenerated = { res ->
                showCreateOrAiForm = false
                scope.launch {
                    commandCounts[res.vehicle.id] = repository.getCommandCountsForVehicle(res.vehicle.id)
                }
                statusMessage = "AI saved OEM commands for ${res.vehicle.year} ${res.vehicle.make} ${res.vehicle.model}! (${res.supportedLivePidsCount} PIDs, ${res.supportedResetsCount} Resets, ${res.supportedActuatorsCount} Actuators)"
                isError = false
            }
        )
    }
}

@Composable
fun VehicleCardItem(
    vehicle: VehicleEntity,
    isActive: Boolean,
    generalCmdCount: Int = 36,
    oemCmdCount: Int = 0,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(12.dp)
            ),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${vehicle.year} ${vehicle.make} ${vehicle.model} ${vehicle.trim}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${vehicle.engineCode} • ${vehicle.engineDisplacementLiters}L • ${vehicle.fuelType}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (isActive) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(CleanGreenDark)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "ACTIVE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Protocol and Command Count Chips
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    val shortProto = (vehicle.preferredProtocol ?: "Standard OBD")
                        .substringBefore("(")
                        .trim()
                    AssistChip(
                        onClick = {},
                        label = { Text(shortProto, fontSize = 11.sp, maxLines = 1) },
                        colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    )
                }
                item {
                    AssistChip(
                        onClick = {},
                        label = {
                            Text(
                                text = if (oemCmdCount > 0) "$generalCmdCount Std + $oemCmdCount OEM Cmds" else "$generalCmdCount Std OBD-II Cmds",
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    )
                }
            }

            vehicle.notes?.let { note ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Delete",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                if (!isActive) {
                    Button(
                        onClick = onSelect,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("Select Car", fontSize = 12.sp)
                    }
                } else {
                    OutlinedButton(onClick = {}, enabled = false) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Active", fontSize = 12.sp)
                    }
                }
            }
        }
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

    Dialog(onDismissRequest = { if (!isGenerating) onDismiss() }) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (initialVehicle != null) "Update Car Profile & AI Commands" else "Car Profile Details",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Save your car profile to use the built-in OBD-2 Kotlin Library commands by default, or use Gemini AI to search online for OEM-specific commands for this car.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = make,
                    onValueChange = { make = it },
                    label = { Text("Brand / Make * (e.g. Toyota, Honda, Ford)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model * (e.g. Camry, Civic, Mustang)") },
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
                        label = { Text("Year * (e.g. 2018)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = trim,
                        onValueChange = { trim = it },
                        label = { Text("Trim (e.g. SE, GT)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = engine,
                    onValueChange = { engine = it },
                    label = { Text("Engine Code / Spec (e.g. 2.5L 4-Cyl A25A)") },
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
                        label = { Text("Fuel Type") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = extraNotes,
                    onValueChange = { extraNotes = it },
                    label = { Text("Additional notes (USDM, JDM, Turbo, etc.)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                if (showApiKeyField) {
                    Spacer(modifier = Modifier.height(8.dp))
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

                errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "⚠️ $err",
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorRedDark
                    )
                }

                if (isGenerating) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Searching online for ${yearStr} ${make} ${model} commands via ${activeProvider.displayName}...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val parsedYear = yearStr.toIntOrNull() ?: 2015
                            val parsedDisp = displacementStr.toDoubleOrNull() ?: 2.0
                            if (make.isBlank() || model.isBlank()) {
                                errorMessage = "Brand/Make and Model are required."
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
                        colors = ButtonDefaults.buttonColors(containerColor = CleanGreenDark, contentColor = Color.White)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Car Profile (Default OBD-2 Library)", fontSize = 12.sp)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onDismiss, enabled = !isGenerating) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                val parsedYear = yearStr.toIntOrNull() ?: 2015
                                if (make.isBlank() || model.isBlank()) {
                                    errorMessage = "Brand/Make and Model are required."
                                    return@Button
                                }
                                val keyToUse = apiKeyDraft.trim().ifBlank { savedApiKey.trim() }
                                if (keyToUse.isBlank()) {
                                    showApiKeyField = true
                                    errorMessage = "Enter your ${activeProvider.displayName} API Key above to search online with AI, or tap 'Save Car Profile' to use default library commands."
                                    return@Button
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
                                        errorMessage = res.exceptionOrNull()?.message ?: "Failed to generate car profile"
                                    }
                                }
                            },
                            enabled = !isGenerating && make.isNotBlank() && model.isNotBlank()
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Find Commands Online (AI)", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
