package com.example.dragodino.decision

import com.example.dragodino.core.EngineState
import com.example.dragodino.detection.DetectionResult
import com.example.dragodino.detection.ObstacleDetection
import com.example.dragodino.detection.ObstacleKind

sealed interface DecisionAction {
    data class None(val reason: String) : DecisionAction
    data class Jump(
        val tapNormX: Float,
        val tapNormY: Float,
        val reason: String,
        val timeToImpactMs: Float?
    ) : DecisionAction

    data class TapRestart(
        val tapNormX: Float,
        val tapNormY: Float,
        val reason: String
    ) : DecisionAction

    data class AutoPause(val reason: String) : DecisionAction
    data class StopUncertain(val reason: String) : DecisionAction
}

data class DecisionConfig(
    val minDetectionConfidence: Float = 0.50f,
    val baseJumpCooldownMs: Long = 380L,
    val minJumpCooldownMs: Long = 240L,
    val targetLeadTimeMs: Float = 240f,
    val fallbackJumpDistanceNorm: Float = 0.22f,
    val maxStaleFrameMs: Long = 350L,
    val gameOverConfirmFrames: Int = 2,
    val maxRestartAttempts: Int = 3,
    val restartVerifyTimeoutMs: Long = 2_500L
)

/**
 * Pure-Kotlin smart jump & lifecycle decision engine.
 * Combines obstacle distance, measured approach velocity, pipeline latency, cooldowns,
 * duplicate suppression, and strict safety gating before issuing any gesture command.
 */
