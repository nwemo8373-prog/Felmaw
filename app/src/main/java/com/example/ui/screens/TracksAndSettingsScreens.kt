package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.Difficulty
import com.example.data.GameCatalog
import com.example.data.GraphicsQuality
import com.example.data.GraphicsTechniqueInfo
import com.example.data.RaceSettings
import com.example.data.SavedProfile
import com.example.data.TimeOfDay
import com.example.data.WeatherType
import com.example.ui.components.MotorsportButton
import com.example.ui.components.ScreenTopBar
import com.example.ui.components.SelectPillChip
import com.example.ui.theme.BorderSteel
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.DriftGold
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.GlassDark
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SilverMuted

@Composable
fun TracksScreen(
    profile: SavedProfile,
    onBack: () -> Unit,
    onSelectTrack: (String) -> Unit,
    onSelectDifficulty: (Difficulty) -> Unit,
    onSelectTime: (TimeOfDay) -> Unit,
    onSelectWeather: (WeatherType) -> Unit,
    onSelectLaps: (Int) -> Unit,
    onStartRace: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack.copy(alpha = 0.80f))
            .safeDrawingPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ScreenTopBar(
                title = "TRACKS • المضمارات",
                subtitle = "اختر المدينة، الطقس، وقت السباق، ومستوى الصعوبة",
                points = profile.points,
                onBack = onBack
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Track grid
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1.45f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(GameCatalog.tracks) { track ->
                        val selected = track.id == profile.selectedTrackId
                        val best = profile.bestTimes[track.id]
                        val previewPainter = if (LocalInspectionMode.current) painterResource(track.previewResId) else null
                        Box(
                            modifier = Modifier
                                .height(132.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) CrimsonPrimary else BorderSteel,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { onSelectTrack(track.id) }
                                .testTag("track_${track.id}")
                        ) {
                            AsyncImage(
                                model = track.previewResId,
                                contentDescription = track.name,
                                placeholder = previewPainter,
                                error = previewPainter,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(10.dp)
                            ) {
                                Text(track.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = CrispWhite)
                                Text(
                                    "${track.nameAr} • ${track.lengthLabel}" + (if (best != null) " • Best ${formatTime(best)}" else ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) NeonCyan else SilverMuted
                                )
                            }
                            if (selected) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = "Selected Track",
                                    tint = EmeraldReady,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(8.dp)
                                        .size(22.dp)
                                )
                            }
                        }
                    }
                }

                // Right Race Options Column
                Column(
                    modifier = Modifier
                        .weight(0.9f)
                        .fillMaxHeight()
                        .background(GlassDark, RoundedCornerShape(14.dp))
                        .border(1.dp, BorderSteel, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("وقت السباق", style = MaterialTheme.typography.bodyMedium, color = SilverMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TimeOfDay.entries.forEach { t ->
                                SelectPillChip(t.labelAr, profile.settings.timeOfDay == t, { onSelectTime(t) }, DriftGold, Modifier.weight(1f))
                            }
                        }
                        Text("الطقس والانعكاسات", style = MaterialTheme.typography.bodyMedium, color = SilverMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            WeatherType.entries.forEach { w ->
                                SelectPillChip(w.labelAr, profile.settings.weather == w, { onSelectWeather(w) }, NeonCyan, Modifier.weight(1f))
                            }
                        }
                        Text("الصعوبة", style = MaterialTheme.typography.bodyMedium, color = SilverMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Difficulty.entries.forEach { d ->
                                SelectPillChip(d.labelAr, profile.settings.difficulty == d, { onSelectDifficulty(d) }, CrimsonPrimary, Modifier.weight(1f))
                            }
                        }
                        Text("عدد اللفات", style = MaterialTheme.typography.bodyMedium, color = SilverMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(1, 2, 3, 5).forEach { l ->
                                SelectPillChip("$l", profile.settings.laps == l, { onSelectLaps(l) }, NeonCyan, Modifier.weight(1f))
                            }
                        }
                    }
                    MotorsportButton(
                        text = "RACE NOW",
                        icon = Icons.Filled.PlayArrow,
                        onClick = onStartRace,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "track_start_race"
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsAndGraphicsScreen(
    isGraphicsTab: Boolean,
    profile: SavedProfile,
    gpuName: String,
    rtSupported: Boolean,
    techniques: List<GraphicsTechniqueInfo>,
    onBack: () -> Unit,
    onQualityChange: (GraphicsQuality) -> Unit,
    onUpdateSettings: ((RaceSettings) -> RaceSettings) -> Unit
) {
    val s = profile.settings
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack.copy(alpha = 0.84f))
            .safeDrawingPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ScreenTopBar(
                title = if (isGraphicsTab) "GRAPHICS ENGINE 3D" else "SETTINGS • الإعدادات",
                subtitle = "$gpuName • Ray Tracing: ${if (rtSupported) "مدعوم هجين" else "بديل IBL"}",
                points = profile.points,
                onBack = onBack
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Controls / Graphics presets column
                LazyColumn(
                    modifier = Modifier
                        .weight(1.0f)
                        .fillMaxHeight()
                        .background(GlassDark, RoundedCornerShape(14.dp))
                        .border(1.dp, BorderSteel, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Text("جودة الرسومات (Graphics Preset)", style = MaterialTheme.typography.titleMedium, color = CrispWhite)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            GraphicsQuality.entries.forEach { q ->
                                SelectPillChip(
                                    label = q.labelAr,
                                    selected = s.quality == q,
                                    onClick = { onQualityChange(q) },
                                    accent = if (q == GraphicsQuality.ULTRA) NeonCyan else CrimsonPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    item {
                        ToggleRow("Ray Tracing (انعكاسات هجينة)", s.rayTracingEnabled && rtSupported) { checked ->
                            onUpdateSettings { it.copy(rayTracingEnabled = checked) }
                        }
                    }
                    item {
                        ToggleRow("Motion Blur (تمويه السرعة)", s.motionBlurEnabled) { checked ->
                            onUpdateSettings { it.copy(motionBlurEnabled = checked) }
                        }
                    }
                    item {
                        ToggleRow("Emission & Bloom (توهج الإضاءة)", s.bloomEnabled) { checked ->
                            onUpdateSettings { it.copy(bloomEnabled = checked) }
                        }
                    }
                    item {
                        ToggleRow("الصوت والمحرك (Audio Synth)", s.audioEnabled) { checked ->
                            onUpdateSettings { it.copy(audioEnabled = checked) }
                        }
                    }
                    item {
                        Column {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("حساسية التوجيه", style = MaterialTheme.typography.bodyMedium, color = CrispWhite)
                                Text("${String.format("%.1f", s.steeringSensitivity)}x", style = MaterialTheme.typography.labelSmall, color = NeonCyan)
                            }
                            Slider(
                                value = s.steeringSensitivity,
                                onValueChange = { v -> onUpdateSettings { it.copy(steeringSensitivity = v) } },
                                valueRange = 0.6f..1.5f,
                                colors = SliderDefaults.colors(thumbColor = CrimsonPrimary, activeTrackColor = CrimsonPrimary)
                            )
                        }
                    }
                }

                // 12-Technique 3D Graphics Pipeline Status Inspector
                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight()
                        .background(GlassDark, RoundedCornerShape(14.dp))
                        .border(1.dp, BorderSteel, RoundedCornerShape(14.dp))
                        .padding(14.dp)
                ) {
                    Text("تقنيات المحرك الثلاثي الأبعاد (12/12)", style = MaterialTheme.typography.titleMedium, color = NeonCyan)
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(techniques) { info ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(
                                        imageVector = if (info.isActive) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (info.isActive) EmeraldReady else SilverMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text("${info.id}. ${info.name}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = CrispWhite)
                                        Text(info.detailAr, style = MaterialTheme.typography.labelSmall, color = SilverMuted)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = CrispWhite)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = CrispWhite,
                checkedTrackColor = CrimsonPrimary,
                uncheckedThumbColor = SilverMuted
            )
        )
    }
}

fun formatTime(seconds: Float): String {
    val totalMs = (seconds.coerceAtLeast(0f) * 1000).toInt()
    val min = totalMs / 60000
    val sec = (totalMs % 60000) / 1000
    val hs = (totalMs % 1000) / 10
    return String.format("%02d:%02d.%02d", min, sec, hs)
}
