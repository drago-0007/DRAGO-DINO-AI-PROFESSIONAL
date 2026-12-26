package com.example.dragodino.core

/**
 * Validated operational state machine states for DRAGO DINO AI automation.
 */
enum class EngineState {
    IDLE,
    INITIALIZING,
    CALIBRATING,
    WAITING_FOR_GAME,
    PLAYING,
    PAUSED,
    GAME_OVER,
    RESTARTING,
    STOPPING,
    ERROR
}

/**
 * Independent capability readiness status displayed in UI.
 * Never report READY unless real runtime verification has succeeded.
 */
enum class CapabilityStatus(val label: String) {
    READY("READY"),
    PERMISSION_REQUIRED("PERMISSION REQUIRED"),
    CHECKING("CHECKING"),
    UNAVAILABLE("UNAVAILABLE"),
    UNSUPPORTED("UNSUPPORTED"),
    RUNNING("RUNNING"),
    PAUSED("PAUSED"),
    ERROR("ERROR")
}

/**
 * Explicit lifecycle state of DinoAccessibilityService for honest UI reporting.
 */
enum class AccessibilityLinkState(val label: String) {
    PERMISSION_REQUIRED("PERMISSION REQUIRED"),
    CONNECTING("CONNECTING"),
    CONNECTED("CONNECTED"),
    DISCONNECTED("DISCONNECTED"),
    UNAVAILABLE("UNAVAILABLE"),
    ERROR("ERROR")
}

enum class AppThemePreset(val id: String, val displayName: String, val tagline: String) {
    CYBER_CYAN("cyber_cyan", "Cyber Cyan", "Neon cyan & electric blue"),
    ELECTRIC_BLUE("electric_blue", "Electric Blue", "Ice azure & deep indigo"),
    PLASMA_PURPLE("plasma_purple", "Plasma Purple", "Ultraviolet & crisp cyan");

    companion object {
        fun fromId(id: String?): AppThemePreset =
            entries.firstOrNull { it.id == id } ?: CYBER_CYAN
    }
}

enum class PerformanceMode(
    val id: String,
    val displayName: String,
    val targetFps: Int,
    val minFrameIntervalMs: Long,
    val sampleWidth: Int
) {
    BATTERY_SAVER("battery_saver", "Eco (12 FPS)", 12, 83L, 240),
    BALANCED("balanced", "Balanced (20 FPS)", 20, 50L, 320),
    PRECISION("precision", "Precision (30 FPS)", 30, 33L, 400);

    companion object {
        fun fromId(id: String?): PerformanceMode =
            entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

enum class StartupStepState {
    PENDING,
    ACTIVE,
    PASSED,
    FAILED,
    SKIPPED
}

data class StartupStepItem(
    val index: Int,
    val title: String,
    val state: StartupStepState = StartupStepState.PENDING,
    val detail: String = ""
)

enum class LogSeverity {
    INFO,
    SUCCESS,
    WARN,
    ERROR
}

data class DiagnosticLogEntry(
    val id: Long,
    val timestampMs: Long,
    val severity: LogSeverity,
    val tag: String,
    val message: String
)

data class ChromeCheckResult(
    val isInstalled: Boolean,
    val packageName: String?,
    val versionName: String?,
    val canAttemptDirectDinoIntent: Boolean,
    val statusMessage: String
)

data class CapabilitySnapshot(
    val accessibilityStatus: CapabilityStatus = CapabilityStatus.PERMISSION_REQUIRED,
    val accessibilityLinkState: AccessibilityLinkState = AccessibilityLinkState.PERMISSION_REQUIRED,
    val accessibilityDetail: String = "Accessibility service disabled",
    val captureStatus: CapabilityStatus = CapabilityStatus.PERMISSION_REQUIRED,
    val captureDetail: String = "MediaProjection consent required per session",
    val notificationStatus: CapabilityStatus = CapabilityStatus.READY,
    val notificationDetail: String = "Notifications allowed",
    val chromeStatus: CapabilityStatus = CapabilityStatus.CHECKING,
    val chromeDetail: String = "Checking Google Chrome installation...",
    val chromePackageName: String? = null,
    val chromeVersionName: String? = null,
    val duckingStatus: CapabilityStatus = CapabilityStatus.UNSUPPORTED,
    val duckingDetail: String = "Android Chrome touch UI has no duck gesture"
)

data class PerformanceSnapshot(
    val hasLiveMetrics: Boolean = false,
    val captureFps: Float? = null,
    val avgProcessingMs: Float? = null,
    val lastProcessingMs: Float? = null,
    val captureToDetectionLatencyMs: Float? = null,
    val detectionToGestureLatencyMs: Float? = null,
    val droppedFrames: Long = 0L,
    val processedFrames: Long = 0L,
    val errorCount: Long = 0L,
    val usedMemoryMb: Float? = null,
    val maxMemoryMb: Float? = null,
    val thermalStatusLabel: String = "Unavailable",
    val isThrottled: Boolean = false
)

data class LiveGameSnapshot(
    val gameDetected: Boolean = false,
    val isDayMode: Boolean? = null,
    val detectionConfidence: Float = 0f,
    val score: Int? = null,
    val scoreConfidence: Float = 0f,
    val obstacleDistanceNorm: Float? = null,
    val obstacleType: String = "None",
    val approachSpeedNormPerSec: Float? = null,
    val isGameOver: Boolean = false,
    val isRestartVisible: Boolean = false,
    val chromeInForeground: Boolean = false,
    val jumpCount: Int = 0,
    val restartAttempts: Int = 0,
    val sessionDurationMs: Long = 0L,
    val lastDecisionReason: String = "Idle — awaiting START DINO"
)

data class AppSettings(
    val themePreset: AppThemePreset = AppThemePreset.CYBER_CYAN,
    val soundEnabled: Boolean = true,
    val hapticEnabled: Boolean = true,
    val autoRestartEnabled: Boolean = false,
    val performanceMode: PerformanceMode = PerformanceMode.BALANCED
)
