package com.pishkener.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark

/**
 * Safety confirmation shown before any command is sent to the vehicle ECU,
 * so an accidental tap can never execute a reset, actuator test or raw write.
 */
@Composable
fun ObdCommandConfirmDialog(
    commandName: String,
    commandHex: String,
    vehicleName: String? = null,
    description: String? = null,
    safetyWarning: String? = null,
    researchSource: String? = null,
    isAiUnverified: Boolean = false,
    confirmLabel: String = "Send to ECU",
    enabled: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Request initial focus on Cancel for hardware/keyboard safety
    val cancelFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { cancelFocusRequester.requestFocus() }
    }

    PishkenerDialog(
        title = "Execute ECU Command?",
        subtitle = vehicleName?.let { "Target Vehicle: $it" } ?: "Direct ECU / OBD-II Bus Transmission",
        icon = Icons.Default.Warning,
        iconTint = ErrorRedDark,
        onDismissRequest = onDismiss,
        modifier = modifier,
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(cancelFocusRequester)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = onConfirm,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRedDark)
                ) {
                    Text(confirmLabel, fontWeight = FontWeight.Bold)
                }
            }
        }
    ) {
        Text(
            text = commandName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                .padding(12.dp)
        ) {
            Text(
                text = commandHex,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (!description.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isAiUnverified) {
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(ErrorRedDark.copy(alpha = 0.12f))
                    .border(1.dp, ErrorRedDark.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(12.dp)
            ) {
                Column {
                    Text(
                        text = "Unverified AI research",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = ErrorRedDark
                    )
                    researchSource?.takeIf { it.isNotBlank() }?.let { source ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Source: $source",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (isAiUnverified) ErrorRedDark.copy(alpha = 0.1f)
                    else WarningAmberDark.copy(alpha = 0.14f)
                )
                .border(
                    1.dp,
                    if (isAiUnverified) ErrorRedDark.copy(alpha = 0.45f)
                    else WarningAmberDark.copy(alpha = 0.45f),
                    RoundedCornerShape(8.dp)
                )
                .padding(12.dp)
        ) {
            Text(
                text = safetyWarning?.takeIf { it.isNotBlank() }
                    ?: "This command is sent directly to the vehicle's ECU and may change its state. Ensure the vehicle is parked with ignition ON and engine OFF before proceeding.",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (!enabled) {
            Spacer(modifier = Modifier.height(10.dp))
            ConnectionRequiredNotice(
                message = "OBD-II adapter is disconnected or busy with a drive test. Execution is disabled."
            )
        }
    }
}

/** True for SAE J1979 read-only requests (modes 01, 02, 03, 07, 09, 0A) and ELM `AT` settings commands. */
fun isReadOnlyObdCommand(raw: String): Boolean {
    val c = raw.trim().uppercase().replace(" ", "")
    if (c.isEmpty()) return true
    if (c.startsWith("AT")) return true
    return c.length >= 2 && c.substring(0, 2) in setOf("01", "02", "03", "07", "09", "0A")
}
