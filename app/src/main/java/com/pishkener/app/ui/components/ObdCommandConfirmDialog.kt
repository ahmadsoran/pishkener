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
import com.pishkener.app.translation.LtrContent
import com.pishkener.app.translation.tr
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
    confirmLabel: String = tr("obd_confirm.send_to_ecu"),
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
        title = tr("obd_confirm.title"),
        subtitle = vehicleName?.let { tr("obd_confirm.subtitle_vehicle", "vehicle" to it) } ?: tr("obd_confirm.subtitle_default"),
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
                    Text(tr("common.cancel"))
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
        LtrContent {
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
                        text = tr("obd_confirm.unverified_ai"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = ErrorRedDark
                    )
                    researchSource?.takeIf { it.isNotBlank() }?.let { source ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = tr("common.source", "source" to source),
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
                    ?: tr("obd_confirm.default_warning"),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (!enabled) {
            Spacer(modifier = Modifier.height(10.dp))
            ConnectionRequiredNotice(
                message = tr("obd_confirm.disabled_notice")
            )
        }
    }
}

/** Delegates to the single shared safety classifier in [com.pishkener.app.domain.ai.AgenticTools]. */
fun isReadOnlyObdCommand(raw: String): Boolean =
    com.pishkener.app.domain.ai.AgenticTools.isReadOnlyObdCommand(raw)
