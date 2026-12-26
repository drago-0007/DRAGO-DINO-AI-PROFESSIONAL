package com.example.dragodino.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.dragodino.core.CapabilityStatus
import com.example.dragodino.core.EngineState
import com.example.ui.theme.DragoBorderSubtle
import com.example.ui.theme.DragoSurface
import com.example.ui.theme.DragoSurfaceElevated
import com.example.ui.theme.DragoTextMuted
import com.example.ui.theme.DragoTextSecondary
import com.example.ui.theme.DragoVoid
import com.example.ui.theme.NeonAmber
import com.example.ui.theme.NeonAmberContainer
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonGreenContainer
import com.example.ui.theme.NeonRed
import com.example.ui.theme.NeonRedContainer

/**
 * Lightweight obsidian backdrop with subtle scanlines and top radial accent glow.
 * Drawn efficiently inside drawBehind with zero bitmap allocations.
 */
@Composable
fun NeonScanlineBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.tertiary
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DragoVoid)
            .drawBehind {
                // Soft top ambient glow
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.08f),
                            secondary.copy(alpha = 0.03f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.78f, size.height * 0.05f),
                        radius = size.maxDimension * 0.65f
                    )
                )
                // Fine horizontal scanlines
                val lineSpacing = 6.dp.toPx()
                val lineColor = accent.copy(alpha = 0.022f)
                var y = 0f
                while (y < size.height) {
                    drawLine(
                        color = lineColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                    y += lineSpacing
                }
            }
    ) {
        content()
    }
}

/**
 * Clean futuristic panel with restrained glowing border and optional accent header edge.
 */
@Composable
fun NeonPanel(
    modifier: Modifier = Modifier,
    borderColor: Color = DragoBorderSubtle,
    backgroundColor: Color = DragoSurface,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = backgroundColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(14.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
            )
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        trailing?.invoke()
    }
}

@Composable
fun StatusPill(
    status: CapabilityStatus,
    modifier: Modifier = Modifier,
    labelOverride: String? = null
) {
    val (fg, bg) = when (status) {
        CapabilityStatus.READY, CapabilityStatus.RUNNING -> NeonGreen to NeonGreenContainer
        CapabilityStatus.CHECKING, CapabilityStatus.PAUSED -> NeonAmber to NeonAmberContainer
        CapabilityStatus.PERMISSION_REQUIRED -> MaterialTheme.colorScheme.primary to
            MaterialTheme.colorScheme.primaryContainer
        CapabilityStatus.ERROR -> NeonRed to NeonRedContainer
        CapabilityStatus.UNAVAILABLE, CapabilityStatus.UNSUPPORTED -> DragoTextSecondary to DragoSurfaceElevated
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(fg, CircleShape)
        )
        Text(
            text = labelOverride ?: status.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EngineStateBadge(state: EngineState, modifier: Modifier = Modifier) {
    val (label, color, bg) = when (state) {
        EngineState.IDLE -> Triple("IDLE", DragoTextSecondary, DragoSurfaceElevated)
        EngineState.INITIALIZING -> Triple("INIT", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
        EngineState.CALIBRATING -> Triple("CALIBRATING", NeonAmber, NeonAmberContainer)
        EngineState.WAITING_FOR_GAME -> Triple("WAITING", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
        EngineState.PLAYING -> Triple("RUNNING", NeonGreen, NeonGreenContainer)
        EngineState.PAUSED -> Triple("PAUSED", NeonAmber, NeonAmberContainer)
        EngineState.GAME_OVER -> Triple("GAME OVER", NeonRed, NeonRedContainer)
        EngineState.RESTARTING -> Triple("RESTARTING", NeonAmber, NeonAmberContainer)
        EngineState.STOPPING -> Triple("STOPPING", NeonRed, NeonRedContainer)
        EngineState.ERROR -> Triple("ERROR", NeonRed, NeonRedContainer)
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(color, CircleShape)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = color,
            maxLines = 1
        )
    }
}

@Composable
fun TelemetryTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    subtitle: String? = null
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(DragoSurfaceElevated)
            .border(1.dp, DragoBorderSubtle.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = DragoTextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = DragoTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
