package com.example.dragodino.ui.screens

import android.os.Build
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
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.dragodino.core.AppSettings
import com.example.dragodino.core.AppThemePreset
import com.example.dragodino.core.CapabilitySnapshot
import com.example.dragodino.core.CapabilityStatus
import com.example.dragodino.core.PerformanceMode
import com.example.dragodino.ui.components.NeonPanel
import com.example.dragodino.ui.components.SectionHeader
import com.example.dragodino.ui.components.StatusPill
import com.example.ui.theme.CyberCyanPrimary
import com.example.ui.theme.DragoBorderSubtle
import com.example.ui.theme.DragoSurface
import com.example.ui.theme.DragoSurfaceElevated
import com.example.ui.theme.DragoTextMuted
import com.example.ui.theme.DragoTextSecondary
import com.example.ui.theme.DragoVoid
import com.example.ui.theme.ElectricBluePrimary
import com.example.ui.theme.NeonRed
import com.example.ui.theme.PlasmaPurplePrimary

@Composable
fun SettingsScreen(
    settings: AppSettings,
    capabilities: CapabilitySnapshot,
    sessionCount: Int,
    onSelectTheme: (AppThemePreset) -> Unit,
    onToggleSound: (Boolean) -> Unit,
    onToggleHaptic: (Boolean) -> Unit,
    onToggleAutoRestart: (Boolean) -> Unit,
    onSelectPerformanceMode: (PerformanceMode) -> Unit,
    onEnableAccessibility: () -> Unit,
    onOpenNotifications: () -> Unit,
    onRequestNotificationsPermission: () -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearConfirm by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                NeonPanel {
                    SectionHeader(title = "THEME", icon = Icons.Default.Palette)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppThemePreset.entries.forEach { preset ->
                            val swatch = when (preset) {
                                AppThemePreset.CYBER_CYAN -> CyberCyanPrimary
                                AppThemePreset.ELECTRIC_BLUE -> ElectricBluePrimary
                                AppThemePreset.PLASMA_PURPLE -> PlasmaPurplePrimary
                            }
                            val selected = settings.themePreset == preset
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) swatch.copy(alpha = 0.14f) else DragoSurfaceElevated
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) swatch else DragoBorderSubtle,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onSelectTheme(preset) }
                                    .padding(10.dp)
                                    .testTag("theme_${preset.id}"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .background(swatch, CircleShape)
                                )
                                Text(
                                    text = preset.displayName.split(" ").first(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) swatch else DragoTextSecondary
                                )
                            }
                        }
                    }
                }
            }

            item {
                NeonPanel {
                    SectionHeader(title = "AUTOMATION CONTROLS", icon = Icons.Default.Autorenew)
                    Spacer(modifier = Modifier.height(8.dp))

                    SettingSwitchRow(
                        title = "Auto Restart",
                        subtitle = "Default OFF. Only taps restart after Game Over is confirmed across consecutive frames.",
                        checked = settings.autoRestartEnabled,
                        onCheckedChange = onToggleAutoRestart,
                        tag = "toggle_auto_restart"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingSwitchRow(
                        title = "Sound Feedback",
                        subtitle = "Local audio cues on start, emergency stop, and error alerts.",
                        checked = settings.soundEnabled,
                        onCheckedChange = onToggleSound,
                        tag = "toggle_sound"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingSwitchRow(
                        title = "Haptic Feedback",
                        subtitle = "Tactile pulse confirmation on primary automation controls.",
                        checked = settings.hapticEnabled,
                        onCheckedChange = onToggleHaptic,
                        tag = "toggle_haptic"
                    )
                }
            }

            item {
                NeonPanel {
                    SectionHeader(title = "DETECTION PERFORMANCE", icon = Icons.Default.Speed)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Controls real frame-sampling interval and grayscale grid width.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DragoTextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PerformanceMode.entries.forEach { mode ->
                            val selected = settings.performanceMode == mode
                            val accent = MaterialTheme.colorScheme.primary
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) accent.copy(alpha = 0.14f) else DragoSurfaceElevated
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) accent else DragoBorderSubtle,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onSelectPerformanceMode(mode) }
                                    .padding(vertical = 10.dp, horizontal = 6.dp)
                                    .testTag("perf_${mode.id}"),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "${mode.targetFps} FPS",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (selected) accent else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${mode.sampleWidth}px",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DragoTextSecondary
                                )
                            }
                        }
                    }
                }
            }

            item {
                NeonPanel {
                    SectionHeader(title = "PERMISSIONS & RECOVERY", icon = Icons.Default.Security)
                    Spacer(modifier = Modifier.height(10.dp))

                    PermissionShortcutRow(
                        title = "Accessibility Service",
                        status = capabilities.accessibilityStatus,
                        labelOverride = capabilities.accessibilityLinkState.label,
                        actionLabel = "OPEN",
                        onAction = onEnableAccessibility,
                        tag = "settings_accessibility_button"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    PermissionShortcutRow(
                        title = "Notifications",
                        status = capabilities.notificationStatus,
                        actionLabel = if (capabilities.notificationStatus == CapabilityStatus.READY) {
                            "SETTINGS"
                        } else {
                            "ALLOW"
                        },
                        onAction = {
                            if (capabilities.notificationStatus == CapabilityStatus.READY) {
                                onOpenNotifications()
                            } else {
                                onRequestNotificationsPermission()
                            }
                        },
                        tag = "settings_notifications_button"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    PermissionShortcutRow(
                        title = "Screen Capture (MediaProjection)",
                        status = capabilities.captureStatus,
                        actionLabel = "PER SESSION",
                        onAction = {},
                        enabled = false,
                        tag = "settings_capture_info"
                    )
                }
            }

            item {
                NeonPanel {
                    SectionHeader(title = "DATA & PRIVACY", icon = Icons.Default.DeleteForever)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "100% local on-device processing. Zero INTERNET permission, zero cloud uploads, zero accounts.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DragoTextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { showClearConfirm = true },
                        enabled = sessionCount > 0,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("clear_history_button"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (sessionCount > 0) NeonRed.copy(alpha = 0.7f) else DragoBorderSubtle
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonRed)
                    ) {
                        Text(
                            text = "${stringResource(R.string.action_clear_history)} ($sessionCount)",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            item {
                NeonPanel {
                    SectionHeader(title = "DIAGNOSTICS", icon = Icons.Default.Info)
                    Spacer(modifier = Modifier.height(10.dp))
                    DiagnosticLine("App Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    DiagnosticLine("Application ID", BuildConfig.APPLICATION_ID)
                    DiagnosticLine("Android OS", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    DiagnosticLine("Chrome Package", capabilities.chromePackageName ?: "Not installed")
                    DiagnosticLine("Score OCR", "Local 5x7 template matcher")
                    DiagnosticLine("Ducking Action", "Unsupported (Android touch UI)")
                    DiagnosticLine("Build Type", if (BuildConfig.DEBUG) "DEBUG (not production-signed)" else "RELEASE")
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = DragoSurface,
            title = {
                Text(
                    text = "Clear Local History?",
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            text = {
                Text(
                    text = "Permanently deletes all $sessionCount locally recorded session entries from Room storage.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DragoTextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearHistory()
                    },
                    modifier = Modifier.testTag("confirm_clear_history_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_confirm),
                        color = NeonRed
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = DragoTextSecondary
                    )
                }
            }
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(DragoSurfaceElevated)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = DragoTextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = DragoVoid,
                checkedTrackColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}

@Composable
private fun PermissionShortcutRow(
    title: String,
    status: CapabilityStatus,
    actionLabel: String,
    onAction: () -> Unit,
    tag: String,
    enabled: Boolean = true,
    labelOverride: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(DragoSurfaceElevated)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            StatusPill(status = status, labelOverride = labelOverride)
        }
        if (enabled) {
            TextButton(
                onClick = onAction,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(tag)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        } else {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelSmall,
                color = DragoTextMuted,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
private fun DiagnosticLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = DragoTextSecondary
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}
