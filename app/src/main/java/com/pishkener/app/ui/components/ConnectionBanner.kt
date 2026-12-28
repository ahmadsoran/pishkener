package com.pishkener.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pishkener.app.core.model.ObdConnectionHealth
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.theme.LocalPishkenerColors
import com.pishkener.app.ui.theme.TabularNumberStyle
import java.util.Locale

@Composable
fun ConnectionBanner(
    connectionState: ObdConnectionState,
    connectionHealth: ObdConnectionHealth? = null,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onCancelClick: () -> Unit = onDisconnectClick,
    onInspectorClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val sem = LocalPishkenerColors.current
    val isConnecting = connectionState is ObdConnectionState.Connecting

    val (label, dotColor) = when (connectionState) {
        is ObdConnectionState.Connected -> {
            if (connectionState.isEcuResponding) {
                val batt = connectionHealth?.batteryVoltage?.takeIf { !it.contains("--") && !it.contains("Unknown") }
                val qps = connectionHealth?.queriesPerSecond ?: 0f
                val parts = buildList {
                    add(connectionState.adapterName)
                    if (batt != null) add(batt)
                    if (qps > 0f) add(String.format(Locale.US, "%.0f q/s", qps))
                }
                parts.joinToString(" · ") to sem.live
            } else {
                tr("connection_banner.ignition_required", "adapter" to connectionState.adapterName) to sem.caution
            }
        }
        is ObdConnectionState.Connecting -> connectionState.step to sem.caution
        is ObdConnectionState.Error -> connectionState.message to sem.fault
        ObdConnectionState.Disconnected -> tr("connection_banner.offline_tap_connect") to MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    }

    val animatedDot by animateColorAsState(dotColor, tween(200), label = "connDot")

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onInspectorClick() },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            0.75.dp,
            when (connectionState) {
                is ObdConnectionState.Error -> sem.fault.copy(alpha = 0.45f)
                is ObdConnectionState.Connected -> if (connectionState.isEcuResponding) sem.live.copy(alpha = 0.35f) else sem.caution.copy(alpha = 0.4f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 1.8.dp,
                        color = sem.caution
                    )
                } else {
                    StatusDot(color = animatedDot, sizeDp = 8)
                }
                Spacer(modifier = Modifier.width(9.dp))
                Text(
                    text = label,
                    style = TabularNumberStyle.copy(
                        fontSize = MaterialTheme.typography.bodySmall.fontSize,
                        fontWeight = FontWeight.Medium
                    ),
                    color = if (connectionState is ObdConnectionState.Error) sem.fault else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            when (connectionState) {
                is ObdConnectionState.Connected -> TextButton(onClick = onDisconnectClick) {
                    Text(tr("common.disconnect"), style = MaterialTheme.typography.labelMedium, color = sem.fault)
                }
                is ObdConnectionState.Connecting -> TextButton(onClick = onCancelClick) {
                    Icon(Icons.Rounded.Close, contentDescription = tr("common.cancel"), modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(tr("common.cancel"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> TextButton(onClick = onConnectClick) {
                    Text(
                        tr(if (connectionState is ObdConnectionState.Error) "common.retry" else "common.connect"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
