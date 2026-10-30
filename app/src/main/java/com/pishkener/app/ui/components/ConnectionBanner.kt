package com.pishkener.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark

import androidx.compose.foundation.clickable
import com.pishkener.app.core.model.ObdConnectionHealth

@Composable
fun ConnectionBanner(
    connectionState: ObdConnectionState,
    connectionHealth: ObdConnectionHealth? = null,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onInspectorClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val (statusText, statusColor) = when (connectionState) {
        is ObdConnectionState.Connected -> {
            val batt = connectionHealth?.batteryVoltage?.takeIf { it != "--.-V" && !it.contains("Unknown") }?.let { " • $it" } ?: ""
            val fps = if ((connectionHealth?.queriesPerSecond ?: 0f) > 0f) " • ${String.format("%.0f", connectionHealth?.queriesPerSecond)} q/s" else ""
            Pair(
                "${connectionState.adapterName}$batt$fps",
                CleanGreenDark
            )
        }
        is ObdConnectionState.Connecting -> Pair(
            connectionState.step,
            WarningAmberDark
        )
        is ObdConnectionState.Error -> Pair(
            connectionState.message,
            ErrorRedDark
        )
        ObdConnectionState.Disconnected -> Pair(
            "Disconnected • Vehicle bus offline (Tap to test)",
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onInspectorClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(statusColor)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))

        if (connectionState is ObdConnectionState.Connected) {
            FilledTonalButton(
                onClick = onDisconnectClick,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.error
                )
            ) {
                Icon(Icons.Default.PowerSettingsNew, contentDescription = "Disconnect", modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Stop", style = MaterialTheme.typography.labelSmall)
            }
        } else {
            FilledTonalButton(
                onClick = onConnectClick,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(Icons.Default.Cable, contentDescription = "Connect", modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Connect", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
