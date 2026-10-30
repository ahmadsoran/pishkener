package com.pishkener.app.ui.screens.hud

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.mitsubishi.MitsubishiGalantEngine
import com.pishkener.app.domain.pid.StandardPids
import com.pishkener.app.ui.theme.AutomotiveBlueDark
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.WarningAmberDark

@Composable
fun HudScreen(
    repository: PishkenerRepository,
    onClose: () -> Unit
) {
    val sensors by repository.liveSensors.collectAsState()
    val speed = sensors[StandardPids.SPEED.pid]?.value?.toInt() ?: 0
    val rpm = sensors[StandardPids.RPM.pid]?.value?.toInt() ?: 0
    val coolant = sensors[StandardPids.COOLANT_TEMP.pid]?.value?.toInt() ?: 0
    val knock = sensors[MitsubishiGalantEngine.MUT_KNOCK_SUM.pid]?.value?.toInt() ?: 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .graphicsLayer {
                // Horizontal mirror reflection for windshield reflection!
                scaleX = -1f
            }
            .padding(24.dp)
    ) {
        IconButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.TopEnd)
        ) {
            Icon(Icons.Default.Close, contentDescription = "Exit HUD", tint = Color.Gray)
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Speed HUD Giant Display
            Text(
                text = "$speed",
                fontSize = 130.sp,
                fontWeight = FontWeight.Black,
                color = AutomotiveBlueDark
            )
            Text(
                text = "KM/H",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Spacer(modifier = Modifier.height(36.dp))

            // Sub-metrics
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                HudMetric("RPM", "$rpm", Color.White)
                HudMetric("COOLANT", "$coolant°C", if (coolant > 105) WarningAmberDark else CleanGreenDark)
                HudMetric("KNOCK", "$knock", if (knock > 2) WarningAmberDark else Color.White)
            }
        }
    }
}

@Composable
fun HudMetric(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
        Text(text = value, fontSize = 28.sp, fontWeight = FontWeight.Black, color = color)
    }
}
