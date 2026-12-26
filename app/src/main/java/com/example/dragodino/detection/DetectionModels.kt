package com.example.dragodino.detection

/**
 * Compact pure-Kotlin grayscale luminance grid representing a downsampled screen capture frame.
 * Kept Android-free for fast, deterministic JVM unit testing.
 */
class LumaFrame(
    val width: Int,
    val height: Int,
    val pixels: ByteArray,
    val timestampMs: Long = System.currentTimeMillis()
) {
    init {
        require(width > 0 && height > 0) { "Frame dimensions must be positive" }
        require(pixels.size >= width * height) {
            "Pixel buffer too small: ${pixels.size} < ${width * height}"
        }
    }

    fun lumaAt(x: Int, y: Int): Int {
        if (x < 0 || x >= width || y < 0 || y >= height) return 0
        return pixels[y * width + x].toInt() and 0xFF
    }
}

enum class FrameThemeMode {
    DAY,
    NIGHT
}

enum class ObstacleKind {
    NONE,
    CACTUS_GROUND,
    BIRD_ELEVATED,
    UNKNOWN
}

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

data class ObstacleDetection(
    val kind: ObstacleKind,
    val bounds: NormalizedRect,
    val distanceFromDinoNorm: Float,
    val widthNorm: Float,
    val clearanceAboveGroundNorm: Float,
    val confidence: Float
) {
    val signature: String
        get() = "${kind.name}_${(widthNorm * 100).toInt()}"
}

sealed interface ScoreReading {
    data object Unavailable : ScoreReading
    data class Verified(val score: Int, val confidence: Float) : ScoreReading
}

data class CalibrationState(
    val isCalibrated: Boolean = false,
    val themeMode: FrameThemeMode = FrameThemeMode.DAY,
    val backgroundLuma: Int = 247,
    val playfieldTopY: Int = 0,
    val playfieldBottomY: Int = 0,
    val groundY: Int = 0,
    val dinoBounds: NormalizedRect? = null,
    val dinoRightX: Int = 0,
    val confidence: Float = 0f
)

data class DetectionResult(
    val timestampMs: Long,
    val frameWidth: Int,
    val frameHeight: Int,
    val gameDetected: Boolean,
    val calibration: CalibrationState,
    val nearestObstacle: ObstacleDetection?,
    val approachSpeedNormPerSec: Float?,
    val isGameOver: Boolean,
    val isRestartVisible: Boolean,
    val restartTapNormX: Float?,
    val restartTapNormY: Float?,
    val isWaitingToStart: Boolean,
    val scoreReading: ScoreReading,
    val overallConfidence: Float,
    val diagnosticNote: String
)
