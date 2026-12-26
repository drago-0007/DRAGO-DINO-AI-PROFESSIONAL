package com.example.dragodino.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.dragodino.core.AppSettings
import com.example.dragodino.core.CapabilitySnapshot
import com.example.dragodino.core.CapabilityStatus
import com.example.dragodino.core.DiagnosticLogEntry
import com.example.dragodino.core.EngineState
import com.example.dragodino.core.LiveGameSnapshot
import com.example.dragodino.core.LogSeverity
import com.example.dragodino.core.PerformanceSnapshot
import com.example.dragodino.core.StartupStepItem
import com.example.dragodino.core.StartupStepState
import com.example.dragodino.ui.components.EngineStateBadge
import com.example.dragodino.ui.components.NeonPanel
import com.example.dragodino.ui.components.SectionHeader
import com.example.dragodino.ui.components.StatusPill
import com.example.dragodino.ui.components.TelemetryTile
import com.example.ui.theme.DragoBorderSubtle
import com.example.ui.theme.DragoSurfaceElevated
import com.example.ui.theme.DragoTextMuted
import com.example.ui.theme.DragoTextSecondary
import com.example.ui.theme.DragoVoid
import com.example.ui.theme.NeonAmber
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonRed
import com.example.ui.theme.NeonRedContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    engineState: EngineState,
    isCaptureRunning: Boolean,
    capabilities: CapabilitySnapshot,
    settings: AppSettings,
    liveGame: LiveGameSnapshot,
    performance: PerformanceSnapshot,
    startupSteps: List<StartupStepItem>,
    logs: List<DiagnosticLogEntry>,
    lastError: String?,
    onStartDino: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEmergencyStop: () -> Unit,
    onRefresh: () -> Unit,
    onOpenChrome: () -> Unit,
    onCopyUrl: () -> Unit,
    onEnableAccessibility: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showPipeline by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                BrandHeroCard(
                    engineState = engineState,
                    autoRestartEnabled = settings.autoRestartEnabled,
                    onRefresh = onRefresh
                )
            }

            if (!lastError.isNullOrBlank()) {
                item {
                    ErrorAlertBanner(message = lastError, onDismiss = onDismissError)
                }
            }

            item {
                PrimaryControlDeck(
                    engineState = engineState,
                    isCaptureRunning = isCaptureRunning,
                    onStartDino = onStartDino,
                    onPause = onPause,
                    onResume = onResume,
                    onEmergencyStop = onEmergencyStop
                )
            }

            item {
                ReadinessPanel(
                    capabilities = capabilities,
                    onOpenChrome = onOpenChrome,
                    onCopyUrl = onCopyUrl,
                    onEnableAccessibility = onEnableAccessibility
                )
            }

            item {
                LiveDetectionPanel(
                    liveGame = liveGame,
                    engineState = engineState,
                    autoRestartEnabled = settings.autoRestartEnabled
                )
            }

            item {
                PerformanceTelemetryPanel(performance = performance)
            }

            item {
                StartupPipelinePanel(
                    steps = startupSteps,
                    expanded = showPipeline || engineState == EngineState.INITIALIZING ||
                        engineState == EngineState.CALIBRATING,
                    onToggle = { showPipeline = !showPipeline }
                )
            }

            if (logs.isNotEmpty()) {
                item {
                    DiagnosticLogPanel(logs = logs.take(6))
                }
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun BrandHeroCard(
    engineState: EngineState,
    autoRestartEnabled: Boolean,
    onRefresh: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val previewBanner = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_drago_banner_1798283157432)
    } else {
        null
    }
    val previewIcon = if (LocalInspectionMode.current) {
        painterResource(R.drawable.drago_dino_icon_1798283157767)
    } else {
        null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 148.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .background(DragoVoid)
    ) {
        AsyncImage(
            model = R.drawable.img_drago_banner_1798283157432,
            contentDescription = stringResource(R.string.cd_banner_art),
            placeholder = previewBanner,
            error = previewBanner,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // Contrast scrim so text remains razor-sharp over the wireframe ridge
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to DragoVoid.copy(alpha = 0.96f),
                        0.58f to DragoVoid.copy(alpha = 0.78f),
                        1.0f to DragoVoid.copy(alpha = 0.25f)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AsyncImage(
                        model = R.drawable.drago_dino_icon_1798283157767,
                        contentDescription = stringResource(R.string.cd_brand_icon),
                        placeholder = previewIcon,
                        error = previewIcon,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                    )
                    Column(modifier = Modifier.weight(1f, fill = false)) {
                        Text(
                            text = stringResource(R.string.brand_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "TARGET: chrome://dino",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("refresh_status_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.cd_refresh_status),
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EngineStateBadge(state = engineState)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(DragoSurfaceElevated.copy(alpha = 0.9f))
                        .border(
                            1.dp,
                            if (autoRestartEnabled) NeonGreen.copy(alpha = 0.55f) else DragoBorderSubtle,
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Autorenew,
                        contentDescription = null,
                        tint = if (autoRestartEnabled) NeonGreen else DragoTextMuted,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (autoRestartEnabled) "AUTO RESTART ON" else "AUTO RESTART OFF",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (autoRestartEnabled) NeonGreen else DragoTextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorAlertBanner(message: String, onDismiss: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = NeonRedContainer,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, NeonRed.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = NeonRed,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dismiss_error_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Cancel,
                    contentDescription = stringResource(R.string.action_dismiss),
                    tint = NeonRed,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun PrimaryControlDeck(
    engineState: EngineState,
    isCaptureRunning: Boolean,
    onStartDino: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEmergencyStop: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    NeonPanel(borderColor = accent.copy(alpha = 0.35f)) {
        if (!isCaptureRunning) {
            Button(
                onClick = onStartDino,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag("start_dino_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = DragoVoid
                )
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_start_dino),
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onEmergencyStop,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("emergency_stop_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, NeonRed.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonRed)
            ) {
                Icon(
                    imageVector = Icons.Default.Stop,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.action_emergency_stop),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val isPaused = engineState == EngineState.PAUSED
                Button(
                    onClick = if (isPaused) onResume else onPause,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("pause_resume_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isPaused) NeonGreen else NeonAmber,
                        contentColor = DragoVoid
                    )
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (isPaused) R.string.action_resume else R.string.action_pause
                        ),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Button(
                    onClick = onEmergencyStop,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("emergency_stop_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonRed,
                        contentColor = DragoVoid
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "STOP",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun ReadinessPanel(
    capabilities: CapabilitySnapshot,
    onOpenChrome: () -> Unit,
    onCopyUrl: () -> Unit,
    onEnableAccessibility: () -> Unit
) {
    NeonPanel {
        SectionHeader(title = "SYSTEM READINESS", icon = Icons.Default.Security)
        Spacer(modifier = Modifier.height(12.dp))

        CapabilityRow(
            icon = Icons.AutoMirrored.Filled.OpenInNew,
            title = "Chrome Dino (Original)",
            detail = capabilities.chromeDetail,
            status = capabilities.chromeStatus
        )
        Spacer(modifier = Modifier.height(8.dp))
        CapabilityRow(
            icon = Icons.Outlined.AccessibilityNew,
            title = "Accessibility Service",
            detail = capabilities.accessibilityDetail,
            status = capabilities.accessibilityStatus,
            labelOverride = capabilities.accessibilityLinkState.label
        )
        Spacer(modifier = Modifier.height(8.dp))
        CapabilityRow(
            icon = Icons.Default.Videocam,
            title = "Screen Capture (MediaProjection)",
            detail = capabilities.captureDetail,
            status = capabilities.captureStatus
        )
        Spacer(modifier = Modifier.height(8.dp))
        CapabilityRow(
            icon = Icons.Default.Radar,
            title = "Bird Ducking Gesture",
            detail = capabilities.duckingDetail,
            status = capabilities.duckingStatus
        )

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (capabilities.accessibilityStatus != CapabilityStatus.READY) {
                OutlinedButton(
                    onClick = onEnableAccessibility,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("home_enable_accessibility_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = "ACCESSIBILITY",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            OutlinedButton(
                onClick = onOpenChrome,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("home_open_chrome_button"),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, DragoBorderSubtle)
            ) {
                Text(
                    text = "OPEN CHROME",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onCopyUrl,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, DragoBorderSubtle, RoundedCornerShape(10.dp))
                    .testTag("copy_dino_url_button")
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = stringResource(R.string.action_copy_url),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun CapabilityRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    status: CapabilityStatus,
    labelOverride: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(DragoSurfaceElevated)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = DragoTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        StatusPill(status = status, labelOverride = labelOverride)
    }
}

@Composable
private fun LiveDetectionPanel(
    liveGame: LiveGameSnapshot,
    engineState: EngineState,
    autoRestartEnabled: Boolean
) {
    NeonPanel {
        SectionHeader(
            title = "LIVE GAME STATE",
            icon = Icons.Default.Radar,
            trailing = {
                Text(
                    text = if (liveGame.chromeInForeground) "CHROME ACTIVE" else "CHROME INACTIVE",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (liveGame.chromeInForeground) NeonGreen else DragoTextMuted
                )
            }
        )
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val scoreText = liveGame.score?.toString()
                ?: stringResource(R.string.score_unavailable)
            TelemetryTile(
                label = "VISIBLE SCORE",
                value = scoreText,
                valueColor = if (liveGame.score != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    DragoTextSecondary
                },
                subtitle = if (liveGame.score != null) {
                    "Conf ${(liveGame.scoreConfidence * 100).toInt()}%"
                } else {
                    "OCR local only"
                },
                modifier = Modifier.weight(1.2f)
            )
            TelemetryTile(
                label = "DINO DETECTED",
                value = when {
                    liveGame.gameDetected -> "YES (${(liveGame.detectionConfidence * 100).toInt()}%)"
                    engineState == EngineState.IDLE -> "--"
                    else -> "NO"
                },
                valueColor = if (liveGame.gameDetected) NeonGreen else DragoTextSecondary,
                subtitle = when (liveGame.isDayMode) {
                    true -> "Day polarity"
                    false -> "Night polarity"
                    null -> "Auto polarity"
                },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TelemetryTile(
                label = "OBSTACLE",
                value = if (liveGame.obstacleDistanceNorm != null) {
                    "${liveGame.obstacleType.replace('_', ' ')} (${(liveGame.obstacleDistanceNorm * 100).toInt()}%)"
                } else {
                    "None"
                },
                modifier = Modifier.weight(1.2f)
            )
            TelemetryTile(
                label = "JUMPS SENT",
                value = liveGame.jumpCount.toString(),
                valueColor = MaterialTheme.colorScheme.secondary,
                subtitle = if (autoRestartEnabled) "Restart: ${liveGame.restartAttempts}" else "Auto Restart OFF",
                modifier = Modifier.weight(0.8f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "> ${liveGame.lastDecisionReason}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PerformanceTelemetryPanel(performance: PerformanceSnapshot) {
    NeonPanel {
        SectionHeader(
            title = "REAL TELEMETRY",
            icon = Icons.Default.Memory,
            trailing = {
                Text(
                    text = if (performance.hasLiveMetrics) "LIVE" else "STANDBY",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (performance.hasLiveMetrics) NeonGreen else DragoTextMuted
                )
            }
        )
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TelemetryTile(
                label = "CAPTURE FPS",
                value = performance.captureFps?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                modifier = Modifier.weight(1f)
            )
            TelemetryTile(
                label = "DETECT MS",
                value = performance.avgProcessingMs?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                modifier = Modifier.weight(1f)
            )
            TelemetryTile(
                label = "LATENCY MS",
                value = performance.captureToDetectionLatencyMs?.let {
                    String.format(Locale.US, "%.0f", it)
                } ?: "--",
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TelemetryTile(
                label = "DROPPED",
                value = if (performance.hasLiveMetrics) performance.droppedFrames.toString() else "--",
                modifier = Modifier.weight(1f)
            )
            TelemetryTile(
                label = "HEAP MB",
                value = performance.usedMemoryMb?.let { String.format(Locale.US, "%.0f", it) } ?: "--",
                subtitle = performance.maxMemoryMb?.let {
                    "of ${it.toInt()} MB"
                },
                modifier = Modifier.weight(1f)
            )
            TelemetryTile(
                label = "THERMAL",
                value = performance.thermalStatusLabel,
                valueColor = if (performance.isThrottled) NeonAmber else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StartupPipelinePanel(
    steps: List<StartupStepItem>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    NeonPanel {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClick = onToggle)
                .testTag("toggle_pipeline_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SectionHeader(title = "STARTUP CHECKLIST", icon = Icons.Default.CheckCircle)
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = DragoTextSecondary
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                steps.forEach { step ->
                    val dotColor = when (step.state) {
                        StartupStepState.PASSED -> NeonGreen
                        StartupStepState.ACTIVE -> MaterialTheme.colorScheme.primary
                        StartupStepState.FAILED -> NeonRed
                        StartupStepState.SKIPPED -> NeonAmber
                        StartupStepState.PENDING -> DragoTextMuted
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(dotColor, CircleShape)
                        )
                        Text(
                            text = "${step.index}. ${step.title}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (step.state == StartupStepState.PENDING) {
                                DragoTextSecondary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (step.detail.isNotBlank()) {
                            Text(
                                text = step.detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = dotColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 120.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticLogPanel(logs: List<DiagnosticLogEntry>) {
    val formatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    NeonPanel {
        SectionHeader(title = "EVENT LOG", icon = Icons.Default.Terminal)
        Spacer(modifier = Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            logs.forEach { entry ->
                val color = when (entry.severity) {
                    LogSeverity.SUCCESS -> NeonGreen
                    LogSeverity.WARN -> NeonAmber
                    LogSeverity.ERROR -> NeonRed
                    LogSeverity.INFO -> DragoTextSecondary
                }
                Text(
                    text = "[${formatter.format(Date(entry.timestampMs))}] ${entry.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = color,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
