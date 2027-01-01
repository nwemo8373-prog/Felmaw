package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.RaceHudSnapshot
import com.example.engine.physics.DriveControl
import com.example.ui.theme.BorderSteel
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.DriftGold
import com.example.ui.theme.GlassDark
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.SilverMuted

/**
 * In-Race HUD & Multi-Touch Driving Controls.
 * Strictly wrapped in LayoutDirection.Ltr so steering arrows & pedals are NEVER mirrored in Arabic RTL!
 */
@Composable
fun RaceHudScreen(
    hud: RaceHudSnapshot,
    onControlDown: (Long, DriveControl) -> Unit,
    onControlUp: (Long) -> Unit,
    onResetControls: () -> Unit,
    onCycleCamera: () -> Unit,
    onTogglePause: () -> Unit
) {
    // Guarantee clean control release if HUD leaves composition
    DisposableEffect(Unit) {
        onDispose { onResetControls() }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            // ── TOP LEFT: Position, Lap, Timer, Distance & Mini-map ──
            Row(
                modifier = Modifier.align(Alignment.TopStart),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                TrackMiniMap(
                    points = hud.minimapPoints,
                    carDots = hud.carDots,
                    modifier = Modifier.size(84.dp)
                )
                Column(
                    modifier = Modifier
                        .background(GlassDark, RoundedCornerShape(10.dp))
                        .border(1.dp, BorderSteel, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "${hud.position}/${hud.totalCars}",
                            fontFamily = OrbitronFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            color = CrimsonPrimary
                        )
                        Text(
                            text = "LAP ${hud.lap}/${hud.totalLaps}",
                            fontFamily = OrbitronFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = CrispWhite
                        )
                    }
                    Text(
                        text = formatTime(hud.raceTimeSec),
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 13.sp,
                        color = NeonCyan
                    )
                    Text(
                        text = "${hud.distanceMeters.toInt()} M  •  ${hud.fps} FPS",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = SilverMuted
                    )
                }
            }

            // ── TOP CENTER: Drift Combo & Wrong-Way Alert ──
            Column(
                modifier = Modifier.align(Alignment.TopCenter),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (hud.wrongWay) {
                    Row(
                        modifier = Modifier
                            .background(CrimsonPrimary.copy(alpha = 0.90f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = "Wrong way", tint = CrispWhite, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("عكس الاتجاه!", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = CrispWhite)
                    }
                }
                if (hud.driftComboScore > 5) {
                    Column(
                        modifier = Modifier
                            .background(GlassDark, RoundedCornerShape(10.dp))
                            .border(1.dp, DriftGold, RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("DRIFT", style = MaterialTheme.typography.labelSmall, color = DriftGold)
                        Text(
                            "+${hud.driftComboScore}",
                            fontFamily = OrbitronFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = DriftGold
                        )
                    }
                }
            }

            // ── TOP RIGHT: Camera Mode Switch & Pause ──
            Row(
                modifier = Modifier.align(Alignment.TopEnd),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(GlassDark)
                        .border(1.dp, BorderSteel, RoundedCornerShape(10.dp))
                        .clickable(onClick = onCycleCamera)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("camera_switch_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Videocam, contentDescription = "Switch Camera", tint = NeonCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(hud.cameraMode.labelAr, style = MaterialTheme.typography.bodyMedium, color = CrispWhite)
                }
                IconButton(
                    onClick = onTogglePause,
                    modifier = Modifier
                        .background(GlassDark, RoundedCornerShape(10.dp))
                        .border(1.dp, BorderSteel, RoundedCornerShape(10.dp))
                        .testTag("pause_button")
                ) {
                    Icon(Icons.Filled.Pause, contentDescription = "Pause", tint = CrispWhite)
                }
            }

            // ── BOTTOM LEFT: STRICTLY NON-INVERTED STEERING ARROWS (◀ LEFT | RIGHT ▶) ──
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                MultiTouchControlPad(
                    label = "LEFT",
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    control = DriveControl.STEER_LEFT,
                    accent = CrispWhite,
                    width = 88.dp,
                    height = 84.dp,
                    testTag = "steer_left_button",
                    onDown = onControlDown,
                    onUp = onControlUp
                )
                MultiTouchControlPad(
                    label = "RIGHT",
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    control = DriveControl.STEER_RIGHT,
                    accent = CrispWhite,
                    width = 88.dp,
                    height = 84.dp,
                    testTag = "steer_right_button",
                    onDown = onControlDown,
                    onUp = onControlUp
                )
            }

            // ── BOTTOM CENTER: Speedometer KM/H + RPM Arc + Gear + Nitro Bar ──
            SpeedometerCluster(
                speedKmh = hud.speedKmh,
                gear = hud.gear,
                rpmRatio = hud.rpmRatio,
                nitroRatio = hud.nitroRatio,
                nitroActive = hud.nitroActive,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 2.dp)
            )

            // ── BOTTOM RIGHT: NITRO + DRIFT/HANDBRAKE + BRAKE + LARGE GAS PEDAL ──
            Column(
                modifier = Modifier.align(Alignment.BottomEnd),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MultiTouchControlPad(
                        label = "NITRO",
                        icon = Icons.Filled.Bolt,
                        control = DriveControl.NITRO,
                        accent = NeonCyan,
                        width = 86.dp,
                        height = 54.dp,
                        testTag = "nitro_button",
                        onDown = onControlDown,
                        onUp = onControlUp
                    )
                    MultiTouchControlPad(
                        label = "انجراف",
                        icon = null,
                        control = DriveControl.HANDBRAKE,
                        accent = DriftGold,
                        width = 86.dp,
                        height = 54.dp,
                        testTag = "handbrake_button",
                        onDown = onControlDown,
                        onUp = onControlUp
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    MultiTouchControlPad(
                        label = "فرامل",
                        icon = null,
                        control = DriveControl.BRAKE,
                        accent = CrimsonPrimary,
                        width = 86.dp,
                        height = 76.dp,
                        testTag = "brake_button",
                        onDown = onControlDown,
                        onUp = onControlUp
                    )
                    MultiTouchControlPad(
                        label = "تسارع",
                        icon = null,
                        control = DriveControl.GAS,
                        accent = Color(0xFF00E676),
                        width = 104.dp,
                        height = 98.dp,
                        testTag = "gas_button",
                        onDown = onControlDown,
                        onUp = onControlUp
                    )
                }
            }
        }
    }
}

