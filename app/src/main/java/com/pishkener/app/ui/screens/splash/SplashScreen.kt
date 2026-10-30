package com.pishkener.app.ui.screens.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.R
import com.pishkener.app.ui.theme.AutomotiveBlueDark
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.DarkBackground
import com.pishkener.app.ui.theme.DarkBorder
import com.pishkener.app.ui.theme.DarkSurface
import com.pishkener.app.ui.theme.DarkSurfaceVariant
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val TealAccent = Color(0xFF00BFA5)
private val CyanElectric = Color(0xFF00E5FF)
private val NeonBlue = Color(0xFF3B82F6)

@Composable
fun SplashScreen(
    onSplashComplete: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    // Animation drivers
    val contentScale = remember { Animatable(0.78f) }
    val contentAlpha = remember { Animatable(0f) }
    val exitAlpha = remember { Animatable(1f) }
    val exitScale = remember { Animatable(1f) }

    var progress by remember { mutableFloatStateOf(0f) }
    var statusIndex by remember { mutableIntStateOf(0) }

    val statusMessages = listOf(
        "Initializing OBD-II ELM327 Transport Protocol...",
        "Scanning Vehicle ECU & Mitsubishi/Generic PIDs...",
        "Synchronizing DTC Database & Freeze Frame Engine...",
        "Powering Gemini AI Diagnostic Mechanic Cores...",
        "All Systems Calibrated • Ready for Drive Diagnostics"
    )

    // Infinite transitions for background scanlines & telemetry pulse
    val infiniteTransition = rememberInfiniteTransition(label = "telemetry_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val scanLineY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scan_line"
    )

    val ecuPulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ecu_pulse"
    )

    // Launch entrance and boot sequence
    LaunchedEffect(Unit) {
        // Entrance animation
        launch {
            contentAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing)
            )
        }
        launch {
            contentScale.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing)
            )
        }

        // Diagnostic progress steps
        val totalSteps = 100
        val stepDelay = 22L // ~2.2 seconds total sequence

        for (i in 1..totalSteps) {
            delay(stepDelay)
            progress = i / 100f

            when {
                i == 25 -> statusIndex = 1
                i == 50 -> statusIndex = 2
                i == 75 -> statusIndex = 3
                i == 95 -> statusIndex = 4
            }
        }

        // Brief hold at 100%
        delay(250)

        // Exit transition
        launch {
            exitScale.animateTo(
                targetValue = 1.06f,
                animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
            )
        }
        exitAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
        )

        onSplashComplete()
    }

    // Root Container
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                // Allow tap anywhere to fast-skip into app
                onSplashComplete()
            }
            .graphicsLayer {
                alpha = exitAlpha.value
                scaleX = exitScale.value
                scaleY = exitScale.value
            }
    ) {
        // Dynamic Cyber Background Grid & Scanner Waveform
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasWidth = size.width
            val canvasHeight = size.height

            // Ambient radial glow behind the center logo
            val centerGlow = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF0D2538).copy(alpha = 0.55f),
                    Color(0xFF0F172A).copy(alpha = 0.30f),
                    Color.Transparent
                ),
                center = Offset(canvasWidth / 2f, canvasHeight * 0.42f),
                radius = canvasWidth * 0.75f
            )
            drawRect(brush = centerGlow)

            // Fine telemetry background grid lines
            val gridSpacing = 48.dp.toPx()
            val gridColor = Color(0xFF1E293B).copy(alpha = 0.25f)

            var x = 0f
            while (x < canvasWidth) {
                drawLine(
                    color = gridColor,
                    start = Offset(x, 0f),
                    end = Offset(x, canvasHeight),
                    strokeWidth = 1f
                )
                x += gridSpacing
            }

            var y = 0f
            while (y < canvasHeight) {
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(canvasWidth, y),
                    strokeWidth = 1f
                )
                y += gridSpacing
            }

            // Radar scanning circles centered on ECU position
            val radarCenter = Offset(canvasWidth * 0.62f, canvasHeight * 0.35f)
            val ringRadius = (canvasWidth * 0.35f) * pulseScale
            drawCircle(
                color = TealAccent.copy(alpha = 0.12f),
                center = radarCenter,
                radius = ringRadius,
                style = Stroke(width = 1.5.dp.toPx())
            )
            drawCircle(
                color = CyanElectric.copy(alpha = 0.06f),
                center = radarCenter,
                radius = ringRadius * 1.4f,
                style = Stroke(width = 1f.dp.toPx())
            )
        }

        // Top Status Bar Area: Skip Action
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Live status badge
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = DarkSurfaceVariant.copy(alpha = 0.8f),
                border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (progress >= 0.95f) CleanGreenDark else WarningAmberDark)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (progress >= 0.95f) "DIAGNOSTICS ONLINE" else "SYSTEM BOOT",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f),
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
            }

            // Skip Button
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.White.copy(alpha = 0.08f),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                modifier = Modifier.clickable { onSplashComplete() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Skip",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.7f),
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Skip",
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Central Content: Animated Logo & Diagnostic Laser Scanner
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(240.dp)
                    .graphicsLayer {
                        scaleX = contentScale.value
                        scaleY = contentScale.value
                        alpha = contentAlpha.value
                    },
                contentAlignment = Alignment.Center
            ) {
                // Background Ambient Glow around the Logo
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = size.minDimension / 1.7f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                TealAccent.copy(alpha = 0.22f * ecuPulseAlpha),
                                Color(0xFF1E3A8A).copy(alpha = 0.15f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radius
                        ),
                        radius = radius
                    )
                }

                // Official High-Resolution App Icon Logo
                Image(
                    painter = painterResource(id = R.drawable.app_logo),
                    contentDescription = "Pishkener App Logo",
                    modifier = Modifier
                        .size(210.dp)
                        .padding(4.dp)
                )

                // High-tech Animated Laser Diagnostic Scanline across the Car
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(20.dp))
                ) {
                    val currentY = size.height * scanLineY
                    val beamHeight = 28.dp.toPx()

                    // Glowing sweep beam
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                TealAccent.copy(alpha = 0.35f),
                                CyanElectric.copy(alpha = 0.7f),
                                TealAccent.copy(alpha = 0.35f),
                                Color.Transparent
                            ),
                            startY = currentY - beamHeight,
                            endY = currentY + beamHeight
                        ),
                        topLeft = Offset(0f, currentY - beamHeight),
                        size = Size(size.width, beamHeight * 2)
                    )

                    // Sharp center laser line
                    drawLine(
                        color = Color.White.copy(alpha = 0.9f),
                        start = Offset(size.width * 0.08f, currentY),
                        end = Offset(size.width * 0.92f, currentY),
                        strokeWidth = 1.5.dp.toPx()
                    )
                }

                // Live Active ECU Signal indicator pin
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 18.dp, end = 16.dp)
                        .size(12.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(TealAccent.copy(alpha = ecuPulseAlpha))
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            // Brand Typography with Sleek Automotive Lettering
            Text(
                text = "P I S H K E N E R",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Black,
                    letterSpacing = 6.sp,
                    fontFamily = FontFamily.SansSerif
                ),
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha(contentAlpha.value)
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Subtitle Badge
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = DarkSurface.copy(alpha = 0.9f),
                border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder),
                modifier = Modifier.alpha(contentAlpha.value)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        tint = CyanElectric,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "AI-NATIVE AUTOMOTIVE DIAGNOSTICS",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.2.sp
                        ),
                        color = Color(0xFF94A3B8)
                    )
                }
            }
        }

        // Bottom Telemetry Dashboard & Loading Bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Live Status Message
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = statusMessages[statusIndex.coerceIn(0, statusMessages.size - 1)],
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.75f),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${(progress * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (progress >= 0.95f) CleanGreenDark else CyanElectric
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // High-Tech Automotive Progress Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xFF1E293B))
            ) {
                // Animated Glowing Fill
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = progress.coerceIn(0f, 1f))
                        .height(6.dp)
                        .background(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    TealAccent,
                                    CyanElectric,
                                    NeonBlue,
                                    CleanGreenDark
                                )
                            )
                        )
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Hardware & Diagnostics Protocol Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProtocolChip(
                    icon = Icons.Default.Speed,
                    label = "ELM327 / OBD-II",
                    active = progress >= 0.20f
                )
                ProtocolChip(
                    icon = Icons.Default.Memory,
                    label = "ECU / K-LINE",
                    active = progress >= 0.45f
                )
                ProtocolChip(
                    icon = Icons.Default.CheckCircle,
                    label = "GEMINI 2.5 AI",
                    active = progress >= 0.75f
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "v1.0.0 • Connected Vehicle Telemetry",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF64748B),
                fontSize = 11.sp
            )
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, backgroundColor = 0xFF121417)
@Composable
fun SplashScreenPreview() {
    SplashScreen(onSplashComplete = {})
}

@Composable
private fun ProtocolChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(DarkSurfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) CyanElectric else Color(0xFF64748B),
            modifier = Modifier.size(12.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (active) Color.White.copy(alpha = 0.9f) else Color(0xFF64748B)
        )
    }
}
