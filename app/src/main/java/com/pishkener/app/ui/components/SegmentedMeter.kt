package com.pishkener.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark

@Composable
fun SegmentedMeter(
    label: String,
    value: Float,
    unit: String,
    min: Float,
    max: Float,
    segments: Int = 12,
    modifier: Modifier = Modifier
) {
    val progress = if (max > min) ((value - min) / (max - min)).coerceIn(0f, 1f) else 0f
    val activeCount = (progress * segments).toInt()
    val inactiveColor = MaterialTheme.colorScheme.surfaceVariant

    Column(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${String.format("%.1f", value)} $unit",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(14.dp)) {
            val totalWidth = size.width
            val spacing = 4.dp.toPx()
            val segmentWidth = (totalWidth - (spacing * (segments - 1))) / segments
            val segmentHeight = size.height

            for (i in 0 until segments) {
                val isActive = i < activeCount
                val segmentColor = if (isActive) {
                    when {
                        i >= segments * 0.85 -> ErrorRedDark
                        i >= segments * 0.65 -> WarningAmberDark
                        else -> CleanGreenDark
                    }
                } else {
                    inactiveColor
                }

                drawRoundRect(
                    color = segmentColor,
                    topLeft = Offset(i * (segmentWidth + spacing), 0f),
                    size = Size(segmentWidth, segmentHeight),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }
        }
    }
}
