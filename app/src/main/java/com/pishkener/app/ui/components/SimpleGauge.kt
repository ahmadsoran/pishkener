package com.pishkener.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.ui.theme.AutomotiveBlueDark
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark
import kotlin.math.abs

@Composable
fun SimpleGauge(
    label: String,
    value: Float,
    unit: String,
    min: Float,
    max: Float,
    modifier: Modifier = Modifier,
    warningThreshold: Float? = null,
    dangerThreshold: Float? = null
) {
    val animatedValue by animateFloatAsState(
        targetValue = value.coerceIn(min, max),
        animationSpec = tween(durationMillis = 200),
        label = "GaugeValue"
    )

    // Detect bipolar gauges (e.g. Fuel Trim -25% to +25%) where 0 is center-neutral
    val isBipolar = min < 0f && max > 0f

    val (activeStartAngle, sweepAngle) = if (isBipolar) {
        val centerAngle = 270f // Top dead center: 150° + 120° = 270°
        when {
            animatedValue > 0.05f -> {
                val sweep = (animatedValue / max).coerceIn(0f, 1f) * 120f
                Pair(centerAngle, sweep)
            }
            animatedValue < -0.05f -> {
                val sweep = (abs(animatedValue) / abs(min)).coerceIn(0f, 1f) * 120f
                Pair(centerAngle - sweep, sweep)
            }
            else -> Pair(centerAngle, 0f)
        }
    } else {
        val progressFraction = if (max > min) ((animatedValue - min) / (max - min)).coerceIn(0f, 1f) else 0f
        Pair(150f, progressFraction * 240f)
    }

    val evaluatedValue = if (isBipolar) abs(animatedValue) else animatedValue
    val arcColor = when {
        dangerThreshold != null && evaluatedValue >= dangerThreshold -> ErrorRedDark
        warningThreshold != null && evaluatedValue >= warningThreshold -> WarningAmberDark
        else -> MaterialTheme.colorScheme.primary
    }

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val centerTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)

    Box(
        modifier = modifier.size(150.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 8.dp.toPx()
            val diameter = size.minDimension - strokeWidth * 2
            val arcSize = Size(diameter, diameter)
            val topLeft = Offset(strokeWidth, strokeWidth)

            // Background Track: 240° arc starting from 150°
            drawArc(
                color = trackColor,
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            // Center 0% tick for bipolar gauges
            if (isBipolar) {
                drawArc(
                    color = centerTickColor,
                    startAngle = 269f,
                    sweepAngle = 2f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth + 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Active Value Sweep Arc
            if (sweepAngle > 0f) {
                drawArc(
                    color = arcColor,
                    startAngle = activeStartAngle,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
        }

        // Center Readout
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (isBipolar && animatedValue != 0f) String.format("%+.1f", animatedValue) else if (animatedValue.toInt().toFloat() == animatedValue) animatedValue.toInt().toString() else String.format("%.1f", animatedValue),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = unit,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
