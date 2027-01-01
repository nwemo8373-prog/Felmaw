package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.GameCatalog
import com.example.data.SavedProfile
import com.example.ui.components.MotorsportButton
import com.example.ui.components.ScreenTopBar
import com.example.ui.components.SpecBar
import com.example.ui.theme.BorderSteel
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.DriftGold
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.GlassDark
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.SilverMuted

@Composable
fun GarageScreen(
    profile: SavedProfile,
    statusBanner: String?,
    onBack: () -> Unit,
    onRotateCar: (Float) -> Unit,
    onSelectPaint: (String) -> Unit,
    onSelectNeon: (String) -> Unit,
    onStartRace: () -> Unit
) {
    val car = GameCatalog.carById(profile.selectedCarId)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .pointerInput(Unit) {
                detectHorizontalDragGestures { _, dragAmount ->
                    onRotateCar(dragAmount * 0.01f)
                }
            }
    ) {
        ScreenTopBar(
            title = "GARAGE",
            subtitle = "اسحب لتدوير السيارة • طلاء Clear Coat + إضاءة نيون",
            points = profile.points,
            onBack = onBack,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // Right customization panel (leaves center 3D car fully visible!)
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(top = 60.dp, end = 16.dp, bottom = 14.dp)
                .width(280.dp)
                .fillMaxHeight()
                .background(GlassDark, RoundedCornerShape(14.dp))
                .border(1.dp, BorderSteel, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(car.name, style = MaterialTheme.typography.titleLarge, color = CrispWhite)
                Text(car.subtitleAr, style = MaterialTheme.typography.bodyMedium, color = NeonCyan)

                SpecBar("السرعة القصوى (${car.maxSpeedKmh.toInt()} كم/س)", car.maxSpeedKmh / 390f)
                SpecBar("التسارع", car.acceleration, accent = NeonCyan)
                SpecBar("التحكم", car.handling, accent = EmeraldReady)
                SpecBar("الانجراف Drift", car.driftControl, accent = DriftGold)

                Spacer(Modifier.height(2.dp))
                Text("لون الطلاء المعدني (Clear Coat)", style = MaterialTheme.typography.bodyMedium, color = SilverMuted)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(GameCatalog.paints) { paint ->
                        val selected = paint.id == profile.selectedPaintId
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .padding(4.dp)
                                .clip(CircleShape)
                                .background(Color(paint.argb))
                                .border(
                                    if (selected) 2.5.dp else 1.dp,
                                    if (selected) NeonCyan else BorderSteel,
                                    CircleShape
                                )
                                .clickable { onSelectPaint(paint.id) }
                                .testTag("paint_${paint.id}")
                        )
                    }
                }

                Text("إضاءة النيون السفلية", style = MaterialTheme.typography.bodyMedium, color = SilverMuted)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(GameCatalog.neons) { neon ->
                        val selected = neon.id == profile.selectedNeonId
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (neon.enabled) Color(neon.argb) else Color(0xFF22252E))
                                .border(
                                    if (selected) 2.5.dp else 1.dp,
                                    if (selected) CrispWhite else BorderSteel,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { onSelectNeon(neon.id) }
                                .testTag("neon_${neon.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!neon.enabled) {
                                Text("OFF", style = MaterialTheme.typography.labelSmall, color = SilverMuted)
                            }
                        }
                    }
                }

                if (statusBanner != null) {
                    Text(statusBanner, style = MaterialTheme.typography.bodyMedium, color = DriftGold)
                }
            }

            MotorsportButton(
                text = "START RACE",
                icon = Icons.Filled.PlayArrow,
                onClick = onStartRace,
                modifier = Modifier.fillMaxWidth(),
                testTag = "garage_start_race"
            )
        }
    }
}

@Composable
fun CarsScreen(
    profile: SavedProfile,
    statusBanner: String?,
    onBack: () -> Unit,
    onRotateCar: (Float) -> Unit,
    onCarAction: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .pointerInput(Unit) {
                detectHorizontalDragGestures { _, dragAmount ->
                    onRotateCar(dragAmount * 0.01f)
                }
            }
    ) {
        ScreenTopBar(
            title = "CARS ROSTER",
            subtitle = "اختر أو افتح سيارات جديدة بالنقاط",
            points = profile.points,
            onBack = onBack,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        LazyColumn(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(top = 64.dp, start = 16.dp, bottom = 14.dp)
                .width(308.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(GameCatalog.cars) { car ->
                val unlocked = profile.unlockedCars.contains(car.id)
                val selected = profile.selectedCarId == car.id
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (selected) Brush.horizontalGradient(listOf(CrimsonPrimary.copy(alpha = 0.25f), GlassDark))
                            else Brush.horizontalGradient(listOf(GlassDark, GlassDark)),
                            RoundedCornerShape(12.dp)
                        )
                        .border(
                            if (selected) 1.5.dp else 1.dp,
                            if (selected) CrimsonPrimary else BorderSteel,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onCarAction(car.id) }
                        .padding(12.dp)
                        .testTag("car_card_${car.id}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(car.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = CrispWhite)
                            Text(car.subtitleAr, style = MaterialTheme.typography.bodyMedium, color = SilverMuted)
                        }
                        if (selected) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = "Selected", tint = EmeraldReady)
                        } else if (!unlocked) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = DriftGold, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("${car.price} PTS", style = MaterialTheme.typography.labelSmall, color = DriftGold)
                            }
                        } else {
                            Text("EQUIP", style = MaterialTheme.typography.labelSmall, color = NeonCyan)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("${car.maxSpeedKmh.toInt()} KM/H", style = MaterialTheme.typography.labelSmall, color = CrispWhite)
                        Text("ACC ${(car.acceleration * 100).toInt()}", style = MaterialTheme.typography.labelSmall, color = NeonCyan)
                        Text("DRF ${(car.driftControl * 100).toInt()}", style = MaterialTheme.typography.labelSmall, color = DriftGold)
                    }
                }
            }
            if (statusBanner != null) {
                item {
                    Text(statusBanner, style = MaterialTheme.typography.bodyMedium, color = DriftGold, modifier = Modifier.padding(4.dp))
                }
            }
        }
    }
}
