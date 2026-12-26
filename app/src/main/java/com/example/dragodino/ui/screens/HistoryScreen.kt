package com.example.dragodino.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dragodino.storage.SessionEntity
import com.example.dragodino.ui.components.NeonPanel
import com.example.dragodino.ui.components.SectionHeader
import com.example.dragodino.ui.components.TelemetryTile
import com.example.ui.theme.DragoBorderSubtle
import com.example.ui.theme.DragoSurfaceElevated
import com.example.ui.theme.DragoTextMuted
import com.example.ui.theme.DragoTextSecondary
import com.example.ui.theme.NeonAmber
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    sessions: List<SessionEntity>,
    personalBestScore: Int?,
    onDeleteSession: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val verifiedCount = remember(sessions) { sessions.count { it.finalScore != null } }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                NeonPanel(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)) {
                    SectionHeader(title = "LOCAL SESSION RECORDS", icon = Icons.Default.EmojiEvents)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryTile(
                            label = "PERSONAL BEST",
                            value = personalBestScore?.toString() ?: "--",
                            valueColor = if (personalBestScore != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                DragoTextSecondary
                            },
                            subtitle = "Verified scores only",
                            modifier = Modifier.weight(1.2f)
                        )
                        TelemetryTile(
                            label = "SESSIONS",
                            value = sessions.size.toString(),
                            modifier = Modifier.weight(0.75f)
                        )
                        TelemetryTile(
                            label = "VERIFIED",
                            value = verifiedCount.toString(),
                            valueColor = if (verifiedCount > 0) NeonGreen else DragoTextSecondary,
                            modifier = Modifier.weight(0.75f)
                        )
                    }
                }
            }

            if (sessions.isEmpty()) {
                item {
                    EmptyHistoryCard()
                }
            } else {
                items(items = sessions, key = { it.id }) { session ->
                    SessionHistoryCard(
                        session = session,
                        onDelete = { onDeleteSession(session.id) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun EmptyHistoryCard() {
    NeonPanel {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 28.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = "NO REAL SESSIONS RECORDED",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Run START DINO against the real Google Chrome Dino Game. Only genuine local sessions and high-confidence scores are stored here — never sample data.",
                style = MaterialTheme.typography.bodyMedium,
                color = DragoTextSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SessionHistoryCard(
    session: SessionEntity,
    onDelete: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy · HH:mm", Locale.US) }
    val statusColor = when {
        session.completionStatus.contains("Fail", ignoreCase = true) ||
            session.completionStatus.contains("Error", ignoreCase = true) -> NeonRed
        session.completionStatus.contains("Emergency", ignoreCase = true) ||
            session.completionStatus.contains("revoked", ignoreCase = true) -> NeonAmber
        else -> NeonGreen
    }

    NeonPanel {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = dateFormat.format(Date(session.startedAtMs)),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = session.completionStatus.uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(statusColor.copy(alpha = 0.14f))
                            .border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    if (session.autoRestartEnabled) {
                        Text(
                            text = "AUTO-RESTART",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_session_${session.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = stringResource(R.string.cd_delete_session),
                    tint = DragoTextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TelemetryTile(
                label = "SCORE",
                value = session.finalScore?.toString()
                    ?: stringResource(R.string.score_unavailable),
                valueColor = if (session.finalScore != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    DragoTextSecondary
                },
                modifier = Modifier.weight(1.2f)
            )
            TelemetryTile(
                label = "DURATION",
                value = formatDuration(session.durationMs),
                modifier = Modifier.weight(0.8f)
            )
            TelemetryTile(
                label = "JUMPS",
                value = session.jumpCount.toString(),
                modifier = Modifier.weight(0.7f)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(DragoSurfaceElevated)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "FPS: ${session.avgFps?.let { String.format(Locale.US, "%.1f", it) } ?: "--"}",
                style = MaterialTheme.typography.labelSmall,
                color = DragoTextSecondary
            )
            Text(
                text = "PROC: ${session.avgProcessingMs?.let { String.format(Locale.US, "%.1fms", it) } ?: "--"}",
                style = MaterialTheme.typography.labelSmall,
                color = DragoTextSecondary
            )
            Text(
                text = "DROPS: ${session.droppedFrames}",
                style = MaterialTheme.typography.labelSmall,
                color = DragoTextSecondary
            )
        }

        if (!session.errorSummary.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = session.errorSummary,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal),
                color = NeonRed
            )
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", min, sec)
}
