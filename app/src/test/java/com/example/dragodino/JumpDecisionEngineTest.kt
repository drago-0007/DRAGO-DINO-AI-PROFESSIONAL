package com.example.dragodino

import com.example.dragodino.core.EngineState
import com.example.dragodino.decision.DecisionAction
import com.example.dragodino.decision.DecisionConfig
import com.example.dragodino.decision.DinoStateMachine
import com.example.dragodino.decision.JumpDecisionEngine
import com.example.dragodino.detection.CalibrationState
import com.example.dragodino.detection.DetectionResult
import com.example.dragodino.detection.NormalizedRect
import com.example.dragodino.detection.ObstacleDetection
import com.example.dragodino.detection.ObstacleKind
import com.example.dragodino.detection.ScoreReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JumpDecisionEngineTest {

    private fun makeDetection(
        timestampMs: Long = 1000L,
        gameDetected: Boolean = true,
        confidence: Float = 0.9f,
        obstacle: ObstacleDetection? = null,
        speed: Float? = null,
        isGameOver: Boolean = false,
        isRestartVisible: Boolean = false
    ): DetectionResult {
        return DetectionResult(
            timestampMs = timestampMs,
            frameWidth = 320,
            frameHeight = 640,
            gameDetected = gameDetected,
            calibration = CalibrationState(
                isCalibrated = gameDetected,
                playfieldTopY = 180,
                playfieldBottomY = 320,
                groundY = 300,
                confidence = confidence
            ),
            nearestObstacle = obstacle,
            approachSpeedNormPerSec = speed,
            isGameOver = isGameOver,
            isRestartVisible = isRestartVisible,
            restartTapNormX = if (isRestartVisible) 0.5f else null,
            restartTapNormY = if (isRestartVisible) 0.4f else null,
            isWaitingToStart = false,
            scoreReading = ScoreReading.Unavailable,
            overallConfidence = confidence,
            diagnosticNote = "test"
        )
    }

    private fun makeCactus(dist: Float = 0.16f, width: Float = 0.05f) = ObstacleDetection(
        kind = ObstacleKind.CACTUS_GROUND,
        bounds = NormalizedRect(0.3f, 0.35f, 0.35f, 0.46f),
        distanceFromDinoNorm = dist,
        widthNorm = width,
        clearanceAboveGroundNorm = 0.02f,
        confidence = 0.9f
    )

    @Test
    fun `auto pauses immediately when Chrome leaves foreground`() {
        val engine = JumpDecisionEngine(DinoStateMachine(EngineState.PLAYING))
        val action = engine.evaluate(
            detection = makeDetection(obstacle = makeCactus()),
            nowMs = 1020L,
            chromeInForeground = false,
            autoRestartEnabled = false
        )
        assertTrue(action is DecisionAction.AutoPause)
        assertEquals(EngineState.PAUSED, engine.stateMachine.currentState)
    }

    @Test
    fun `triggers jump for approaching cactus and blocks duplicate jump`() {
        val engine = JumpDecisionEngine(DinoStateMachine(EngineState.PLAYING))
        val first = engine.evaluate(
            detection = makeDetection(timestampMs = 1000L, obstacle = makeCactus(0.18f), speed = 0.8f),
            nowMs = 1010L,
            chromeInForeground = true,
            autoRestartEnabled = false
        )
        assertTrue("Expected jump on approaching cactus", first is DecisionAction.Jump)

        // Immediate next frame — cooldown blocks duplicate jump
        val second = engine.evaluate(
            detection = makeDetection(timestampMs = 1060L, obstacle = makeCactus(0.14f), speed = 0.8f),
            nowMs = 1070L,
            chromeInForeground = true,
            autoRestartEnabled = false
        )
        assertTrue("Expected cooldown to block duplicate jump", second is DecisionAction.None)
    }

    @Test
    fun `does not trigger jump for stale frames`() {
        val engine = JumpDecisionEngine(DinoStateMachine(EngineState.PLAYING))
        val action = engine.evaluate(
            detection = makeDetection(timestampMs = 1000L, obstacle = makeCactus(0.12f), speed = 0.9f),
            nowMs = 1600L,
            chromeInForeground = true,
            autoRestartEnabled = false
        )
        assertTrue(action is DecisionAction.None)
    }

    @Test
    fun `does not fake ducking for elevated bird obstacle`() {
        val bird = ObstacleDetection(
            kind = ObstacleKind.BIRD_ELEVATED,
            bounds = NormalizedRect(0.3f, 0.25f, 0.38f, 0.30f),
            distanceFromDinoNorm = 0.14f,
            widthNorm = 0.08f,
            clearanceAboveGroundNorm = 0.35f,
            confidence = 0.9f
        )
        val engine = JumpDecisionEngine(DinoStateMachine(EngineState.PLAYING))
        val action = engine.evaluate(
            detection = makeDetection(timestampMs = 1000L, obstacle = bird, speed = 0.7f),
            nowMs = 1010L,
            chromeInForeground = true,
            autoRestartEnabled = false
        )
        assertTrue(action is DecisionAction.None)
    }

    @Test
    fun `auto restart requires confirmation and respects OFF default`() {
        val engine = JumpDecisionEngine(
            DinoStateMachine(EngineState.PLAYING),
            DecisionConfig(gameOverConfirmFrames = 2, maxRestartAttempts = 2)
        )
        val gameOverFrame = makeDetection(
            timestampMs = 1000L,
            isGameOver = true,
            isRestartVisible = true
        )
        // Frame 1: confirming
        val f1 = engine.evaluate(gameOverFrame, 1010L, true, autoRestartEnabled = true)
        assertTrue(f1 is DecisionAction.None)

        // Frame 2 with autoRestart OFF: stays in GAME_OVER without tapping
        val f2Off = engine.evaluate(gameOverFrame.copy(timestampMs = 1100L), 1110L, true, false)
        assertTrue(f2Off is DecisionAction.None)
        assertEquals(EngineState.GAME_OVER, engine.stateMachine.currentState)

        // Frame 3 with autoRestart ON: triggers TapRestart
        val f3On = engine.evaluate(gameOverFrame.copy(timestampMs = 1200L), 1210L, true, true)
        assertTrue(f3On is DecisionAction.TapRestart)
        assertEquals(EngineState.RESTARTING, engine.stateMachine.currentState)
    }

    @Test
    fun `transitioning from GAME_OVER to PLAYING resets jump memory and restart counter`() {
        val engine = JumpDecisionEngine(
            DinoStateMachine(EngineState.PLAYING),
            DecisionConfig(gameOverConfirmFrames = 2, maxRestartAttempts = 3, baseJumpCooldownMs = 500L)
        )
        val firstCactus = makeCactus(dist = 0.16f, width = 0.05f)
        val firstJump = engine.evaluate(
            detection = makeDetection(timestampMs = 1000L, obstacle = firstCactus, speed = 0.8f),
            nowMs = 1010L,
            chromeInForeground = true,
            autoRestartEnabled = false
        )
        assertTrue("Expected initial jump", firstJump is DecisionAction.Jump)

        // Immediately enter GAME_OVER (within cooldown window)
        engine.evaluate(
            detection = makeDetection(timestampMs = 1060L, isGameOver = true, isRestartVisible = true),
            nowMs = 1070L,
            chromeInForeground = true,
            autoRestartEnabled = true
        )
        val restart = engine.evaluate(
            detection = makeDetection(timestampMs = 1120L, isGameOver = true, isRestartVisible = true),
            nowMs = 1130L,
            chromeInForeground = true,
            autoRestartEnabled = true
        )
        assertTrue(restart is DecisionAction.TapRestart)
        assertEquals(1, engine.restartAttempts)

        // New run starts with an identical obstacle signature still within the old 500ms cooldown window
        val freshRunJump = engine.evaluate(
            detection = makeDetection(timestampMs = 1200L, obstacle = firstCactus, speed = 0.8f),
            nowMs = 1210L,
            chromeInForeground = true,
            autoRestartEnabled = true
        )
        assertEquals(EngineState.PLAYING, engine.stateMachine.currentState)
        assertEquals(0, engine.restartAttempts)
        assertTrue(
            "Expected fresh-run jump not to be suppressed by previous run's cooldown/signature",
            freshRunJump is DecisionAction.Jump
        )
    }
}