class JumpDecisionEngine(
    val stateMachine: DinoStateMachine = DinoStateMachine(),
    private val config: DecisionConfig = DecisionConfig()
) {
    private var lastJumpTimestampMs: Long = 0L
    private var lastJumpObstacleSignature: String? = null
    private var lastJumpObstacleDistNorm: Float = -1f
    private var gameOverConfirmStreak: Int = 0
    private var restartAttemptCount: Int = 0
    private var lastRestartTapMs: Long = 0L
    private var consecutiveUndetectedFrames: Int = 0

    val restartAttempts: Int get() = restartAttemptCount

    fun reset() {
        lastJumpTimestampMs = 0L
        lastJumpObstacleSignature = null
        lastJumpObstacleDistNorm = -1f
        gameOverConfirmStreak = 0
        restartAttemptCount = 0
        lastRestartTapMs = 0L
        consecutiveUndetectedFrames = 0
    }

    fun evaluate(
        detection: DetectionResult,
        nowMs: Long,
        chromeInForeground: Boolean,
        autoRestartEnabled: Boolean,
        estimatedPipelineLatencyMs: Float = 45f
    ): DecisionAction {
        val state = stateMachine.currentState

        // Safety rule 1: never send gestures when paused, idle, stopping, or errored.
        if (state == EngineState.IDLE || state == EngineState.PAUSED ||
            state == EngineState.STOPPING || state == EngineState.ERROR
        ) {
            return DecisionAction.None("Engine is ${state.name} — gestures blocked")
        }

        // Safety rule 2: immediately auto-pause if Chrome leaves the foreground.
        if (!chromeInForeground) {
            stateMachine.transitionTo(EngineState.PAUSED)
            return DecisionAction.AutoPause("Chrome left the foreground — paused for safety")
        }

        // Safety rule 3: stale/delayed frames must not trigger blind jumps.
        val frameAgeMs = (nowMs - detection.timestampMs).coerceAtLeast(0L)
        if (frameAgeMs > config.maxStaleFrameMs) {
            return DecisionAction.None("Frame stale (${frameAgeMs}ms) — awaiting fresh capture")
        }

        // Handle missing Dino detection safely.
        if (!detection.gameDetected || detection.overallConfidence < config.minDetectionConfidence) {
            consecutiveUndetectedFrames++
            if (consecutiveUndetectedFrames >= 10 && state == EngineState.PLAYING) {
                stateMachine.transitionTo(EngineState.WAITING_FOR_GAME)
                return DecisionAction.None("Lost Dino detection — waiting for original game")
            }
            return DecisionAction.None(detection.diagnosticNote)
        }
        consecutiveUndetectedFrames = 0

        // Handle Game Over detection and optional Auto Restart.
        if (detection.isGameOver) {
            gameOverConfirmStreak++
            if (gameOverConfirmStreak >= config.gameOverConfirmFrames) {
                if (state == EngineState.RESTARTING) {
                    val sinceRestart = nowMs - lastRestartTapMs
                    if (sinceRestart >= config.restartVerifyTimeoutMs) {
                        if (restartAttemptCount >= config.maxRestartAttempts) {
                            stateMachine.transitionTo(EngineState.PAUSED)
                            return DecisionAction.StopUncertain(
                                "Auto Restart stopped after $restartAttemptCount attempts (restart not confirmed)"
                            )
                        }
                        if (!detection.isRestartVisible) {
                            stateMachine.transitionTo(EngineState.PAUSED)
                            return DecisionAction.StopUncertain(
                                "Restart button uncertain — paused to avoid blind taps"
                            )
                        }
                        return triggerRestart(detection, nowMs)
                    }
                    return DecisionAction.None("Verifying restart took effect...")
                }

                stateMachine.transitionTo(EngineState.GAME_OVER)
                if (autoRestartEnabled && detection.isRestartVisible) {
                    if (restartAttemptCount >= config.maxRestartAttempts) {
                        return DecisionAction.None(
                            "Game Over — max Auto Restart attempts ($restartAttemptCount) reached"
                        )
                    }
                    return triggerRestart(detection, nowMs)
                }
                return DecisionAction.None(
                    if (autoRestartEnabled) {
                        "Game Over detected — restart button not confirmed"
                    } else {
                        "Game Over detected (Auto Restart is OFF)"
                    }
                )
            }
            return DecisionAction.None("Confirming Game Over ($gameOverConfirmStreak/${config.gameOverConfirmFrames})")
        } else {
            gameOverConfirmStreak = 0
        }

        // Transition out of RESTARTING / INITIALIZING / CALIBRATING / WAITING_FOR_GAME
        if (detection.isWaitingToStart) {
            stateMachine.transitionTo(EngineState.WAITING_FOR_GAME)
            return DecisionAction.None("Dino detected — tap Chrome Dino once or start run")
        }

        if (state == EngineState.RESTARTING || state == EngineState.GAME_OVER ||
            state == EngineState.INITIALIZING || state == EngineState.CALIBRATING ||
            state == EngineState.WAITING_FOR_GAME
        ) {
            val startingFreshRun = state == EngineState.RESTARTING || state == EngineState.GAME_OVER
            stateMachine.transitionTo(EngineState.PLAYING)
            if (startingFreshRun) {
                restartAttemptCount = 0
                lastJumpTimestampMs = 0L
                lastJumpObstacleSignature = null
                lastJumpObstacleDistNorm = -1f
            }
        }

        // Evaluate obstacle threat for jump timing
        val obstacle = detection.nearestObstacle
            ?: return DecisionAction.None("Clear corridor — no obstacle ahead")

        if (obstacle.confidence < config.minDetectionConfidence) {
            return DecisionAction.None(
                "Obstacle confidence too low (${(obstacle.confidence * 100).toInt()}%) — holding"
            )
        }

        // Honest limitation: Android Chrome Dino touch UI does not support ducking.
        // Do not pretend to duck under high-flying birds; only jump ground/low obstacles.
        if (obstacle.kind == ObstacleKind.BIRD_ELEVATED) {
            return DecisionAction.None(
                "Elevated bird detected — ducking unsupported on Android Chrome touch UI"
            )
        }

        val speed = detection.approachSpeedNormPerSec
        val adaptiveCooldownMs = if (speed != null && speed > 0.65f) {
            (config.baseJumpCooldownMs - ((speed - 0.65f) * 140f)).toLong()
                .coerceIn(config.minJumpCooldownMs, config.baseJumpCooldownMs)
        } else {
            config.baseJumpCooldownMs
        }

        val sinceLastJump = nowMs - lastJumpTimestampMs
        if (sinceLastJump < adaptiveCooldownMs) {
            return DecisionAction.None("Jump cooldown active (${adaptiveCooldownMs - sinceLastJump}ms remaining)")
        }

        // Prevent duplicate jump on the exact same obstacle while still passing over it
        if (isDuplicateObstacle(obstacle, sinceLastJump)) {
            return DecisionAction.None("Duplicate jump prevented for current obstacle")
        }

        val latencyClamped = estimatedPipelineLatencyMs.coerceIn(0f, 180f)
        val timeToImpactMs: Float? = if (speed != null && speed >= 0.12f) {
            (obstacle.distanceFromDinoNorm / speed) * 1000f
        } else {
            null
        }

        val shouldJump = if (timeToImpactMs != null) {
            val triggerWindowMs = config.targetLeadTimeMs + latencyClamped
            timeToImpactMs <= triggerWindowMs && obstacle.distanceFromDinoNorm <= 0.48f
        } else {
            // Safe conservative fallback when speed estimate is not yet available (first frame of obstacle)
            obstacle.distanceFromDinoNorm <= config.fallbackJumpDistanceNorm
        }

        if (!shouldJump) {
            val ttiLabel = timeToImpactMs?.let { "TTI ${it.toInt()}ms" }
                ?: "dist ${(obstacle.distanceFromDinoNorm * 100).toInt()}%"
            return DecisionAction.None("Tracking ${obstacle.kind.name} ($ttiLabel)")
        }

        // Tap safely inside the lower-center of the detected game canvas (never on toolbar/nav)
        val tapX = 0.50f
        val tapY = ((detection.calibration.playfieldTopY + detection.calibration.groundY) * 0.5f) /
            detection.frameHeight.toFloat()

        lastJumpTimestampMs = nowMs
        lastJumpObstacleSignature = obstacle.signature
        lastJumpObstacleDistNorm = obstacle.distanceFromDinoNorm

        val reason = if (timeToImpactMs != null) {
            "Jump triggered (TTI ${timeToImpactMs.toInt()}ms, speed ${"%.2f".format(speed)}/s)"
        } else {
            "Jump triggered (dist ${(obstacle.distanceFromDinoNorm * 100).toInt()}%)"
        }

        return DecisionAction.Jump(
            tapNormX = tapX,
            tapNormY = tapY.coerceIn(0.25f, 0.78f),
            reason = reason,
            timeToImpactMs = timeToImpactMs
        )
    }

    private fun triggerRestart(detection: DetectionResult, nowMs: Long): DecisionAction {
        val rx = detection.restartTapNormX ?: return DecisionAction.StopUncertain(
            "Restart coordinates unavailable"
        )
        val ry = detection.restartTapNormY ?: return DecisionAction.StopUncertain(
            "Restart coordinates unavailable"
        )
        restartAttemptCount++
        lastRestartTapMs = nowMs
        stateMachine.transitionTo(EngineState.RESTARTING)
        return DecisionAction.TapRestart(
            tapNormX = rx.coerceIn(0.25f, 0.75f),
            tapNormY = ry.coerceIn(0.25f, 0.82f),
            reason = "Auto Restart attempt $restartAttemptCount/${config.maxRestartAttempts}"
        )
    }

    private fun isDuplicateObstacle(obstacle: ObstacleDetection, sinceLastJumpMs: Long): Boolean {
        if (lastJumpObstacleSignature == null || sinceLastJumpMs > 1_100L) return false
        // If obstacle suddenly jumped much farther away, it's a new incoming obstacle
        if (obstacle.distanceFromDinoNorm > lastJumpObstacleDistNorm + 0.14f) return false
        return obstacle.signature == lastJumpObstacleSignature &&
            obstacle.distanceFromDinoNorm <= lastJumpObstacleDistNorm + 0.04f
    }
}
