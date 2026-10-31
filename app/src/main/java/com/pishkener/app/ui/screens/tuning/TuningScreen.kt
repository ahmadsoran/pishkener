package com.pishkener.app.ui.screens.tuning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.database.entity.EcuTuningProfileEntity
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.TuningSuitability
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.ui.components.ConnectionRequiredNotice
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.ObdCommandConfirmDialog
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark
import kotlinx.coroutines.launch

@Composable
fun TuningScreen(repository: PishkenerRepository) {
    val scope = rememberCoroutineScope()
    val activeVehicle by repository.activeVehicle.collectAsState()
    val connState by repository.connectionState.collectAsState()
    val suitability by repository.tuningSuitability.collectAsState()
    val vehicleId = activeVehicle?.id ?: 0L
    val profiles by repository.getTuningProfilesForActiveVehicle().collectAsState(initial = emptyList())

    var goalsText by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var pendingProfile by remember { mutableStateOf<EcuTuningProfileEntity?>(null) }
    var isExecuting by remember { mutableStateOf(false) }
    var executeLog by remember { mutableStateOf<String?>(null) }

    val isConnected = connState is ObdConnectionState.Connected

    pendingProfile?.let { profile ->
        ObdCommandConfirmDialog(
            commandName = profile.name,
            commandHex = "Multi-step tuning (${profile.profileType})",
            vehicleName = activeVehicle?.let { "${it.year} ${it.make} ${it.model}" },
            description = profile.description + (profile.expectedEffect?.let { "\n\nExpected: $it" } ?: ""),
            safetyWarning = profile.safetyWarning,
            researchSource = profile.researchSource,
            isAiUnverified = profile.isAiUnverified,
            confirmLabel = "Apply to ECU",
            enabled = isConnected && !isExecuting,
            onConfirm = {
                pendingProfile = null
                scope.launch {
                    isExecuting = true
                    executeLog = null
                    val res = repository.executeTuningProfile(profile)
                    isExecuting = false
                    executeLog = res.getOrNull() ?: res.exceptionOrNull()?.message
                }
            },
            onDismiss = { pendingProfile = null }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = " ECU Tuning",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = activeVehicle?.let { "${it.year} ${it.make} ${it.model} • ${it.engineCode}" }
                    ?: "No vehicle — set Garage profile first",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!isConnected) {
            item {
                ConnectionRequiredNotice(message = "Connect OBD-II to apply a tuning profile. Search works offline.")
            }
        }

        item {
            DiagnosticCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "AI tuning research",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Checks if remapping fits your car (sport / turbo / big engine), then searches multiple tune configs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = goalsText,
                        onValueChange = { goalsText = it },
                        label = { Text("Goals (optional)") },
                        placeholder = { Text("Stage 1, 93 octane, track use…") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            searchError = null
                            isSearching = true
                            scope.launch {
                                val res = repository.searchTuningProfilesWithAi(goalsText.trim())
                                isSearching = false
                                searchError = res.exceptionOrNull()?.message
                            }
                        },
                        enabled = !isSearching && activeVehicle != null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSearching) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.size(8.dp))
                        }
                        Text(if (isSearching) "Searching (1–3 min)…" else "Search tuning configs")
                    }
                    if (suitability != null && !suitability!!.recommended) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                searchError = null
                                isSearching = true
                                scope.launch {
                                    val forced = (goalsText.trim() + " force detailed tuning profile search anyway")
                                        .trim()
                                    val res = repository.searchTuningProfilesWithAi(forced)
                                    isSearching = false
                                    searchError = res.exceptionOrNull()?.message
                                }
                            },
                            enabled = !isSearching && activeVehicle != null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Search configs anyway")
                        }
                    }
                    searchError?.let { err ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(err, color = ErrorRedDark, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        suitability?.let { suit ->
            item { SuitabilityCard(suit) }
        }

        if (isExecuting) {
            item {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text("Sending tuning steps to ECU…", style = MaterialTheme.typography.bodySmall)
            }
        }

        executeLog?.let { log ->
            item {
                DiagnosticCard {
                    Text("Last ECU responses", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        log,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                    )
                }
            }
        }

        item {
            Text(
                "Tuning profiles",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        if (vehicleId == 0L) {
            item {
                Text("Add a car profile in Garage.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (profiles.isEmpty()) {
            item {
                Text(
                    "Run AI search to build a list of configs for this vehicle.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            items(profiles, key = { it.id }) { profile ->
                TuningProfileCard(
                    profile = profile,
                    enabled = isConnected && !isExecuting,
                    onApply = { pendingProfile = profile }
                )
            }
        }
    }
}

@Composable
private fun SuitabilityCard(suit: TuningSuitability) {
    val tint = if (suit.recommended) CleanGreenDark else WarningAmberDark
    DiagnosticCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (suit.recommended) Icons.Default.DirectionsCar else Icons.Default.Warning,
                contentDescription = null,
                tint = tint
            )
            Spacer(modifier = Modifier.size(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (suit.recommended) "Tuning may suit this car" else "Tuning often not ideal for this car",
                    fontWeight = FontWeight.Bold,
                    color = tint
                )
                Text("Suitability score: ${suit.score}/100", style = MaterialTheme.typography.labelSmall)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 140.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(suit.summary, style = MaterialTheme.typography.bodySmall)
            suit.reasons.forEach { reason ->
                Text("• $reason", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

@Composable
private fun TuningProfileCard(
    profile: EcuTuningProfileEntity,
    enabled: Boolean,
    onApply: () -> Unit
) {
    DiagnosticCard {
        Text(profile.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
        Text(
            profile.profileType.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 160.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(profile.description, style = MaterialTheme.typography.bodySmall)
            profile.expectedEffect?.let {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Effect: $it",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            profile.researchSource?.let { src ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Source: $src",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        AssistChip(
            onClick = {},
            enabled = false,
            label = { Text("Unverified AI tune", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
            colors = AssistChipDefaults.assistChipColors(
                disabledContainerColor = ErrorRedDark.copy(alpha = 0.15f),
                disabledLabelColor = ErrorRedDark
            )
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onApply,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRedDark)
        ) {
            Text("Select & apply to ECU")
        }
    }
}
