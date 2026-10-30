package com.pishkener.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.pishkener.app.ui.theme.AutomotiveBlueDark

@Composable
fun SensorWaveformStrip(
    samples: List<Float>,
    min: Float,
    max: Float,
    modifier: Modifier = Modifier,
    lineColor: Color = AutomotiveBlueDark
) {
    Canvas(modifier = modifier.fillMaxWidth().height(48.dp)) {
        if (samples.size < 2) return@Canvas

        val w = size.width
        val h = size.height
        val stepX = w / (samples.size - 1)
        val range = if (max > min) max - min else 1f

        val path = Path()
        samples.forEachIndexed { i, sample ->
            val normY = 1f - ((sample - min) / range).coerceIn(0f, 1f)
            val x = i * stepX
            val y = normY * (h - 8.dp.toPx()) + 4.dp.toPx()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}
