package com.pishkener.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.ui.theme.LocalPishkenerColors
import com.pishkener.app.ui.theme.TabularNumberStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Precision radial automotive instrument gauge with subtle tick marks, spring-damped arc,
 * semantic warning/redline segments, and tabular numerals so values never jitter.
 */
@Composable
fun SimpleGauge(
    label: String,
    value: Float,
    unit: String,
    min: Float,
    max: Float,
    modifier: Modifier = Modifier,
    size: Dp = 156.dp,
    warningThreshold: Float? = null,
    dangerThreshold: Float? = null,
    isLive: Boolean = true
) {
    val sem = LocalPishkenerColors.current
    val effectiveTarget = if (isLive) value.coerceIn(min, max) else min
    val animatedValue by animateFloatAsState(
        targetValue = effectiveTarget,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "GaugeValue"
    )

    val span = max - min
    val isCenterZeroBipolar = min < 0f && max > 0f && span > 0f && abs(min + max) < 0.01f * span

    val (activeStartAngle, sweepAngle) = if (!isLive) {
        135f to 0f
    } else if (isCenterZeroBipolar) {
        val center = 270f
        when {
            animatedValue > 0.05f -> center to (animatedValue / max).coerceIn(0f, 1f) * 135f
            animatedValue < -0.05f -> {
                val s = (abs(animatedValue) / abs(min)).coerceIn(0f, 1f) * 135f
                (center - s) to s
            }
            else -> center to 0f
        }
    } else {
        val frac = if (span > 0f) ((animatedValue - min) / span).coerceIn(0f, 1f) else 0f
        135f to frac * 270f
    }

    val evalVal = if (isCenterZeroBipolar) abs(animatedValue) else animatedValue
    val targetArcColor = when {
        !isLive -> MaterialTheme.colorScheme.outline
        dangerThreshold != null && evalVal >= dangerThreshold -> sem.fault
        warningThreshold != null && evalVal >= warningThreshold -> sem.caution
        else -> MaterialTheme.colorScheme.primary
    }
    val arcColor by animateColorAsState(targetArcColor, tween(180), label = "GaugeArcColor")
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    val majorTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val redlineColor = sem.fault.copy(alpha = 0.35f)

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize().padding(2.dp)) {
            val strokePx = 7.dp.toPx()
            val inset = strokePx / 2f + 8.dp.toPx()
            val diameter = (this.size.minDimension - inset * 2f).coerceAtLeast(10f)
            val topLeft = Offset((this.size.width - diameter) / 2f, (this.size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val outerR = this.size.minDimension / 2f - 2.dp.toPx()

            // Subtle calibrated dial ticks along the 270° sweep
            val totalTicks = 24
            for (i in 0..totalTicks) {
                val angleDeg = 135f + (270f / totalTicks) * i
                val rad = angleDeg * (PI / 180.0)
                val isMajor = i % 4 == 0
                val innerR = outerR - if (isMajor) 5.5.dp.toPx() else 3.dp.toPx()
                val start = Offset(cx + cos(rad).toFloat() * innerR, cy + sin(rad).toFloat() * innerR)
                val end = Offset(cx + cos(rad).toFloat() * outerR, cy + sin(rad).toFloat() * outerR)
                drawLine(
                    color = if (isMajor) majorTickColor else tickColor,
                    start = start,
                    end = end,
                    strokeWidth = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Base arc track
            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Redline hint band (for unipolar gauges with dangerThreshold)
            if (!isCenterZeroBipolar && dangerThreshold != null && span > 0f) {
                val frac = ((dangerThreshold - min) / span).coerceIn(0f, 1f)
                val startA = 135f + frac * 270f
                val sw = (1f - frac) * 270f
                if (sw > 2f) {
                    drawArc(
                        color = redlineColor,
                        startAngle = startA,
                        sweepAngle = sw,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                    )
                }
            }

            // Active value sweep arc
            if (sweepAngle > 0.5f) {
                drawArc(
                    color = arcColor,
                    startAngle = activeStartAngle,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }

            // Center 0 tick for bipolar gauges
            if (isCenterZeroBipolar) {
                drawArc(
                    color = majorTickColor,
                    startAngle = 268.5f,
                    sweepAngle = 3f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx + 3.dp.toPx(), cap = StrokeCap.Butt)
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 0.8.sp
            )
            val readout = when {
                !isLive -> "—"
                isCenterZeroBipolar && abs(value) >= 0.05f -> String.format("%+.1f", animatedValue)
                span >= 100f -> "${animatedValue.toInt()}"
                else -> String.format("%.1f", animatedValue)
            }
            Text(
                text = readout,
                style = TabularNumberStyle.copy(
                    fontSize = (size.value * 0.20f).sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.8).sp
                ),
                color = if (isLive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
