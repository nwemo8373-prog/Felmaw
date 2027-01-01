package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.RaceHudSnapshot
import com.example.ui.components.MotorsportButton
import com.example.ui.theme.BorderSteel
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.DriftGold
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.GlassDark
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.SilverMuted

@Composable
fun CountdownOverlay(count: Int) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val text = if (count > 0) "$count" else "GO!"
        val color = if (count > 0) CrimsonPrimary else EmeraldReady
        Text(
            text = text,
            fontFamily = OrbitronFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 96.sp,
            color = color
        )
    }
}

@Composable
fun PauseOverlay(
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onMainMenu: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .background(GlassDark, RoundedCornerShape(16.dp))
                .border(1.5.dp, BorderSteel, RoundedCornerShape(16.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("متوقف • PAUSED", style = MaterialTheme.typography.titleLarge, color = CrispWhite)
            MotorsportButton("متابعة • RESUME", onResume, Modifier.fillMaxWidth(), Icons.Filled.PlayArrow, CrimsonPrimary, true, "resume_button")
            MotorsportButton("إعادة السباق", onRestart, Modifier.fillMaxWidth(), Icons.Filled.Refresh, NeonCyan, false, "restart_button")
            MotorsportButton("القائمة الرئيسية", onMainMenu, Modifier.fillMaxWidth(), Icons.Filled.Home, SilverMuted, false, "menu_button")
        }
    }
}

@Composable
fun FinishResultsOverlay(
    hud: RaceHudSnapshot,
    onRestart: () -> Unit,
    onGarage: () -> Unit,
    onMainMenu: () -> Unit
) {
    val isWin = hud.position == 1
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack.copy(alpha = 0.80f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .background(GlassDark, RoundedCornerShape(16.dp))
                .border(1.5.dp, if (isWin) DriftGold else CrimsonPrimary, RoundedCornerShape(16.dp))
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.EmojiEvents, contentDescription = "Trophy", tint = if (isWin) DriftGold else NeonCyan, modifier = Modifier.size(30.dp))
                Text(
                    text = if (isWin) "المركز الأول • VICTORY!" else "المركز #${hud.position} • FINISHED",
                    style = MaterialTheme.typography.titleLarge,
                    color = if (isWin) DriftGold else CrispWhite
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatChip("الزمن", formatTime(hud.raceTimeSec), NeonCyan)
                StatChip("أقصى سرعة", "${hud.topSpeedKmh} KM/H", CrispWhite)
                StatChip("انجراف", "${hud.totalDriftScore}", DriftGold)
                StatChip("نقاط", "+${hud.pointsEarned}", EmeraldReady)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                hud.results.forEach { entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "#${entry.rank}  ${entry.name}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (entry.isPlayer) FontWeight.Bold else FontWeight.Normal,
                            color = if (entry.isPlayer) NeonCyan else CrispWhite
                        )
                        Text(
                            formatTime(entry.finishTimeSec),
                            style = MaterialTheme.typography.labelSmall,
                            color = SilverMuted
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MotorsportButton("إعادة", onRestart, Modifier.weight(1f), Icons.Filled.Refresh, CrimsonPrimary, true, "finish_retry")
                MotorsportButton("GARAGE", onGarage, Modifier.weight(1f), null, NeonCyan, false, "finish_garage")
                MotorsportButton("الرئيسية", onMainMenu, Modifier.weight(1f), Icons.Filled.Home, SilverMuted, false, "finish_menu")
            }
        }
    }
}

@Composable
private fun StatChip(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = SilverMuted)
        Text(value, fontFamily = OrbitronFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = color)
    }
}

@Composable
fun RotateToLandscapeOverlay() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack.copy(alpha = 0.96f))
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(
                imageVector = Icons.Filled.ScreenRotation,
                contentDescription = "Rotate phone to landscape",
                tint = CrimsonPrimary,
                modifier = Modifier.size(64.dp)
            )
            Text(
                text = "يرجى تدوير الهاتف للوضع الأفقي",
                style = MaterialTheme.typography.headlineMedium,
                color = CrispWhite,
                textAlign = TextAlign.Center
            )
            Text(
                text = "NEGM RACING مصممة للعمل بملء الشاشة في الوضع الأفقي (Landscape) للحصول على أفضل تحكم ورؤية.",
                style = MaterialTheme.typography.bodyLarge,
                color = SilverMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}
