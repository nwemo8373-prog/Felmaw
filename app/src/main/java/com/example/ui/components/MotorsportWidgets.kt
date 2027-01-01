package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BorderSteel
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.CrimsonDark
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.DriftGold
import com.example.ui.theme.ElevatedPanel
import com.example.ui.theme.GlassDark
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.SilverMuted

/**
 * Sharp angled parallelogram shape giving NEGM RACING a distinct luxury motorsport silhouette.
 */
fun angledShape(slantPx: Float = 22f) = GenericShape { size, _ ->
    val s = slantPx.coerceAtMost(size.width * 0.25f)
    moveTo(s, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width - s, size.height)
    lineTo(0f, size.height)
    close()
}

@Composable
fun MotorsportButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Color = CrimsonPrimary,
    filled: Boolean = true,
    testTag: String = ""
) {
    val shape = RoundedCornerShape(8.dp)
    val bgBrush = if (filled) {
        Brush.horizontalGradient(listOf(accent, if (accent == CrimsonPrimary) CrimsonBright else accent.copy(alpha = 0.85f)))
    } else {
        Brush.horizontalGradient(listOf(GlassDark, ElevatedPanel.copy(alpha = 0.85f)))
    }
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(bgBrush)
            .border(BorderStroke(1.2.dp, if (filled) accent.copy(alpha = 0.9f) else BorderSteel), shape)
            .clickable(onClick = onClick)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
        color = Color.Transparent,
        shape = shape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = text,
                    tint = if (filled && accent != NeonCyan && accent != DriftGold) CrispWhite else if (filled) Color.Black else accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = if (filled && accent != NeonCyan && accent != DriftGold) CrispWhite else if (filled) Color.Black else CrispWhite,
                maxLines = 1
            )
        }
    }
}

@Composable
fun ScreenTopBar(
    title: String,
    subtitle: String? = null,
    points: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .background(GlassDark, RoundedCornerShape(10.dp))
                    .border(1.dp, BorderSteel, RoundedCornerShape(10.dp))
                    .testTag("back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = CrispWhite
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = CrispWhite
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverMuted
                    )
                }
            }
        }
        PointsBadge(points = points)
    }
}

@Composable
fun PointsBadge(points: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .background(GlassDark, RoundedCornerShape(20.dp))
            .border(1.dp, DriftGold.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.Stars,
            contentDescription = "Points",
            tint = DriftGold,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "$points PTS",
            fontFamily = OrbitronFamily,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelLarge,
            color = DriftGold
        )
    }
}

@Composable
fun SpecBar(
    label: String,
    value: Float,
    accent: Color = CrimsonPrimary,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = SilverMuted)
            Text(
                text = "${(value * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = CrispWhite
            )
        }
        Spacer(Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.12f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(value.coerceIn(0.05f, 1f))
                    .height(6.dp)
                    .background(Brush.horizontalGradient(listOf(CrimsonDark, accent)))
            )
        }
    }
}

@Composable
fun SelectPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    accent: Color = CrimsonPrimary,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.22f) else GlassDark)
            .border(1.2.dp, if (selected) accent else BorderSteel, shape)
            .clickable(onClick = onClick),
        color = Color.Transparent,
        shape = shape
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) CrispWhite else SilverMuted,
                maxLines = 1
            )
        }
    }
}
