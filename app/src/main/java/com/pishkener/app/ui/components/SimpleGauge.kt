package com.pishkener.app.ui.components

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    dangerThreshold: Float? = null,
    isLive: Boolean = true
) {
    val effectiveTarget = if (isLive) value.coerceIn(min, max) else min
    val animatedValue by animateFloatAsState(
        targetValue = effectiveTarget,
        animationSpec = tween(durationMillis = 220),
        label = "GaugeValue"
    )

    // Center-zero bipolar only (e.g. fuel trim -25..+25). Signed ranges like ECT -40..140 use linear arc.
    val span = max - min
    val isCenterZeroBipolar = min < 0f && max > 0f && span > 0f && kotlin.math.abs(min + max) < 0.01f * span

    val (activeStartAngle, sweepAngle) = if (!isLive) {
        Pair(150f, 0f)
    } else if (isCenterZeroBipolar) {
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

    val evaluatedValue = if (isCenterZeroBipolar) abs(animatedValue) else animatedValue
    val targetArcColor = when {
        !isLive -> MaterialTheme.colorScheme.outline
        dangerThreshold != null && evaluatedValue >= dangerThreshold -> ErrorRedDark
        warningThreshold != null && evaluatedValue >= warningThreshold -> WarningAmberDark
        else -> MaterialTheme.colorScheme.primary
    }
    val arcColor by animateColorAsState(
        targetValue = targetArcColor,
        animationSpec = tween(250),
        label = "GaugeArcColor"
    )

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
            if (isCenterZeroBipolar) {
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
                text = if (!isLive) {
                    "--"
                } else if (isCenterZeroBipolar && animatedValue != 0f) {
                    String.format("%+.1f", animatedValue)
                } else if (animatedValue.toInt().toFloat() == animatedValue) {
                    animatedValue.toInt().toString()
                } else {
                    String.format("%.1f", animatedValue)
                },
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = if (isLive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
            Text(
                text = if (isLive) unit else "$unit • OFFLINE",
                style = MaterialTheme.typography.bodySmall,
                fontSize = if (isLive) 12.sp else 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
