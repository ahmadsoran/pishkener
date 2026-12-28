package com.pishkener.app.ui.screens.tuning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.database.entity.EcuTuningProfileEntity
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.translation.LtrContent
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.components.ConnectionRequiredNotice
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.ObdCommandConfirmDialog
import com.pishkener.app.ui.components.StatusPill
import com.pishkener.app.ui.theme.LocalPishkenerColors
import kotlinx.coroutines.launch

@Composable
fun TuningScreen(repository: PishkenerRepository) {
    val scope = rememberCoroutineScope()
    val sem = LocalPishkenerColors.current
    val activeVehicle by repository.activeVehicle.collectAsState()
    val connState by repository.connectionState.collectAsState()
    val suitability by repository.tuningSuitability.collectAsState()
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
            commandHex = tr("tuning.multi_step", "type" to profile.profileType),
            vehicleName = activeVehicle?.let { "${it.year} ${it.make} ${it.model}" },
            description = profile.description + (profile.expectedEffect?.let { tr("tuning.expected_effect", "effect" to it) } ?: ""),
            safetyWarning = profile.safetyWarning,
            researchSource = profile.researchSource,
            isAiUnverified = profile.isAiUnverified,
            confirmLabel = tr("tuning.apply_to_ecu"),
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

    val searchFailedMsg = tr("tuning.search_failed")
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!isConnected) {
            item {
                ConnectionRequiredNotice(message = tr("tuning.connect_notice"))
            }
        }

        item {
            DiagnosticCard(padding = 14.dp) {
                Text(tr("tuning.card_title"), style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    tr("tuning.card_subtitle"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = goalsText,
                    onValueChange = { goalsText = it },
                    label = { Text(tr("tuning.goals_label")) },
                    placeholder = { Text(tr("tuning.goals_placeholder")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        isSearching = true
                        searchError = null
                        scope.launch {
                            val res = repository.searchTuningProfilesWithAi(goalsText)
                            isSearching = false
                            if (res.isFailure) searchError = res.exceptionOrNull()?.message ?: searchFailedMsg
                        }
                    },
                    enabled = !isSearching,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    if (isSearching) CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    else Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr(if (isSearching) "tuning.searching" else "tuning.search_profiles"))
                }
                searchError?.let {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(it, style = MaterialTheme.typography.labelSmall, color = sem.fault)
                }
            }
        }

        suitability?.let { s ->
            item {
                DiagnosticCard(padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(
                            text = tr(if (s.recommended) "tuning.suitable_score" else "tuning.caution_score", "score" to s.score),
                            color = if (s.recommended) sem.live else sem.caution
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(s.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    if (s.reasons.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            s.reasons.joinToString("\n") { "• $it" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        executeLog?.let { log ->
            item {
                DiagnosticCard(containerColor = sem.codeBackground, padding = 12.dp) {
                    LtrContent {
                        Text(log, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = sem.codeText)
                    }
                }
            }
        }

        items(profiles, key = { it.id }) { profile ->
            DiagnosticCard(padding = 12.dp) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(profile.name, style = MaterialTheme.typography.titleSmall)
                            if (profile.isAiUnverified) StatusPill(text = tr("common.unverified"), color = sem.caution)
                        }
                        Text(profile.profileType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    OutlinedButton(
                        onClick = { pendingProfile = profile },
                        enabled = isConnected && !isExecuting,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(tr("tuning.apply"), style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(profile.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
