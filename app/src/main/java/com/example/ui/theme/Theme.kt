package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.dragodino.core.AppThemePreset

private fun buildPresetScheme(preset: AppThemePreset): ColorScheme {
    val (primary, secondary, tertiary, primaryContainer) = when (preset) {
        AppThemePreset.CYBER_CYAN -> Quad(
            CyberCyanPrimary, CyberCyanSecondary, CyberCyanTertiary, CyberCyanContainer
        )
        AppThemePreset.ELECTRIC_BLUE -> Quad(
            ElectricBluePrimary, ElectricBlueSecondary, ElectricBlueTertiary, ElectricBlueContainer
        )
        AppThemePreset.PLASMA_PURPLE -> Quad(
            PlasmaPurplePrimary, PlasmaPurpleSecondary, PlasmaPurpleTertiary, PlasmaPurpleContainer
        )
    }

    return darkColorScheme(
        primary = primary,
        onPrimary = DragoVoid,
        primaryContainer = primaryContainer,
        onPrimaryContainer = primary,
        secondary = secondary,
        onSecondary = DragoVoid,
        secondaryContainer = DragoSurfaceHighlight,
        onSecondaryContainer = DragoTextPrimary,
        tertiary = tertiary,
        onTertiary = DragoVoid,
        background = DragoVoid,
        onBackground = DragoTextPrimary,
        surface = DragoSurface,
        onSurface = DragoTextPrimary,
        surfaceVariant = DragoSurfaceElevated,
        onSurfaceVariant = DragoTextSecondary,
        surfaceContainerLowest = DragoVoid,
        surfaceContainerLow = DragoSurface,
        surfaceContainer = DragoSurfaceElevated,
        surfaceContainerHigh = DragoSurfaceHighlight,
        outline = DragoBorderSubtle,
        outlineVariant = DragoBorderSubtle.copy(alpha = 0.55f),
        error = NeonRed,
        onError = DragoTextPrimary,
        errorContainer = NeonRedContainer,
        onErrorContainer = NeonRed
    )
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

val DragoShapes = Shapes(
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp)
)

@Composable
fun DragoDinoTheme(
    preset: AppThemePreset = AppThemePreset.CYBER_CYAN,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = buildPresetScheme(preset),
        typography = Typography,
        shapes = DragoShapes,
        content = content
    )
}
