package com.pishkener.app.ui.screens.hud

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.pid.StandardPids
import com.pishkener.app.ui.theme.AutomotiveBlueDark
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.TabularNumberStyle
import com.pishkener.app.ui.theme.WarningAmberDark
import java.util.Locale

@Composable
fun HudScreen(
    repository: PishkenerRepository,
    onClose: () -> Unit
) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val connState by repository.connectionState.collectAsState()
    val sensors by repository.liveSensors.collectAsState()
    val isLive = connState is ObdConnectionState.Connected && (connState as ObdConnectionState.Connected).isEcuResponding
    var mirrored by remember { mutableStateOf(true) }

    val speed = sensors[StandardPids.SPEED.pid]?.value?.toInt()
    val rpm = sensors[StandardPids.RPM.pid]?.value?.toInt()
    val coolant = sensors[StandardPids.COOLANT_TEMP.pid]?.value?.toInt()
    val load = sensors[StandardPids.ENGINE_LOAD.pid]?.value?.toInt()
    val batt = sensors[StandardPids.BATTERY_VOLTAGE.pid]?.value

    val rpmFrac = ((rpm ?: 0) / 7000f).coerceIn(0f, 1f)
    val shiftColor = when {
        rpmFrac >= 0.85f -> ErrorRedDark
        rpmFrac >= 0.70f -> WarningAmberDark
        else -> AutomotiveBlueDark
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .clickable { mirrored = !mirrored }
            .padding(24.dp)
    ) {
        // Controls stay un-mirrored so they're always easy to tap
        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { mirrored = !mirrored }) {
                Icon(Icons.Rounded.Flip, contentDescription = "Toggle Mirror", tint = Color(0xFF8C95A6))
            }
            Text(
                text = if (mirrored) "WINDSHIELD MIRROR" else "DIRECT VIEW",
                color = Color(0xFF5A6270),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp
            )
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Exit HUD", tint = Color(0xFF8C95A6))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { scaleX = if (mirrored) -1f else 1f },
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // RPM shift bar
            val segments = 16
            Row(
                modifier = Modifier.fillMaxWidth(0.88f).height(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (i in 0 until segments) {
                    val active = isLive && (i / segments.toFloat()) < rpmFrac
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (active) shiftColor else Color(0xFF1A1E26))
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = if (isLive && speed != null) "$speed" else "—",
                style = TabularNumberStyle.copy(fontSize = 124.sp, fontWeight = FontWeight.Bold, letterSpacing = (-4).sp),
                color = Color.White
            )
            Text(
                text = "KM/H",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.sp,
                color = Color(0xFF8C95A6)
            )

            Spacer(modifier = Modifier.height(36.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                HudMetric("RPM", if (isLive && rpm != null) "$rpm" else "—", Color.White)
                HudMetric(
                    "ECT",
                    if (isLive && coolant != null) "${coolant}°C" else "—",
                    when {
                        !isLive || coolant == null -> Color(0xFF8C95A6)
                        coolant >= 108 -> ErrorRedDark
                        coolant >= 100 -> WarningAmberDark
                        else -> CleanGreenDark
                    }
                )
                HudMetric("LOAD", if (isLive && load != null) "$load%" else "—", Color.White)
                HudMetric("BATT", if (isLive && batt != null) String.format(Locale.US, "%.1fV", batt) else "—", Color(0xFFD6E6FF))
            }
        }
    }
}

@Composable
private fun HudMetric(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Color(0xFF6B7280))
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = value, style = TabularNumberStyle.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold), color = color)
    }
}
