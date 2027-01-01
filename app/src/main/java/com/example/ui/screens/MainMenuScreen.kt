package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppScreen
import com.example.data.GameCatalog
import com.example.data.SavedProfile
import com.example.ui.components.MotorsportButton
import com.example.ui.components.PointsBadge
import com.example.ui.theme.BorderSteel
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.GlassDark
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.SilverMuted

@Composable
fun MainMenuScreen(
    profile: SavedProfile,
    reflectionMode: String,
    onStartRace: () -> Unit,
    onNavigate: (AppScreen) -> Unit
) {
    val activeCar = GameCatalog.carById(profile.selectedCarId)
    val activeTrack = GameCatalog.trackById(profile.selectedTrackId)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.78f),
                        Color.Black.copy(alpha = 0.22f),
                        Color.Black.copy(alpha = 0.55f)
                    )
                )
            )
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        // Top header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "NEGM",
                        fontFamily = OrbitronFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp,
                        letterSpacing = 6.sp,
                        color = CrispWhite
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "RACING",
                        fontFamily = OrbitronFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        letterSpacing = 4.sp,
                        color = CrimsonPrimary,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                Text(
                    text = "${activeTrack.nameAr} • ${profile.settings.timeOfDay.labelAr} • ${profile.settings.weather.labelAr} • $reflectionMode",
                    style = MaterialTheme.typography.labelSmall,
                    color = SilverMuted
                )
            }
            PointsBadge(points = profile.points)
        }

        // Left Action Menu Panel (floating over live 3D rotating car!)
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(248.dp)
                .padding(top = 42.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MotorsportButton(
                text = "START RACE",
                icon = Icons.Filled.PlayArrow,
                accent = CrimsonPrimary,
                filled = true,
                onClick = onStartRace,
                modifier = Modifier.fillMaxWidth(),
                testTag = "start_race_button"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MotorsportButton(
                    text = "GARAGE",
                    icon = Icons.Filled.Build,
                    filled = false,
                    accent = NeonCyan,
                    onClick = { onNavigate(AppScreen.GARAGE) },
                    modifier = Modifier.weight(1f),
                    testTag = "garage_button"
                )
                MotorsportButton(
                    text = "CARS",
                    icon = Icons.Filled.DirectionsCar,
                    filled = false,
                    accent = CrispWhite,
                    onClick = { onNavigate(AppScreen.CARS) },
                    modifier = Modifier.weight(1f),
                    testTag = "cars_button"
                )
            }
            MotorsportButton(
                text = "TRACKS • المضمار",
                icon = Icons.Filled.Map,
                filled = false,
                accent = CrispWhite,
                onClick = { onNavigate(AppScreen.TRACKS) },
                modifier = Modifier.fillMaxWidth(),
                testTag = "tracks_button"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MotorsportButton(
                    text = "GRAPHICS",
                    icon = Icons.Filled.GraphicEq,
                    filled = false,
                    accent = NeonCyan,
                    onClick = { onNavigate(AppScreen.GRAPHICS) },
                    modifier = Modifier.weight(1f),
                    testTag = "graphics_button"
                )
                MotorsportButton(
                    text = "SETTINGS",
                    icon = Icons.Filled.Settings,
                    filled = false,
                    accent = SilverMuted,
                    onClick = { onNavigate(AppScreen.SETTINGS) },
                    modifier = Modifier.weight(1f),
                    testTag = "settings_button"
                )
            }
        }

        // Bottom-right active vehicle telemetry card
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .background(GlassDark, RoundedCornerShape(12.dp))
                .border(1.dp, BorderSteel, RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = activeCar.name,
                style = MaterialTheme.typography.titleLarge,
                color = CrispWhite
            )
            Text(
                text = "${activeCar.subtitleAr} • ${activeCar.maxSpeedKmh.toInt()} KM/H",
                style = MaterialTheme.typography.bodyMedium,
                color = NeonCyan
            )
            Text(
                text = "المضمار: ${activeTrack.name} (${activeTrack.lengthLabel})",
                style = MaterialTheme.typography.labelSmall,
                color = SilverMuted
            )
        }
    }
}