/**
 * Multi-touch continuous hold control pad using raw pointer event loop.
 * Tracks individual pointer IDs so pressing GAS + LEFT + NITRO simultaneously ALWAYS works
 * and releases cleanly on UP / CANCEL without ever sticking!
 */
@Composable
private fun MultiTouchControlPad(
    label: String,
    icon: ImageVector?,
    control: DriveControl,
    accent: Color,
    width: Dp,
    height: Dp,
    testTag: String,
    onDown: (Long, DriveControl) -> Unit,
    onUp: (Long) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(width, height)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (pressed) accent.copy(alpha = 0.42f) else GlassDark.copy(alpha = 0.82f)
            )
            .border(
                width = if (pressed) 2.2.dp else 1.3.dp,
                color = if (pressed) accent else accent.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp)
            )
            .pointerInput(control) {
                val activeIds = HashSet<Long>()
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { change ->
                            val pid = change.id.value
                            if (change.pressed && !activeIds.contains(pid)) {
                                activeIds.add(pid)
                                onDown(pid, control)
                                if (!pressed) {
                                    pressed = true
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                change.consume()
                            } else if (!change.pressed && activeIds.contains(pid)) {
                                activeIds.remove(pid)
                                onUp(pid)
                                if (activeIds.isEmpty()) pressed = false
                                change.consume()
                            }
                        }
                    }
                }
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (pressed) CrispWhite else accent,
                    modifier = Modifier.size(if (label == "LEFT" || label == "RIGHT") 42.dp else 22.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontSize = if (label == "LEFT" || label == "RIGHT") 10.sp else 12.sp,
                color = CrispWhite
            )
        }
    }
}

@Composable
private fun SpeedometerCluster(
    speedKmh: Int,
    gear: Int,
    rpmRatio: Float,
    nitroRatio: Float,
    nitroActive: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(GlassDark.copy(alpha = 0.80f), RoundedCornerShape(14.dp))
            .border(1.dp, if (nitroActive) NeonCyan else BorderSteel, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Curved RPM arc indicator
        Canvas(modifier = Modifier.width(124.dp).height(18.dp)) {
            drawArc(
                color = Color.White.copy(alpha = 0.16f),
                startAngle = 190f,
                sweepAngle = 160f,
                useCenter = false,
                topLeft = Offset(4f, 4f),
                size = Size(size.width - 8f, size.height * 2.1f),
                style = Stroke(width = 7f, cap = StrokeCap.Round)
            )
            val rpmColor = when {
                rpmRatio > 0.88f -> CrimsonBright
                rpmRatio > 0.68f -> DriftGold
                else -> NeonCyan
            }
            drawArc(
                color = rpmColor,
                startAngle = 190f,
                sweepAngle = 160f * rpmRatio.coerceIn(0.05f, 1f),
                useCenter = false,
                topLeft = Offset(4f, 4f),
                size = Size(size.width - 8f, size.height * 2.1f),
                style = Stroke(width = 7f, cap = StrokeCap.Round)
            )
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "$speedKmh",
                fontFamily = OrbitronFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp,
                color = CrispWhite
            )
            Column(modifier = Modifier.padding(bottom = 4.dp)) {
                Text("KM/H", fontFamily = OrbitronFamily, fontSize = 9.sp, color = SilverMuted)
                Text("G$gear", fontFamily = OrbitronFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = CrimsonPrimary)
            }
        }
        Spacer(Modifier.height(2.dp))
        // Nitro Tank Bar
        Box(
            modifier = Modifier
                .width(116.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.14f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(nitroRatio.coerceIn(0f, 1f))
                    .height(6.dp)
                    .background(
                        Brush.horizontalGradient(
                            if (nitroActive) listOf(NeonCyan, CrispWhite) else listOf(Color(0xFF007EA7), NeonCyan)
                        )
                    )
            )
        }
    }
}

@Composable
private fun TrackMiniMap(
    points: List<Pair<Float, Float>>,
    carDots: List<Triple<Float, Float, Boolean>>,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .background(GlassDark, CircleShape)
            .border(1.dp, BorderSteel, CircleShape)
            .padding(8.dp)
    ) {
        if (points.size > 2) {
            val path = Path()
            points.forEachIndexed { idx, (nx, ny) ->
                val x = nx * size.width
                val y = ny * size.height
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, color = Color.White.copy(alpha = 0.35f), style = Stroke(width = 4f))
        }
        carDots.forEach { (nx, ny, isPlayer) ->
            drawCircle(
                color = if (isPlayer) CrimsonPrimary else NeonCyan,
                radius = if (isPlayer) 5.5f else 3.5f,
                center = Offset(nx * size.width, ny * size.height)
            )
        }
    }
}
